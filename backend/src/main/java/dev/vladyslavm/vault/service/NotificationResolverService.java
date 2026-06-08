package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.dto.notification.NotificationResolveResponse;
import dev.vladyslavm.vault.model.Notification;
import dev.vladyslavm.vault.model.enums.ApprovalStatus;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.ApprovalRequestRepository;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationResolverService {
    private static final Logger log = LoggerFactory.getLogger(NotificationResolverService.class);

    private final ApprovalRequestRepository approvalRequestRepository;
    private final AssetRepository assetRepository;
    private final CustodyTransferRepository custodyTransferRepository;
    private final AuditEntryRepository auditEntryRepository;

    public Hydration hydrate(Notification notification, Role role, UUID userId, String workspaceId) {
        Resolution resolution = resolveInternal(notification, role, userId, workspaceId);
        boolean openable = resolution.targetType != TargetType.UNAVAILABLE;
        String resolutionState = openable ? ResolutionState.DIRECT.name() : ResolutionState.UNAVAILABLE.name();
        return new Hydration(openable, resolutionState, resolution.targetType.name());
    }

    public NotificationResolveResponse resolve(Notification notification, Role role, UUID userId, String workspaceId) {
        Resolution resolution = resolveInternal(notification, role, userId, workspaceId);
        return new NotificationResolveResponse(
                resolution.action,
                resolution.targetType.name(),
                resolution.route,
                resolution.query,
                resolution.message,
                true
        );
    }

    private Resolution resolveInternal(Notification notification, Role role, UUID userId, String workspaceId) {
        NotificationType type = notification.getType();

        if (type == NotificationType.INTEGRITY_ALERT) {
            return resolveIntegrity(notification, role, workspaceId);
        }

        if (type == NotificationType.APPROVAL_REQUESTED
                || type == NotificationType.APPROVAL_GRANTED
                || type == NotificationType.APPROVAL_REJECTED) {
            return resolveApproval(notification, role, workspaceId);
        }

        if (type == NotificationType.TRANSFER_REQUESTED
                || type == NotificationType.TRANSFER_COMPLETED
                || type == NotificationType.TRANSFER_REJECTED) {
            return resolveTransfer(notification, role, userId, workspaceId);
        }

        if (type == NotificationType.ASSET_ACTIVATED
                || type == NotificationType.ASSET_DISPOSED
                || type == NotificationType.ASSET_PENDING_DISPOSAL
                || type == NotificationType.ISSUE_REPORTED
                || type == NotificationType.ISSUE_REPORT_REJECTED) {
            return resolveAsset(notification, role, userId, workspaceId);
        }

        return unavailable("Notification target is unavailable.");
    }

    private Resolution resolveIntegrity(Notification notification, Role role, String workspaceId) {
        if (role != Role.ADMIN && role != Role.AUDITOR) {
            return unavailable("Integrity target is unavailable.");
        }

        UUID referenceId = notification.getReferenceId();
        if (referenceId != null && auditEntryRepository.findById(referenceId)
                .filter(e -> workspaceId.equals(e.getWorkspaceId()))
                .isPresent()) {
            return route(
                    "/dashboard/audit",
                    Map.of("verify", "1", "focusEntry", referenceId.toString()),
                    TargetType.QUEUE_ROW
            );
        }

        return unavailable("Integrity target is unavailable.");
    }

    private Resolution resolveApproval(Notification notification, Role role, String workspaceId) {
        UUID referenceId = notification.getReferenceId();
        if (referenceId == null) {
            return unavailable("Approval request is no longer available.");
        }

        var approval = approvalRequestRepository.findByIdAndWorkspaceId(referenceId, workspaceId).orElse(null);
        UUID assetId = approval != null ? approval.getAssetId() : resolveAssetIdFromApprovalReference(referenceId, workspaceId);

        if (role == Role.VAULT_MANAGER) {
            if (assetId == null) {
                return unavailable("Approval request is no longer available.");
            }
            return resolveVaultManagerAssetRoute(assetId, workspaceId);
        }

        if (role == Role.AUDITOR) {
            if (approval != null) {
                String status = approval.getStatus() == ApprovalStatus.PENDING ? "PENDING" : "ALL";
                return route(
                        "/dashboard/approvals",
                        Map.of("status", status, "focus", referenceId.toString()),
                        TargetType.QUEUE_ROW
                );
            }
            return unavailable("Approval request is no longer available.");
        }

        if (role == Role.ADMIN) {
            if (assetId != null) {
                return resolveDashboardAssetRoute(assetId, workspaceId);
            }
            return unavailable("Approval request is no longer available.");
        }

        return unavailable("Approval request is no longer available.");
    }

    private UUID resolveAssetIdFromApprovalReference(UUID referenceId, String workspaceId) {
        var approval = approvalRequestRepository.findByIdAndWorkspaceId(referenceId, workspaceId).orElse(null);
        if (approval != null) {
            return approval.getAssetId();
        }
        if (assetRepository.findByIdAndWorkspaceId(referenceId, workspaceId).isPresent()) {
            return referenceId;
        }
        return null;
    }

    private Resolution resolveTransfer(Notification notification, Role role, UUID userId, String workspaceId) {
        if (role != Role.CUSTODIAN) {
            return unavailable("Transfer target is unavailable.");
        }

        UUID transferId = notification.getReferenceId();
        if (transferId == null) {
            return unavailable("Transfer is no longer available.");
        }

        var transfer = custodyTransferRepository.findByIdAndWorkspaceId(transferId, workspaceId).orElse(null);
        if (transfer == null) {
            return unavailable("Transfer is no longer available.");
        }

        boolean visible = userId.equals(transfer.getFromCustodianId()) || userId.equals(transfer.getToCustodianId());
        if (!visible) {
            log.warn("Transfer notification visibility mismatch: notificationRef={} userId={} transferFrom={} transferTo={} workspace={}",
                    transferId, userId, transfer.getFromCustodianId(), transfer.getToCustodianId(), workspaceId);
            return unavailable("Transfer is no longer visible for your role.");
        }

        return route(
                "/dashboard/transfers",
                Map.of("status", "ALL", "sortBy", "createdAt", "sortDir", "desc", "focus", transferId.toString()),
                TargetType.QUEUE_ROW
        );
    }

    private Resolution resolveAsset(Notification notification, Role role, UUID userId, String workspaceId) {
        UUID assetId = notification.getReferenceId();
        if (assetId == null) {
            return unavailable("Asset target is unavailable.");
        }

        var asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId).orElse(null);
        if (asset == null) {
            return unavailable("Asset is no longer available.");
        }

        if (role == Role.VAULT_MANAGER) {
            return resolveVaultManagerAssetRoute(asset.getId(), workspaceId);
        }

        if (role == Role.ADMIN) {
            return resolveDashboardAssetRoute(asset.getId(), workspaceId);
        }

        if (notification.getType() == NotificationType.ISSUE_REPORTED) {
            return unavailable("Asset target is unavailable.");
        }

        if (role == Role.CUSTODIAN) {
            if (asset.getCustodianId() == null || !asset.getCustodianId().equals(userId)) {
                return unavailable("Asset is no longer assigned to you.");
            }
            return resolveDashboardAssetRoute(asset.getId(), workspaceId);
        }

        if (role == Role.AUDITOR) {
            return resolveDashboardAssetRoute(asset.getId(), workspaceId);
        }

        return unavailable("Asset target is unavailable.");
    }

    private Resolution resolveVaultManagerAssetRoute(UUID assetId, String workspaceId) {
        var asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId).orElse(null);
        if (asset == null) {
            return unavailable("Asset is no longer available.");
        }

        AssetStatus status = asset.getStatus();
        if (status == AssetStatus.ISSUE_REPORTED) {
            return route(
                    "/dashboard/approvals",
                    Map.of("view", "issues", "focus", assetId.toString()),
                    TargetType.QUEUE_ROW
            );
        }

        if (status == AssetStatus.PENDING_DISPOSAL) {
            return route(
                    "/dashboard/approvals",
                    Map.of("view", "self-assessments", "focus", assetId.toString()),
                    TargetType.QUEUE_ROW
            );
        }

        return route("/asset/" + assetId, null, TargetType.ASSET_DETAIL);
    }

    private Resolution resolveDashboardAssetRoute(UUID assetId, String workspaceId) {
        var asset = assetRepository.findByIdAndWorkspaceId(assetId, workspaceId).orElse(null);
        if (asset == null) {
            return unavailable("Asset is no longer available.");
        }

        return route(
                "/dashboard",
                Map.of("status", asset.getStatus().name(), "focus", assetId.toString()),
                TargetType.QUEUE_ROW
        );
    }

    private Resolution route(String route, Map<String, String> query, TargetType targetType) {
        return new Resolution("ROUTE", route, query, null, ResolutionState.DIRECT, targetType);
    }

    private Resolution unavailable(String message) {
        return new Resolution("TOAST_ONLY", null, null, message, ResolutionState.UNAVAILABLE, TargetType.UNAVAILABLE);
    }

    public record Hydration(boolean openable, String resolutionState, String targetType) {}

    private record Resolution(
            String action,
            String route,
            Map<String, String> query,
            String message,
            ResolutionState state,
            TargetType targetType
    ) {
    }

    private enum ResolutionState {
        DIRECT,
        UNAVAILABLE
    }

    private enum TargetType {
        QUEUE_ROW,
        ASSET_DETAIL,
        UNAVAILABLE
    }
}
