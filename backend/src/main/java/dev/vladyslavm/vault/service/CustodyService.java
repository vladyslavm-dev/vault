package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.CustodyTransfer;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.TransferStatus;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CustodyService {

    private final CustodyTransferRepository custodyTransferRepository;
    private final AssetRepository assetRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final NotificationService notificationService;

    @Transactional
    public CustodyTransfer initiateTransfer(UUID assetId, UUID toCustodianId,
                                            String notes, UUID currentUserId, String workspaceId) {
        return initiateTransferInternal(assetId, toCustodianId, notes, currentUserId, workspaceId, null);
    }

    @Transactional
    CustodyTransfer initiateTransferForSeeding(UUID assetId, UUID toCustodianId,
                                               String notes, UUID currentUserId, String workspaceId,
                                               Instant auditTimestamp) {
        return initiateTransferInternal(assetId, toCustodianId, notes, currentUserId, workspaceId, auditTimestamp);
    }

    private CustodyTransfer initiateTransferInternal(UUID assetId, UUID toCustodianId,
                                                     String notes, UUID currentUserId, String workspaceId,
                                                     Instant auditTimestamp) {
        Asset asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset not found: " + assetId));

        if (asset.getStatus() != AssetStatus.ACTIVE) {
            throw new DomainException("Only ACTIVE assets can be transferred. Current status: " + asset.getStatus());
        }

        if (!asset.getCustodianId().equals(currentUserId)) {
            throw new DomainException("Only the current custodian can initiate a transfer.");
        }

        if (currentUserId.equals(toCustodianId)) {
            throw new DomainException("Cannot transfer an asset to yourself.");
        }

        var toCustodian = userRepository.findByIdAndWorkspaceId(toCustodianId, workspaceId)
                .orElseThrow(() -> new DomainException("Target custodian not found in this workspace."));

        // Snapshot asset state hash so acceptance can verify no tampering occurred
        String stateHash = computeAssetHash(asset);

        asset.setStatus(AssetStatus.IN_TRANSFER);
        assetRepository.save(asset);

        var transfer = CustodyTransfer.builder()
                .assetId(assetId)
                .fromCustodianId(currentUserId)
                .toCustodianId(toCustodianId)
                .status(TransferStatus.PENDING)
                .notes(SanitizationService.sanitize(notes))
                .stateHash(stateHash)
                .workspaceId(workspaceId)
                .build();

        CustodyTransfer saved = custodyTransferRepository.save(transfer);

        createAuditEntry(
                assetId,
                currentUserId,
                AuditAction.TRANSFER_INITIATED,
                VaultCopyFormatter.auditTransferInitiated(asset.getName(), toCustodian.getDisplayName()),
                workspaceId,
                auditTimestamp
        );

        String fromCustodianName = resolveUserDisplayName(currentUserId, workspaceId);

        notificationService.create(toCustodianId, NotificationType.TRANSFER_REQUESTED,
                "Custody Transfer Request",
                VaultCopyFormatter.notificationTransferRequested(asset.getName(), fromCustodianName),
                saved.getId(), workspaceId);

        broadcastAfterCommit("transfers", workspaceId);
        return saved;
    }

    @Transactional
    public CustodyTransfer acceptTransfer(UUID transferId, UUID currentUserId, String workspaceId) {
        CustodyTransfer transfer = findTransfer(transferId, workspaceId);
        validatePendingAndRecipient(transfer, currentUserId);

        transfer.setStatus(TransferStatus.APPROVED);
        transfer.setResolvedAt(Instant.now());
        custodyTransferRepository.save(transfer);

        Asset asset = assetRepository.findByIdAndWorkspaceId(transfer.getAssetId(), workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset no longer exists."));

        // Verify asset wasn't tampered with between initiation and acceptance
        if (transfer.getStateHash() != null) {
            String currentHash = computeAssetHash(asset);
            if (!transfer.getStateHash().equals(currentHash)) {
                throw new DomainException("Asset state verification failed — the asset was modified during transfer.");
            }
        }

        asset.setCustodianId(currentUserId);
        asset.setStatus(AssetStatus.ACTIVE);
        assetRepository.save(asset);

        String fromCustodianName = resolveUserDisplayName(transfer.getFromCustodianId(), workspaceId);
        String receivingCustodianName = resolveUserDisplayName(currentUserId, workspaceId);
        auditService.createEntry(transfer.getAssetId(), currentUserId, AuditAction.TRANSFER_ACCEPTED,
                VaultCopyFormatter.auditTransferAccepted(asset.getName(), fromCustodianName), workspaceId);

        notificationService.create(transfer.getFromCustodianId(), NotificationType.TRANSFER_COMPLETED,
                "Transfer Accepted",
                VaultCopyFormatter.notificationTransferCompleted(asset.getName(), receivingCustodianName),
                transferId, workspaceId);

        broadcastAfterCommit("transfers", workspaceId);
        return transfer;
    }

    @Transactional
    public CustodyTransfer rejectTransfer(UUID transferId, UUID currentUserId, String workspaceId) {
        CustodyTransfer transfer = findTransfer(transferId, workspaceId);
        validatePendingAndRecipient(transfer, currentUserId);

        transfer.setStatus(TransferStatus.REJECTED);
        transfer.setResolvedAt(Instant.now());
        custodyTransferRepository.save(transfer);

        Asset asset = assetRepository.findByIdAndWorkspaceId(transfer.getAssetId(), workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Asset no longer exists."));
        asset.setStatus(AssetStatus.ACTIVE);
        assetRepository.save(asset);

        String fromCustodianName = resolveUserDisplayName(transfer.getFromCustodianId(), workspaceId);
        String rejectingCustodianName = resolveUserDisplayName(currentUserId, workspaceId);

        auditService.createEntry(transfer.getAssetId(), currentUserId, AuditAction.TRANSFER_REJECTED,
                VaultCopyFormatter.auditTransferRejected(asset.getName(), fromCustodianName), workspaceId);

        notificationService.create(transfer.getFromCustodianId(), NotificationType.TRANSFER_REJECTED,
                "Transfer Rejected",
                VaultCopyFormatter.notificationTransferRejected(asset.getName(), rejectingCustodianName),
                transferId, workspaceId);

        broadcastAfterCommit("transfers", workspaceId);
        return transfer;
    }

    @Transactional(readOnly = true)
    public List<CustodyTransfer> getTransfersForWorkspace(String workspaceId) {
        return custodyTransferRepository.findByWorkspaceId(workspaceId);
    }

    @Transactional(readOnly = true)
    public List<CustodyTransfer> getTransfersForUser(UUID userId, String workspaceId) {
        return custodyTransferRepository.findByWorkspaceIdAndFromCustodianIdOrWorkspaceIdAndToCustodianId(
                workspaceId, userId, workspaceId, userId);
    }

    @Transactional(readOnly = true)
    public PagePositionResponse findUserTransferPagePosition(UUID transferId, UUID userId,
                                                             String workspaceId, String status, int size,
                                                             String sortBy, String sortDir) {
        int pageSize = Math.max(size, 1);
        String normalizedStatus = status == null ? "ALL" : status.toUpperCase(Locale.ROOT);
        String normalizedSortBy = sortBy == null ? "CREATEDAT" : sortBy.toUpperCase(Locale.ROOT);
        String normalizedSortDir = "ASC".equalsIgnoreCase(sortDir) ? "ASC" : "DESC";

        List<CustodyTransfer> filtered = getTransfersForUser(userId, workspaceId).stream()
                .filter(t -> matchesStatus(t, normalizedStatus))
                .toList();

        Map<UUID, String> assetNames = "ASSETNAME".equals(normalizedSortBy)
                ? filtered.stream()
                .map(CustodyTransfer::getAssetId)
                .distinct()
                .collect(Collectors.toMap(
                        assetId -> assetId,
                        assetId -> assetRepository.findByIdAndWorkspaceId(assetId, workspaceId)
                                .map(Asset::getName)
                                .orElse("")))
                : Map.of();

        Comparator<CustodyTransfer> comparator = transferSortComparator(normalizedSortBy, assetNames);
        if ("DESC".equals(normalizedSortDir)) {
            comparator = comparator.reversed();
        }

        List<CustodyTransfer> visible = filtered.stream()
                .sorted(comparator)
                .toList();

        int index = -1;
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).getId().equals(transferId)) {
                index = i;
                break;
            }
        }

        if (index < 0) {
            throw new EntityNotFoundException("Transfer not found in the current view.");
        }

        return new PagePositionResponse(index / pageSize, index % pageSize, visible.size());
    }

    private CustodyTransfer findTransfer(UUID id, String workspaceId) {
        return custodyTransferRepository.findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Transfer not found: " + id));
    }

    private void validatePendingAndRecipient(CustodyTransfer transfer, UUID currentUserId) {
        if (transfer.getStatus() != TransferStatus.PENDING) {
            throw new DomainException("Transfer is no longer pending. Current status: " + transfer.getStatus());
        }
        if (!transfer.getToCustodianId().equals(currentUserId)) {
            throw new DomainException("Only the receiving custodian can accept or reject this transfer.");
        }
    }

    private boolean matchesStatus(CustodyTransfer transfer, String status) {
        return "ALL".equals(status) || transfer.getStatus().name().equals(status);
    }

    private Comparator<CustodyTransfer> transferSortComparator(String sortBy, Map<UUID, String> assetNames) {
        Comparator<CustodyTransfer> primary = switch (sortBy) {
            case "ASSETNAME" -> Comparator.comparing(
                    transfer -> assetNames.getOrDefault(transfer.getAssetId(), ""),
                    String.CASE_INSENSITIVE_ORDER);
            case "STATUS" -> Comparator.comparing(
                    transfer -> transfer.getStatus().name(),
                    String.CASE_INSENSITIVE_ORDER);
            default -> Comparator.comparing(
                    CustodyTransfer::getCreatedAt,
                    Comparator.nullsLast(Comparator.naturalOrder()));
        };

        return primary.thenComparing(CustodyTransfer::getId, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private String computeAssetHash(Asset asset) {
        String input = asset.getId() + "|" + asset.getName() + "|" + asset.getCategory()
                + "|" + asset.getReferenceId() + "|" + asset.getEstimatedValue() + "|" + asset.getHomeLocation();
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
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
}
