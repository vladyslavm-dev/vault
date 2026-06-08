package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.dto.asset.CreateAssetRequest;
import dev.vladyslavm.vault.dto.asset.UpdateAssetRequest;
import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AssetCategory;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AssetService {

    private static final int MAX_ASSETS_PER_WORKSPACE = 50;

    private final AssetRepository assetRepository;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final AssetReferenceIdService assetReferenceIdService;

    @Transactional(readOnly = true)
    public Page<Asset> getAll(String workspaceId, String status, String category,
                              UUID custodianId, Pageable pageable) {
        AssetStatus s = status != null ? AssetStatus.valueOf(status.toUpperCase()) : null;
        AssetCategory c = category != null ? AssetCategory.valueOf(category.toUpperCase()) : null;

        if (custodianId != null) {
            if (s != null && c != null) {
                return assetRepository.findByWorkspaceIdAndCustodianIdAndStatusAndCategory(workspaceId, custodianId, s, c, pageable);
            } else if (s != null) {
                return assetRepository.findByWorkspaceIdAndCustodianIdAndStatus(workspaceId, custodianId, s, pageable);
            } else if (c != null) {
                return assetRepository.findByWorkspaceIdAndCustodianIdAndCategory(workspaceId, custodianId, c, pageable);
            }
            return assetRepository.findByWorkspaceIdAndCustodianId(workspaceId, custodianId, pageable);
        }

        if (s != null && c != null) {
            return assetRepository.findByWorkspaceIdAndStatusAndCategory(workspaceId, s, c, pageable);
        } else if (s != null) {
            return assetRepository.findByWorkspaceIdAndStatus(workspaceId, s, pageable);
        } else if (c != null) {
            return assetRepository.findByWorkspaceIdAndCategory(workspaceId, c, pageable);
        }
        return assetRepository.findByWorkspaceId(workspaceId, pageable);
    }

    @Transactional(readOnly = true)
    public Asset getById(UUID id, String workspaceId) {
        return assetRepository.findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found: " + id));
    }

    @Transactional(readOnly = true)
    public PagePositionResponse findPagePosition(UUID assetId,
                                                 String workspaceId,
                                                 String status,
                                                 String category,
                                                 UUID custodianId,
                                                 String sortBy,
                                                 String sortDir,
                                                 int size) {
        int pageSize = Math.max(size, 1);
        String sortField = sortBy == null || sortBy.isBlank() ? "updatedAt" : sortBy;
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;

        Page<Asset> batch = getAll(
                workspaceId,
                status,
                category,
                custodianId,
                PageRequest.of(0, MAX_ASSETS_PER_WORKSPACE, Sort.by(direction, sortField))
        );

        int index = -1;
        for (int i = 0; i < batch.getContent().size(); i++) {
            if (batch.getContent().get(i).getId().equals(assetId)) {
                index = i;
                break;
            }
        }

        if (index < 0) {
            throw new EntityNotFoundException("Asset not found in the current view: " + assetId);
        }

        return new PagePositionResponse(index / pageSize, index % pageSize, batch.getContent().size());
    }

    @Transactional
    public Asset create(CreateAssetRequest request, UUID userId, String workspaceId) {
        return createInternal(request, userId, workspaceId, Instant.now());
    }

    @Transactional
    Asset createForSeeding(CreateAssetRequest request, UUID userId, String workspaceId, Instant auditTimestamp) {
        return createInternal(request, userId, workspaceId, auditTimestamp);
    }

    private Asset createInternal(CreateAssetRequest request, UUID userId, String workspaceId, Instant auditTimestamp) {
        long count = assetRepository.countByWorkspaceId(workspaceId);
        if (count >= MAX_ASSETS_PER_WORKSPACE) {
            throw new DomainException("Demo workspaces are limited to " + MAX_ASSETS_PER_WORKSPACE
                    + " assets. Please remove existing assets before adding new ones.");
        }

        AssetCategory category = parseCategory(request.category());

        String sanitizedName = SanitizationService.sanitize(request.name());
        if (assetRepository.existsByWorkspaceIdAndNameIgnoreCase(workspaceId, sanitizedName)) {
            throw new DomainException("An asset with this name already exists in this workspace.");
        }

        BigDecimal normalizedEstimatedValue = normalizeEstimatedValue(category, request.estimatedValue());
        String validatedHomeLocation = validateHomeLocation(request.homeLocation());
        User requestedCustodian = request.custodianId() == null
                ? null
                : findActiveCustodian(request.custodianId(), workspaceId);

        var asset = Asset.builder()
                .name(sanitizedName)
                .description(SanitizationService.sanitize(request.description()))
                .category(category)
                .referenceId(assetReferenceIdService.generate(workspaceId))
                .estimatedValue(normalizedEstimatedValue)
                .homeLocation(validatedHomeLocation)
                .status(AssetStatus.ACTIVE)
                .custodianId(null)
                .workspaceId(workspaceId)
                .build();

        Asset saved = assetRepository.save(asset);

        createAuditEntry(
                saved.getId(),
                userId,
                AuditAction.CREATED,
                VaultCopyFormatter.auditCreated(saved.getName()),
                workspaceId,
                auditTimestamp
        );

        if (requestedCustodian == null) {
            return saved;
        }

        return assignInternal(
                saved,
                requestedCustodian.getId(),
                userId,
                workspaceId,
                auditTimestamp.plusMillis(1),
                requestedCustodian
        );
    }

    @Transactional
    public Asset assign(UUID id, UUID requestedCustodianId, UUID userId, String workspaceId) {
        return assignInternal(getById(id, workspaceId), requestedCustodianId, userId, workspaceId, null, null);
    }

    @Transactional
    Asset assignForSeeding(UUID id, UUID requestedCustodianId, UUID userId, String workspaceId, Instant auditTimestamp) {
        return assignInternal(getById(id, workspaceId), requestedCustodianId, userId, workspaceId, auditTimestamp, null);
    }

    private Asset assignInternal(Asset asset, UUID requestedCustodianId, UUID userId, String workspaceId,
                                 Instant auditTimestamp, User requestedCustodian) {
        if (asset.getStatus() != AssetStatus.ACTIVE) {
            throw new DomainException("Only ACTIVE assets can be assigned or unassigned. Current status: " + asset.getStatus());
        }

        User currentCustodian = resolveCustodian(asset.getCustodianId(), workspaceId);
        if (currentCustodian != null && currentCustodian.isActive()) {
            throw new DomainException("Assets held by active custodians cannot be overridden by Vault Manager.");
        }

        if (requestedCustodianId == null) {
            if (asset.getCustodianId() == null) {
                throw new DomainException("Asset is already unassigned to Vault.");
            }

            asset.setCustodianId(null);
            Asset saved = assetRepository.save(asset);
            String currentName = currentCustodian != null ? currentCustodian.getDisplayName() : "Unknown";
            createAuditEntry(
                    saved.getId(),
                    userId,
                    AuditAction.UPDATED,
                    VaultCopyFormatter.auditUnassigned(saved.getName(), currentName),
                    workspaceId,
                    auditTimestamp
            );
            return saved;
        }

        User nextCustodian = requestedCustodian != null
                ? requestedCustodian
                : findActiveCustodian(requestedCustodianId, workspaceId);
        asset.setCustodianId(nextCustodian.getId());
        Asset saved = assetRepository.save(asset);

        String details = currentCustodian == null
                ? VaultCopyFormatter.auditAssigned(saved.getName(), nextCustodian.getDisplayName())
                : VaultCopyFormatter.auditReassigned(
                        saved.getName(),
                        currentCustodian.getDisplayName(),
                        nextCustodian.getDisplayName()
                );

        createAuditEntry(saved.getId(), userId, AuditAction.UPDATED, details, workspaceId, auditTimestamp);
        return saved;
    }

    // Optimistic locking via @Version prevents concurrent update conflicts
    @Transactional
    public Asset update(UUID id, UpdateAssetRequest request, UUID userId, String workspaceId) {
        Asset asset = getById(id, workspaceId);

        if (asset.getStatus() == AssetStatus.IN_TRANSFER) {
            throw new DomainException("Cannot update an asset that is currently in transfer.");
        }

        asset.setName(SanitizationService.sanitize(request.name()));
        asset.setDescription(SanitizationService.sanitize(request.description()));
        AssetCategory category = parseCategory(request.category());
        asset.setCategory(category);
        asset.setEstimatedValue(normalizeEstimatedValue(category, request.estimatedValue()));
        asset.setHomeLocation(validateHomeLocation(request.homeLocation()));

        Asset saved = assetRepository.save(asset);

        auditService.createEntry(saved.getId(), userId, AuditAction.UPDATED,
                VaultCopyFormatter.auditMetadataUpdated(saved.getName()), workspaceId);

        return saved;
    }

    // Custodian flags an issue for VM review and transitions asset to ISSUE_REPORTED.
    @Transactional
    public void reportIssue(UUID id, String reason, UUID custodianId, String workspaceId) {
        reportIssueInternal(id, reason, custodianId, workspaceId, true, null);
    }

    // Seeder-only path: keep ISSUE_REPORTED lifecycle + audit trail, but suppress notifications.
    @Transactional
    public void reportIssueForSeeding(UUID id, String reason, UUID custodianId, String workspaceId) {
        reportIssueInternal(id, reason, custodianId, workspaceId, false, null);
    }

    @Transactional
    void reportIssueForSeeding(UUID id, String reason, UUID custodianId, String workspaceId, Instant auditTimestamp) {
        reportIssueInternal(id, reason, custodianId, workspaceId, false, auditTimestamp);
    }

    @Transactional
    void reportIssueForSeedingWithNotifications(UUID id, String reason, UUID custodianId,
                                                String workspaceId, Instant auditTimestamp) {
        reportIssueInternal(id, reason, custodianId, workspaceId, true, auditTimestamp);
    }

    private void reportIssueInternal(UUID id, String reason, UUID custodianId, String workspaceId,
                                     boolean emitNotifications, Instant auditTimestamp) {
        Asset asset = getById(id, workspaceId);

        if (asset.getStatus() != AssetStatus.ACTIVE) {
            throw new DomainException("Only ACTIVE assets can be reported. Current status: " + asset.getStatus());
        }
        if (asset.getCustodianId() == null || !asset.getCustodianId().equals(custodianId)) {
            throw new DomainException("Only the assigned custodian can report issues on this asset.");
        }

        String sanitizedReason = SanitizationService.sanitize(reason);
        if (sanitizedReason == null || sanitizedReason.isBlank()) {
            throw new DomainException("Issue reason is required.");
        }

        asset.setStatus(AssetStatus.ISSUE_REPORTED);
        assetRepository.save(asset);

        createAuditEntry(
                asset.getId(),
                custodianId,
                AuditAction.ISSUE_REPORTED,
                VaultCopyFormatter.auditIssueReported(asset.getName(), sanitizedReason),
                workspaceId,
                auditTimestamp
        );

        if (!emitNotifications) {
            return;
        }

        String reporterName = resolveUserDisplayName(custodianId, workspaceId);
        String notificationBody = VaultCopyFormatter.notificationIssueReported(
                asset.getName(),
                reporterName,
                sanitizedReason
        );

        // Notify all Vault Managers in this workspace
        userRepository.findByWorkspaceIdAndRole(workspaceId, Role.VAULT_MANAGER)
                .stream()
                .filter(vm -> vm.isActive() && !vm.getId().equals(custodianId))
                .forEach(vm -> notificationService.create(vm.getId(),
                        NotificationType.ISSUE_REPORTED,
                        "Issue Reported",
                        notificationBody,
                        asset.getId(), workspaceId));

        notifyAdmins(workspaceId, custodianId, NotificationType.ISSUE_REPORTED,
                "Issue Reported",
                notificationBody,
                asset.getId());
    }

    private void notifyAdmins(String workspaceId, UUID excludeUserId,
                              NotificationType type, String title, String body, UUID referenceId) {
        userRepository.findByWorkspaceIdAndRole(workspaceId, Role.ADMIN)
                .stream()
                .filter(admin -> admin.isActive() && !admin.getId().equals(excludeUserId))
                .forEach(admin -> notificationService.create(
                        admin.getId(),
                        type,
                        title,
                        body,
                        referenceId,
                        workspaceId
                ));
    }

    private User findActiveCustodian(UUID custodianId, String workspaceId) {
        User user = userRepository.findByIdAndWorkspaceId(custodianId, workspaceId)
                .orElseThrow(() -> new DomainException("Target custodian not found in this workspace."));
        if (user.getRole() != Role.CUSTODIAN) {
            throw new DomainException("Target user is not a custodian.");
        }
        if (!user.isActive()) {
            throw new DomainException("Target custodian must be active.");
        }
        return user;
    }

    private User resolveCustodian(UUID custodianId, String workspaceId) {
        if (custodianId == null) {
            return null;
        }
        return userRepository.findByIdAndWorkspaceId(custodianId, workspaceId).orElse(null);
    }

    private String resolveUserDisplayName(UUID userId, String workspaceId) {
        return userRepository.findByIdAndWorkspaceId(userId, workspaceId)
                .map(User::getDisplayName)
                .orElse(userId.toString());
    }

    private void createAuditEntry(UUID assetId, UUID userId, AuditAction action,
                                  String details, String workspaceId, Instant auditTimestamp) {
        if (auditTimestamp != null) {
            auditService.createEntry(assetId, userId, action, details, workspaceId, auditTimestamp);
            return;
        }
        auditService.createEntry(assetId, userId, action, details, workspaceId);
    }

    private AssetCategory parseCategory(String category) {
        try {
            return AssetCategory.valueOf(category.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new DomainException("Invalid asset category: " + category);
        }
    }

    private BigDecimal normalizeEstimatedValue(AssetCategory category, BigDecimal estimatedValue) {
        if (category != AssetCategory.FINANCIAL) {
            return null;
        }

        if (estimatedValue == null || estimatedValue.signum() <= 0) {
            throw new DomainException.Validation("Estimated Value is required for financial assets.");
        }

        return estimatedValue;
    }

    private String validateHomeLocation(String homeLocation) {
        String sanitized = SanitizationService.sanitize(homeLocation);
        if (!AssetLocationPolicy.isAllowedHomeLocation(sanitized)) {
            throw new DomainException.Validation("Invalid home location: " + homeLocation);
        }
        return sanitized;
    }
}
