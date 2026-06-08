package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.ApprovalRequest;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.CustodyTransfer;
import dev.vladyslavm.vault.model.Notification;
import dev.vladyslavm.vault.model.enums.ApprovalStatus;
import dev.vladyslavm.vault.model.enums.ApprovalType;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.ApprovalRequestRepository;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import dev.vladyslavm.vault.service.NotificationResolverService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationResolverServiceTest {

    @Mock
    ApprovalRequestRepository approvalRequestRepository;

    @Mock
    AssetRepository assetRepository;

    @Mock
    CustodyTransferRepository custodyTransferRepository;

    @Mock
    AuditEntryRepository auditEntryRepository;

    @InjectMocks
    NotificationResolverService resolverService;

    private static final String WS = "workspace-1";

    @Test
    @DisplayName("INTEGRITY_ALERT resolves directly to audit with focusEntry")
    void resolve_integrityDirect() {
        UUID notificationId = UUID.randomUUID();
        UUID referenceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(notificationId)
                .userId(userId)
                .type(NotificationType.INTEGRITY_ALERT)
                .workspaceId(WS)
                .referenceId(referenceId)
                .build();

        AuditEntry entry = AuditEntry.builder()
                .id(referenceId)
                .workspaceId(WS)
                .build();

        when(auditEntryRepository.findById(referenceId)).thenReturn(Optional.of(entry));

        var hydration = resolverService.hydrate(notification, Role.AUDITOR, userId, WS);
        var result = resolverService.resolve(notification, Role.AUDITOR, userId, WS);

        assertEquals(true, hydration.openable());
        assertEquals("DIRECT", hydration.resolutionState());
        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard/audit", result.route());
        assertEquals(Map.of("verify", "1", "focusEntry", referenceId.toString()), result.query());
    }

    @Test
    @DisplayName("INTEGRITY_ALERT is unavailable for unauthorized roles")
    void resolve_integrityUnavailableForUnauthorizedRole() {
        UUID userId = UUID.randomUUID();
        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.INTEGRITY_ALERT)
                .workspaceId(WS)
                .referenceId(UUID.randomUUID())
                .build();

        var hydration = resolverService.hydrate(notification, Role.CUSTODIAN, userId, WS);
        var result = resolverService.resolve(notification, Role.CUSTODIAN, userId, WS);

        assertEquals(false, hydration.openable());
        assertEquals("UNAVAILABLE", hydration.resolutionState());
        assertEquals("TOAST_ONLY", result.action());
        assertEquals(null, result.route());
    }

    @Test
    @DisplayName("TRANSFER notification resolves with deterministic queue query context")
    void resolve_transferDirectIncludesSortContext() {
        UUID notificationId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(notificationId)
                .userId(userId)
                .type(NotificationType.TRANSFER_REQUESTED)
                .workspaceId(WS)
                .referenceId(transferId)
                .build();

        CustodyTransfer transfer = CustodyTransfer.builder()
                .id(transferId)
                .fromCustodianId(userId)
                .toCustodianId(UUID.randomUUID())
                .workspaceId(WS)
                .build();

        when(custodyTransferRepository.findByIdAndWorkspaceId(transferId, WS)).thenReturn(Optional.of(transfer));

        var hydration = resolverService.hydrate(notification, Role.CUSTODIAN, userId, WS);
        var result = resolverService.resolve(notification, Role.CUSTODIAN, userId, WS);

        assertEquals(true, hydration.openable());
        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard/transfers", result.route());
        assertEquals(Map.of(
                "status", "ALL",
                "sortBy", "createdAt",
                "sortDir", "desc",
                "focus", transferId.toString()
        ), result.query());
    }

    @Test
    @DisplayName("TRANSFER notification becomes unavailable when reference is stale")
    void resolve_transferUnavailableWhenMissing() {
        UUID notificationId = UUID.randomUUID();
        UUID referenceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(notificationId)
                .userId(userId)
                .type(NotificationType.TRANSFER_REQUESTED)
                .workspaceId(WS)
                .referenceId(referenceId)
                .build();

        when(custodyTransferRepository.findByIdAndWorkspaceId(referenceId, WS)).thenReturn(Optional.empty());

        var hydration = resolverService.hydrate(notification, Role.CUSTODIAN, userId, WS);
        var result = resolverService.resolve(notification, Role.CUSTODIAN, userId, WS);

        assertEquals(false, hydration.openable());
        assertEquals("UNAVAILABLE", hydration.resolutionState());
        assertEquals("TOAST_ONLY", result.action());
        assertEquals(null, result.route());
        assertEquals(null, result.query());
    }

    @Test
    @DisplayName("TRANSFER notification is unavailable for non-participant custodian")
    void resolve_transferUnavailableForNonParticipant() {
        UUID notificationId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(notificationId)
                .userId(userId)
                .type(NotificationType.TRANSFER_REQUESTED)
                .workspaceId(WS)
                .referenceId(transferId)
                .build();

        CustodyTransfer transfer = CustodyTransfer.builder()
                .id(transferId)
                .fromCustodianId(UUID.randomUUID())
                .toCustodianId(UUID.randomUUID())
                .workspaceId(WS)
                .build();

        when(custodyTransferRepository.findByIdAndWorkspaceId(transferId, WS)).thenReturn(Optional.of(transfer));

        var hydration = resolverService.hydrate(notification, Role.CUSTODIAN, userId, WS);
        var result = resolverService.resolve(notification, Role.CUSTODIAN, userId, WS);

        assertEquals(false, hydration.openable());
        assertEquals("UNAVAILABLE", hydration.resolutionState());
        assertEquals("TOAST_ONLY", result.action());
        assertEquals(null, result.route());
    }

    @Test
    @DisplayName("ISSUE_REPORTED is unavailable when asset no longer exists")
    void resolve_issueUnavailableWhenAssetMissing() {
        UUID notificationId = UUID.randomUUID();
        UUID referenceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(notificationId)
                .userId(userId)
                .type(NotificationType.ISSUE_REPORTED)
                .workspaceId(WS)
                .referenceId(referenceId)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(referenceId, WS)).thenReturn(Optional.empty());

        var hydration = resolverService.hydrate(notification, Role.CUSTODIAN, userId, WS);
        var result = resolverService.resolve(notification, Role.CUSTODIAN, userId, WS);

        assertEquals(false, hydration.openable());
        assertEquals("UNAVAILABLE", hydration.resolutionState());
        assertEquals("TOAST_ONLY", result.action());
        assertEquals(null, result.route());
    }

    @Test
    @DisplayName("ISSUE_REPORT_REJECTED routes assigned custodian back to ACTIVE dashboard row")
    void resolve_issueReportRejectedForCustodian() {
        UUID notificationId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(notificationId)
                .userId(userId)
                .type(NotificationType.ISSUE_REPORT_REJECTED)
                .workspaceId(WS)
                .referenceId(assetId)
                .build();

        Asset asset = Asset.builder()
                .id(assetId)
                .workspaceId(WS)
                .status(AssetStatus.ACTIVE)
                .custodianId(userId)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        var hydration = resolverService.hydrate(notification, Role.CUSTODIAN, userId, WS);
        var result = resolverService.resolve(notification, Role.CUSTODIAN, userId, WS);

        assertEquals(true, hydration.openable());
        assertEquals("DIRECT", hydration.resolutionState());
        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard", result.route());
        assertEquals(Map.of("status", "ACTIVE", "focus", assetId.toString()), result.query());
    }

    @Test
    @DisplayName("VM approval notification resolves by current asset status")
    void resolve_vmApprovalByAssetStatus() {
        UUID notificationId = UUID.randomUUID();
        UUID approvalId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(notificationId)
                .userId(userId)
                .type(NotificationType.APPROVAL_GRANTED)
                .workspaceId(WS)
                .referenceId(approvalId)
                .build();

        ApprovalRequest approval = ApprovalRequest.builder()
                .id(approvalId)
                .assetId(assetId)
                .type(ApprovalType.DISPOSAL)
                .workspaceId(WS)
                .build();

        Asset asset = Asset.builder()
                .id(assetId)
                .workspaceId(WS)
                .status(AssetStatus.PENDING_DISPOSAL)
                .build();

        when(approvalRequestRepository.findByIdAndWorkspaceId(approvalId, WS)).thenReturn(Optional.of(approval));
        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        var result = resolverService.resolve(notification, Role.VAULT_MANAGER, userId, WS);

        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard/approvals", result.route());
        assertEquals(Map.of(
                "view", "self-assessments",
                "focus", assetId.toString()
        ), result.query());
    }

    @Test
    @DisplayName("VM issue notification resolves to approvals issues view")
    void resolve_vmIssueToApprovalsIssues() {
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.ISSUE_REPORTED)
                .workspaceId(WS)
                .referenceId(assetId)
                .build();

        Asset asset = Asset.builder()
                .id(assetId)
                .workspaceId(WS)
                .status(AssetStatus.ISSUE_REPORTED)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        var result = resolverService.resolve(notification, Role.VAULT_MANAGER, userId, WS);

        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard/approvals", result.route());
        assertEquals(Map.of(
                "view", "issues",
                "focus", assetId.toString()
        ), result.query());
    }

    @Test
    @DisplayName("ADMIN asset notification resolves to dashboard overview with status and focus")
    void resolve_adminAssetToDashboardOverview() {
        UUID notificationId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(notificationId)
                .userId(userId)
                .type(NotificationType.ASSET_PENDING_DISPOSAL)
                .workspaceId(WS)
                .referenceId(assetId)
                .build();

        Asset asset = Asset.builder()
                .id(assetId)
                .workspaceId(WS)
                .status(AssetStatus.PENDING_DISPOSAL)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        var result = resolverService.resolve(notification, Role.ADMIN, userId, WS);

        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard", result.route());
        assertEquals(Map.of(
                "status", "PENDING_DISPOSAL",
                "focus", assetId.toString()
        ), result.query());
    }

    @Test
    @DisplayName("Custodian assigned asset notification resolves to dashboard overview")
    void resolve_custodianAssetToDashboardOverview() {
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.ASSET_PENDING_DISPOSAL)
                .workspaceId(WS)
                .referenceId(assetId)
                .build();

        Asset asset = Asset.builder()
                .id(assetId)
                .workspaceId(WS)
                .custodianId(userId)
                .status(AssetStatus.PENDING_DISPOSAL)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        var result = resolverService.resolve(notification, Role.CUSTODIAN, userId, WS);

        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard", result.route());
        assertEquals(Map.of(
                "status", "PENDING_DISPOSAL",
                "focus", assetId.toString()
        ), result.query());
    }

    @Test
    @DisplayName("Custodian unassigned asset notification is unavailable")
    void resolve_custodianAssetUnavailableWhenNotAssigned() {
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.ASSET_PENDING_DISPOSAL)
                .workspaceId(WS)
                .referenceId(assetId)
                .build();

        Asset asset = Asset.builder()
                .id(assetId)
                .workspaceId(WS)
                .custodianId(UUID.randomUUID())
                .status(AssetStatus.PENDING_DISPOSAL)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        var result = resolverService.resolve(notification, Role.CUSTODIAN, userId, WS);

        assertEquals("TOAST_ONLY", result.action());
        assertEquals(null, result.route());
    }

    @Test
    @DisplayName("Auditor approval without approval entity does not fallback to asset detail")
    void resolve_auditorApprovalNoAssetFallback() {
        UUID referenceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.APPROVAL_GRANTED)
                .workspaceId(WS)
                .referenceId(referenceId)
                .build();

        when(approvalRequestRepository.findByIdAndWorkspaceId(referenceId, WS)).thenReturn(Optional.empty());
        when(assetRepository.findByIdAndWorkspaceId(referenceId, WS)).thenReturn(Optional.of(Asset.builder()
                .id(referenceId)
                .workspaceId(WS)
                .status(AssetStatus.ACTIVE)
                .build()));

        var result = resolverService.resolve(notification, Role.AUDITOR, userId, WS);

        assertEquals("TOAST_ONLY", result.action());
        assertEquals(null, result.route());
    }

    @Test
    @DisplayName("Auditor approval notification routes to PENDING queue when request is pending")
    void resolve_auditorApprovalPending_routesToPendingQueue() {
        UUID approvalId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.APPROVAL_REQUESTED)
                .workspaceId(WS)
                .referenceId(approvalId)
                .build();

        ApprovalRequest approval = ApprovalRequest.builder()
                .id(approvalId)
                .assetId(assetId)
                .status(ApprovalStatus.PENDING)
                .workspaceId(WS)
                .build();

        when(approvalRequestRepository.findByIdAndWorkspaceId(approvalId, WS)).thenReturn(Optional.of(approval));

        var result = resolverService.resolve(notification, Role.AUDITOR, userId, WS);

        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard/approvals", result.route());
        assertEquals(Map.of("status", "PENDING", "focus", approvalId.toString()), result.query());
    }

    @Test
    @DisplayName("Auditor approval notification routes to ALL queue when request is resolved")
    void resolve_auditorApprovalResolved_routesToAllQueue() {
        UUID approvalId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.APPROVAL_REQUESTED)
                .workspaceId(WS)
                .referenceId(approvalId)
                .build();

        ApprovalRequest approval = ApprovalRequest.builder()
                .id(approvalId)
                .assetId(assetId)
                .status(ApprovalStatus.APPROVED)
                .workspaceId(WS)
                .build();

        when(approvalRequestRepository.findByIdAndWorkspaceId(approvalId, WS)).thenReturn(Optional.of(approval));

        var result = resolverService.resolve(notification, Role.AUDITOR, userId, WS);

        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard/approvals", result.route());
        assertEquals(Map.of("status", "ALL", "focus", approvalId.toString()), result.query());
    }

    @Test
    @DisplayName("Auditor defensive asset notification fallback routes to dashboard overview")
    void resolve_auditorAssetToDashboardOverview() {
        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        Notification notification = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.ASSET_DISPOSED)
                .workspaceId(WS)
                .referenceId(assetId)
                .build();

        Asset asset = Asset.builder()
                .id(assetId)
                .workspaceId(WS)
                .status(AssetStatus.DISPOSED)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        var result = resolverService.resolve(notification, Role.AUDITOR, userId, WS);

        assertEquals("ROUTE", result.action());
        assertEquals("/dashboard", result.route());
        assertEquals(Map.of(
                "status", "DISPOSED",
                "focus", assetId.toString()
        ), result.query());
    }
}
