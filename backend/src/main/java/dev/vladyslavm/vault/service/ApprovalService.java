package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.dto.approval.IssueQueueItemResponse;
import dev.vladyslavm.vault.dto.approval.SelfAssessmentItemResponse;
import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.ApprovalRequest;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.enums.ApprovalStatus;
import dev.vladyslavm.vault.model.enums.ApprovalType;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.ApprovalRequestRepository;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ApprovalService {

    private static final Logger log = LoggerFactory.getLogger(ApprovalService.class);

    private final ApprovalRequestRepository approvalRequestRepository;
    private final AssetRepository assetRepository;
    private final AuditEntryRepository auditEntryRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final NotificationService notificationService;

    // Idempotency key prevents duplicate submissions from network retries.
    @Transactional
    public ApprovalRequest createRequest(UUID assetId, ApprovalType type, String details,
                                         String idempotencyKey, UUID initiatorId, String workspaceId) {
        var asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found: " + assetId));

        if (type == ApprovalType.DISPOSAL) {
            if (asset.getStatus() != AssetStatus.ISSUE_REPORTED) {
                throw new DomainException("Only ISSUE_REPORTED assets can be submitted for disposal. Current: " + asset.getStatus());
            }
            return createDisposalRequest(asset, details, idempotencyKey, initiatorId, workspaceId, true, null);
        }

        validateNewApprovalRequest(assetId, type, idempotencyKey, workspaceId);

        var request = ApprovalRequest.builder()
                .assetId(assetId)
                .initiatorId(initiatorId)
                .type(type)
                .status(ApprovalStatus.PENDING)
                .details(SanitizationService.sanitize(details))
                .idempotencyKey(idempotencyKey)
                .workspaceId(workspaceId)
                .build();

        ApprovalRequest saved = approvalRequestRepository.save(request);

        AuditAction auditAction = type == ApprovalType.DISPOSAL
                ? AuditAction.DISPOSAL_REQUESTED
                : AuditAction.CREATED;
        String auditDetails = type == ApprovalType.DISPOSAL
                ? VaultCopyFormatter.auditDisposalRequested(asset.getName(), request.getDetails())
                : request.getDetails();
        auditService.createEntry(assetId, initiatorId, auditAction, auditDetails, workspaceId);

        String initiatorName = resolveUserDisplayName(initiatorId, workspaceId);
        userRepository.findByWorkspaceId(workspaceId).stream()
                .filter(u -> u.isActive() && !u.getId().equals(initiatorId))
                .filter(u -> u.getRole() == Role.AUDITOR)
                .forEach(u -> notificationService.create(u.getId(),
                        NotificationType.APPROVAL_REQUESTED,
                        "New Approval Request",
                        VaultCopyFormatter.notificationApprovalRequested(asset.getName(), initiatorName),
                        saved.getId(), workspaceId));

        broadcastAfterCommit("approvals", workspaceId);
        return saved;
    }

    // Four-eyes rule: the approver must not be the request initiator.
    @Transactional
    public ApprovalRequest approve(UUID requestId, UUID approverId, String workspaceId) {
        ApprovalRequest request = findRequest(requestId, workspaceId);
        validatePending(request);

        if (request.getInitiatorId().equals(approverId)) {
            throw new DomainException.FourEyesViolation("The initiator cannot approve their own request.");
        }

        Asset asset = assetRepository.findByIdAndWorkspaceId(request.getAssetId(), workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found"));

        request.setApproverId(approverId);
        request.setStatus(ApprovalStatus.APPROVED);
        request.setResolvedAt(Instant.now());
        approvalRequestRepository.save(request);

        // Disposal approval finalizes the asset as DISPOSED.
        if (request.getType() == ApprovalType.DISPOSAL) {
            asset.setStatus(AssetStatus.DISPOSED);
            assetRepository.save(asset);
            auditService.createEntry(request.getAssetId(), approverId, AuditAction.DISPOSED,
                    VaultCopyFormatter.auditDisposed(asset.getName()), workspaceId);

            String approverName = resolveUserDisplayName(approverId, workspaceId);

            if (asset.getCustodianId() != null) {
                notificationService.create(asset.getCustodianId(), NotificationType.ASSET_DISPOSED,
                        "Asset Disposed",
                        VaultCopyFormatter.notificationAssetDisposed(asset.getName(), approverName),
                        asset.getId(), workspaceId);
            }

            notifyAdmins(workspaceId, approverId, NotificationType.ASSET_DISPOSED,
                    "Asset Disposed",
                    VaultCopyFormatter.notificationAssetDisposed(asset.getName(), approverName),
                    asset.getId());
        }

        auditService.createEntry(request.getAssetId(), approverId, AuditAction.APPROVED,
                request.getType() == ApprovalType.DISPOSAL
                        ? VaultCopyFormatter.auditDisposalApproved(asset.getName())
                        : asset.getName() + " — request approved",
                workspaceId);

        notificationService.create(request.getInitiatorId(), NotificationType.APPROVAL_GRANTED,
                "Request Approved",
                VaultCopyFormatter.notificationApprovalGranted(
                        asset.getName(),
                        resolveUserDisplayName(approverId, workspaceId)
                ),
                requestId, workspaceId);

        log.info("Four-eyes approval granted: request={} initiator={} approver={}",
                requestId, request.getInitiatorId(), approverId);
        broadcastAfterCommit("approvals", workspaceId);
        return request;
    }

    @Transactional
    public ApprovalRequest reject(UUID requestId, UUID approverId,
                                  String workspaceId, String reason) {
        ApprovalRequest request = findRequest(requestId, workspaceId);
        validatePending(request);
        String sanitizedReason = SanitizationService.sanitize(reason);

        Asset asset = assetRepository.findByIdAndWorkspaceId(request.getAssetId(), workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found"));

        request.setApproverId(approverId);
        request.setStatus(ApprovalStatus.REJECTED);
        request.setRejectionReason(sanitizedReason);
        request.setResolvedAt(Instant.now());
        approvalRequestRepository.save(request);

        if (request.getType() == ApprovalType.DISPOSAL) {
            asset.setStatus(asset.getCustodianId() == null ? AssetStatus.ACTIVE : AssetStatus.ISSUE_REPORTED);
            assetRepository.save(asset);
        }

        auditService.createEntry(request.getAssetId(), approverId, AuditAction.REJECTED,
                request.getType() == ApprovalType.DISPOSAL
                        ? VaultCopyFormatter.auditDisposalRejected(asset.getName(), sanitizedReason)
                        : VaultCopyFormatter.auditGenericRequestRejected(asset.getName(), sanitizedReason),
                workspaceId);

        UUID referenceId = request.getType() == ApprovalType.DISPOSAL ? request.getAssetId() : requestId;
        String title = request.getType() == ApprovalType.DISPOSAL ? "Disposal Rejected" : "Request Rejected";
        notificationService.create(request.getInitiatorId(), NotificationType.APPROVAL_REJECTED,
                title,
                VaultCopyFormatter.notificationApprovalRejected(
                        asset.getName(),
                        resolveUserDisplayName(approverId, workspaceId),
                        sanitizedReason
                ),
                referenceId, workspaceId);

        broadcastAfterCommit("approvals", workspaceId);
        return request;
    }

    @Transactional(readOnly = true)
    public List<ApprovalRequest> getPendingApprovals(String workspaceId) {
        return sortApprovals(approvalRequestRepository.findByWorkspaceIdAndStatus(workspaceId, ApprovalStatus.PENDING));
    }

    @Transactional(readOnly = true)
    public List<ApprovalRequest> getAllApprovals(String workspaceId) {
        return sortApprovals(approvalRequestRepository.findByWorkspaceId(workspaceId));
    }

    @Transactional(readOnly = true)
    public ApprovalRequest getById(UUID id, String workspaceId) {
        return findRequest(id, workspaceId);
    }

    @Transactional(readOnly = true)
    public PagePositionResponse findAuditorApprovalPagePosition(UUID approvalId, String workspaceId,
                                                                String status, int size) {
        int pageSize = Math.max(size, 1);
        String normalizedStatus = status == null ? "ALL" : status.toUpperCase(Locale.ROOT);

        List<ApprovalRequest> visible = getAllApprovals(workspaceId).stream()
                .filter(r -> matchesApprovalStatus(r, normalizedStatus))
                .toList();

        int index = -1;
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).getId().equals(approvalId)) {
                index = i;
                break;
            }
        }

        if (index < 0) {
            throw new EntityNotFoundException("Approval request not found in the current view.");
        }

        return new PagePositionResponse(index / pageSize, index % pageSize, visible.size());
    }

    @Transactional(readOnly = true)
    public PagePositionResponse findVaultManagerAssetPagePosition(UUID assetId, String workspaceId,
                                                                  String view, int size) {
        int pageSize = Math.max(size, 1);
        String normalizedView = view == null ? "ISSUES" : view.toUpperCase(Locale.ROOT);

        if ("ISSUES".equals(normalizedView)) {
            List<IssueQueueItemResponse> rows = getIssues(workspaceId).stream()
                    .sorted(Comparator
                            .comparing(IssueQueueItemResponse::reportedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                            .thenComparing(IssueQueueItemResponse::assetId, Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();

            int index = -1;
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).assetId().equals(assetId)) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                throw new EntityNotFoundException("Issue row not found in the current view.");
            }
            return new PagePositionResponse(index / pageSize, index % pageSize, rows.size());
        }

        List<SelfAssessmentItemResponse> rows = getSelfAssessments(workspaceId).stream()
                .sorted(Comparator
                        .comparing(SelfAssessmentItemResponse::lastActionAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(SelfAssessmentItemResponse::assetId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        int index = -1;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).assetId().equals(assetId)) {
                index = i;
                break;
            }
        }

        if (index < 0) {
            throw new EntityNotFoundException("Self-assessment row not found in the current view.");
        }

        return new PagePositionResponse(index / pageSize, index % pageSize, rows.size());
    }

    @Transactional(readOnly = true)
    public List<IssueQueueItemResponse> getIssues(String workspaceId) {
        List<Asset> reportedAssets = assetRepository.findByWorkspaceIdAndStatus(workspaceId, AssetStatus.ISSUE_REPORTED);
        if (reportedAssets.isEmpty()) {
            return List.of();
        }

        Map<UUID, String> userNameCache = new HashMap<>();
        List<IssueQueueItemResponse> result = new ArrayList<>();

        for (Asset asset : reportedAssets) {
            AuditEntry entry = auditEntryRepository
                    .findTopByAssetIdAndWorkspaceIdAndActionOrderByCreatedAtDescIdDesc(
                            asset.getId(), workspaceId, AuditAction.ISSUE_REPORTED)
                    .orElse(null);

            String reason = entry != null
                    ? extractIssueReason(entry.getDescription(), asset.getName())
                    : "Issue reported by custodian";
            UUID reporterId = entry != null ? entry.getUserId() : null;
            String reporterName = reporterId != null
                    ? userNameCache.computeIfAbsent(reporterId,
                            id -> userRepository.findByIdAndWorkspaceId(id, workspaceId)
                                    .map(u -> u.getDisplayName())
                                    .orElse("Unknown"))
                    : "Unknown";
            Instant reportedAt = entry != null
                    ? entry.getCreatedAt()
                    : (asset.getUpdatedAt() != null ? asset.getUpdatedAt() : asset.getCreatedAt());

            result.add(new IssueQueueItemResponse(
                    asset.getId(),
                    asset.getName(),
                    reason,
                    entry != null ? entry.getId() : null,
                    entry != null ? entry.getAction().name() : null,
                    reporterId,
                    reporterName,
                    asset.getStatus().name(),
                    reportedAt
            ));
        }

        return result.stream()
                .sorted(Comparator
                        .comparing(IssueQueueItemResponse::reportedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(IssueQueueItemResponse::assetId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SelfAssessmentItemResponse> getSelfAssessments(String workspaceId) {
        return assetRepository.findByWorkspaceIdAndStatusIn(workspaceId, List.of(AssetStatus.PENDING_DISPOSAL)).stream()
                .sorted(Comparator
                        .comparing(Asset::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Asset::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(asset -> new SelfAssessmentItemResponse(
                        asset.getId(),
                        asset.getName(),
                        asset.getStatus().name(),
                        asset.getUpdatedAt()))
                .toList();
    }

    @Transactional
    public ApprovalRequest requestDisposalForIssue(UUID assetId, String details, UUID vaultManagerId, String workspaceId) {
        Asset asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found: " + assetId));

        validateDisposalPreconditions(asset);
        if (asset.getStatus() != AssetStatus.ISSUE_REPORTED) {
            throw new DomainException("Only ISSUE_REPORTED assets can be submitted for disposal. Current: " + asset.getStatus());
        }

        return createDisposalRequest(asset, details, UUID.randomUUID().toString(), vaultManagerId, workspaceId, true, null);
    }

    @Transactional
    public ApprovalRequest requestDisposalForActiveUnassigned(UUID assetId, String details,
                                                              UUID vaultManagerId, String workspaceId) {
        Asset asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found: " + assetId));

        validateDisposalPreconditions(asset);
        if (asset.getStatus() != AssetStatus.ACTIVE) {
            throw new DomainException("Only ACTIVE assets can be submitted directly for disposal. Current: " + asset.getStatus());
        }
        if (asset.getCustodianId() != null) {
            throw new DomainException("Only unassigned ACTIVE assets can be submitted directly for disposal.");
        }

        return createDisposalRequest(asset, details, UUID.randomUUID().toString(), vaultManagerId, workspaceId, false, null);
    }

    @Transactional
    public void rejectIssue(UUID assetId, UUID vaultManagerId, String workspaceId) {
        Asset asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found: " + assetId));

        if (asset.getStatus() != AssetStatus.ISSUE_REPORTED) {
            throw new DomainException("Only ISSUE_REPORTED assets can be rejected. Current: " + asset.getStatus());
        }

        asset.setStatus(AssetStatus.ACTIVE);
        assetRepository.save(asset);

        auditService.createEntry(asset.getId(), vaultManagerId, AuditAction.REJECTED,
                VaultCopyFormatter.auditIssueRejected(asset.getName()), workspaceId);

        if (asset.getCustodianId() != null) {
            notificationService.create(asset.getCustodianId(), NotificationType.ISSUE_REPORT_REJECTED,
                    "Issue Report Rejected",
                    VaultCopyFormatter.notificationIssueReportRejected(
                            asset.getName(),
                            resolveUserDisplayName(vaultManagerId, workspaceId)
                    ),
                    asset.getId(), workspaceId);
        }

        broadcastAfterCommit("approvals", workspaceId);
    }

    private List<ApprovalRequest> sortApprovals(List<ApprovalRequest> approvals) {
        return approvals.stream()
                .sorted(Comparator
                        .comparing(ApprovalRequest::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(ApprovalRequest::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private boolean matchesApprovalStatus(ApprovalRequest request, String status) {
        return "ALL".equals(status) || request.getStatus().name().equals(status);
    }

    private void validateNewApprovalRequest(UUID assetId, ApprovalType type,
                                            String idempotencyKey, String workspaceId) {
        if (approvalRequestRepository.existsByIdempotencyKeyAndWorkspaceId(idempotencyKey, workspaceId)) {
            throw new DomainException("Duplicate approval request (idempotency key already used).");
        }
        if (type == ApprovalType.DISPOSAL && approvalRequestRepository
                .existsByAssetIdAndWorkspaceIdAndTypeAndStatus(
                        assetId, workspaceId, ApprovalType.DISPOSAL, ApprovalStatus.PENDING)) {
            throw new DomainException("A disposal approval request is already pending for this asset.");
        }
    }

    private ApprovalRequest findRequest(UUID id, String workspaceId) {
        return approvalRequestRepository.findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Approval request not found: " + id));
    }

    private void validatePending(ApprovalRequest request) {
        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new DomainException("Request is no longer pending. Current status: " + request.getStatus());
        }
    }

    private void broadcastAfterCommit(String channel, String workspaceId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                notificationService.broadcastToWorkspace(channel, workspaceId);
            }
        });
    }

    private void validateDisposalPreconditions(Asset asset) {
        if (asset.getStatus() == AssetStatus.IN_TRANSFER) {
            throw new DomainException("Assets in transfer cannot be submitted for disposal.");
        }
        if (asset.getStatus() == AssetStatus.PENDING_DISPOSAL) {
            throw new DomainException("A disposal request is already pending for this asset.");
        }
        if (asset.getStatus() == AssetStatus.DISPOSED) {
            throw new DomainException("Disposed assets cannot be submitted for disposal.");
        }
    }

    @Transactional
    ApprovalRequest requestDisposalForIssueForSeeding(UUID assetId, String details,
                                                      UUID vaultManagerId, String workspaceId,
                                                      Instant auditTimestamp) {
        Asset asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found: " + assetId));

        validateDisposalPreconditions(asset);
        if (asset.getStatus() != AssetStatus.ISSUE_REPORTED) {
            throw new DomainException("Only ISSUE_REPORTED assets can be submitted for disposal. Current: " + asset.getStatus());
        }

        return createDisposalRequest(asset, details, UUID.randomUUID().toString(), vaultManagerId, workspaceId, true, auditTimestamp);
    }

    private ApprovalRequest createDisposalRequest(Asset asset, String details, String idempotencyKey,
                                                  UUID initiatorId, String workspaceId,
                                                  boolean notifyCustodian, Instant auditTimestamp) {
        validateNewApprovalRequest(asset.getId(), ApprovalType.DISPOSAL, idempotencyKey, workspaceId);
        String initiatorName = resolveUserDisplayName(initiatorId, workspaceId);

        asset.setStatus(AssetStatus.PENDING_DISPOSAL);
        assetRepository.save(asset);

        if (notifyCustodian && asset.getCustodianId() != null) {
            notificationService.create(asset.getCustodianId(), NotificationType.ASSET_PENDING_DISPOSAL,
                    "Pending Disposal",
                    VaultCopyFormatter.notificationPendingDisposal(asset.getName(), initiatorName),
                    asset.getId(), workspaceId);
        }

        notifyAdmins(workspaceId, initiatorId, NotificationType.ASSET_PENDING_DISPOSAL,
                "Pending Disposal",
                VaultCopyFormatter.notificationPendingDisposal(asset.getName(), initiatorName),
                asset.getId());

        ApprovalRequest request = ApprovalRequest.builder()
                .assetId(asset.getId())
                .initiatorId(initiatorId)
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .details(SanitizationService.sanitize(details))
                .idempotencyKey(idempotencyKey)
                .workspaceId(workspaceId)
                .build();

        ApprovalRequest saved = approvalRequestRepository.save(request);

        createAuditEntry(
                asset.getId(),
                initiatorId,
                AuditAction.DISPOSAL_REQUESTED,
                VaultCopyFormatter.auditDisposalRequested(asset.getName(), saved.getDetails()),
                workspaceId,
                auditTimestamp
        );

        userRepository.findByWorkspaceId(workspaceId).stream()
                .filter(u -> u.isActive() && !u.getId().equals(initiatorId))
                .filter(u -> u.getRole() == Role.AUDITOR)
                .forEach(u -> notificationService.create(u.getId(),
                        NotificationType.APPROVAL_REQUESTED,
                        "New Approval Request",
                        VaultCopyFormatter.notificationApprovalRequested(asset.getName(), initiatorName),
                        saved.getId(), workspaceId));

        broadcastAfterCommit("approvals", workspaceId);
        return saved;
    }

    private String extractIssueReason(String description, String assetName) {
        if (description == null || description.isBlank()) {
            return "Issue reported by custodian";
        }
        String prefix = "Issue reported:";
        String normalized = description.startsWith(prefix)
                ? description.substring(prefix.length()).trim()
                : description;
        String assetPrefix = assetName + " — ";
        return normalized.startsWith(assetPrefix)
                ? normalized.substring(assetPrefix.length()).trim()
                : normalized;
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

    private String resolveUserDisplayName(UUID userId, String workspaceId) {
        return userRepository.findByIdAndWorkspaceId(userId, workspaceId)
                .map(u -> u.getDisplayName())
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
}
