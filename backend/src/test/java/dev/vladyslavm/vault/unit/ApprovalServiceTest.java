package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.enums.AssetStatus;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.ApprovalRequest;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.ApprovalStatus;
import dev.vladyslavm.vault.model.enums.ApprovalType;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.repository.ApprovalRequestRepository;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.ApprovalService;
import dev.vladyslavm.vault.service.AuditService;
import dev.vladyslavm.vault.service.NotificationService;
import dev.vladyslavm.vault.model.enums.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApprovalServiceTest {

    @Mock ApprovalRequestRepository approvalRepo;
    @Mock AssetRepository assetRepo;
    @Mock AuditEntryRepository auditEntryRepository;
    @Mock UserRepository userRepo;
    @Mock AuditService auditService;
    @Mock NotificationService notificationService;

    @InjectMocks
    ApprovalService approvalService;

    static final String WS = "test-workspace";

    @BeforeEach
    void initSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    @DisplayName("Four-Eyes: same user cannot approve their own request")
    void approve_sameUserAsInitiator_throwsDomainException() {
        UUID requestId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        var request = ApprovalRequest.builder()
                .id(requestId)
                .assetId(UUID.randomUUID())
                .initiatorId(userId)
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .workspaceId(WS)
                .idempotencyKey(UUID.randomUUID().toString())
                .build();

        when(approvalRepo.findByIdAndWorkspaceId(requestId, WS))
                .thenReturn(Optional.of(request));

        DomainException ex = assertThrows(DomainException.class,
                () -> approvalService.approve(requestId, userId, WS));

        assertTrue(ex.getMessage().contains("initiator"));
    }

    @Test
    @DisplayName("Cannot approve a non-PENDING request")
    void approve_nonPendingRequest_throwsDomainException() {
        UUID requestId = UUID.randomUUID();
        UUID approverId = UUID.randomUUID();

        var request = ApprovalRequest.builder()
                .id(requestId)
                .assetId(UUID.randomUUID())
                .initiatorId(UUID.randomUUID())
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.APPROVED)
                .workspaceId(WS)
                .idempotencyKey(UUID.randomUUID().toString())
                .build();

        when(approvalRepo.findByIdAndWorkspaceId(requestId, WS))
                .thenReturn(Optional.of(request));

        DomainException ex = assertThrows(DomainException.class,
                () -> approvalService.approve(requestId, approverId, WS));

        assertTrue(ex.getMessage().contains("no longer pending"));
    }

    @Test
    @DisplayName("Approval with different user succeeds and sets APPROVED status")
    void approve_differentUser_succeeds() {
        UUID requestId = UUID.randomUUID();
        UUID initiatorId = UUID.randomUUID();
        UUID approverId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();

        var request = ApprovalRequest.builder()
                .id(requestId)
                .assetId(assetId)
                .initiatorId(initiatorId)
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .workspaceId(WS)
                .idempotencyKey(UUID.randomUUID().toString())
                .build();

        UUID custodianId = UUID.randomUUID();
        var asset = Asset.builder().id(assetId).name("Test Asset").status(AssetStatus.PENDING_DISPOSAL)
                .custodianId(custodianId).workspaceId(WS).build();
        var approver = User.builder()
                .id(approverId)
                .email("auditor@test.com")
                .passwordHash("hash")
                .displayName("Auditor")
                .role(Role.AUDITOR)
                .workspaceId(WS)
                .active(true)
                .build();

        when(approvalRepo.findByIdAndWorkspaceId(requestId, WS))
                .thenReturn(Optional.of(request));
        when(assetRepo.findByIdAndWorkspaceId(assetId, WS))
                .thenReturn(Optional.of(asset));
        when(approvalRepo.save(any()))
                .thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.findByIdAndWorkspaceId(approverId, WS)).thenReturn(Optional.of(approver));
        when(userRepo.findByWorkspaceIdAndRole(WS, Role.ADMIN)).thenReturn(List.of());

        ApprovalRequest result = approvalService.approve(requestId, approverId, WS);

        assertEquals(ApprovalStatus.APPROVED, result.getStatus());
        assertEquals(approverId, result.getApproverId());
        assertNotNull(result.getResolvedAt());
        verify(auditService).createEntry(eq(assetId), eq(approverId), eq(AuditAction.DISPOSED),
                eq("Test Asset"), eq(WS));
        verify(auditService).createEntry(eq(assetId), eq(approverId), eq(AuditAction.APPROVED),
                eq("Test Asset — disposal approved"), eq(WS));
        verify(notificationService).create(eq(custodianId), eq(NotificationType.ASSET_DISPOSED),
                eq("Asset Disposed"), eq("Test Asset — approved by Auditor"), eq(assetId), eq(WS));
        verify(notificationService).create(eq(initiatorId), eq(NotificationType.APPROVAL_GRANTED),
                eq("Request Approved"), eq("Test Asset — approved by Auditor"), eq(requestId), eq(WS));
    }

    @Test
    @DisplayName("Rejection sets REJECTED status and records reason")
    void reject_setsRejectedStatusAndReason() {
        UUID requestId = UUID.randomUUID();
        UUID initiatorId = UUID.randomUUID();
        UUID approverId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        String reason = "Asset valuation outdated";

        var request = ApprovalRequest.builder()
                .id(requestId)
                .assetId(assetId)
                .initiatorId(initiatorId)
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .workspaceId(WS)
                .idempotencyKey(UUID.randomUUID().toString())
                .build();

        var asset = Asset.builder().id(assetId).name("Test Asset").status(AssetStatus.PENDING_DISPOSAL)
                .custodianId(UUID.randomUUID()).workspaceId(WS).build();
        var approver = User.builder()
                .id(approverId)
                .email("auditor@test.com")
                .passwordHash("hash")
                .displayName("Auditor")
                .role(Role.AUDITOR)
                .workspaceId(WS)
                .active(true)
                .build();

        when(approvalRepo.findByIdAndWorkspaceId(requestId, WS))
                .thenReturn(Optional.of(request));
        when(assetRepo.findByIdAndWorkspaceId(assetId, WS))
                .thenReturn(Optional.of(asset));
        when(approvalRepo.save(any()))
                .thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.findByIdAndWorkspaceId(approverId, WS)).thenReturn(Optional.of(approver));

        ApprovalRequest result = approvalService.reject(requestId, approverId, WS, reason);

        assertEquals(ApprovalStatus.REJECTED, result.getStatus());
        assertEquals(approverId, result.getApproverId());
        assertEquals(reason, result.getRejectionReason());
        assertNotNull(result.getResolvedAt());
        verify(auditService).createEntry(eq(assetId), eq(approverId), eq(AuditAction.REJECTED),
                eq("Test Asset — disposal rejected: Asset valuation outdated"), eq(WS));
        verify(notificationService).create(eq(initiatorId), eq(NotificationType.APPROVAL_REJECTED),
                eq("Disposal Rejected"),
                eq("Test Asset — rejected by Auditor: Asset valuation outdated"),
                eq(assetId), eq(WS));
    }

    @Test
    @DisplayName("Cannot reject an already-resolved request")
    void reject_alreadyRejected_throwsDomainException() {
        UUID requestId = UUID.randomUUID();

        var request = ApprovalRequest.builder()
                .id(requestId)
                .assetId(UUID.randomUUID())
                .initiatorId(UUID.randomUUID())
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.REJECTED)
                .workspaceId(WS)
                .idempotencyKey(UUID.randomUUID().toString())
                .build();

        when(approvalRepo.findByIdAndWorkspaceId(requestId, WS))
                .thenReturn(Optional.of(request));

        assertThrows(DomainException.class,
                () -> approvalService.reject(requestId, UUID.randomUUID(), WS, "reason"));
    }

    @Test
    @DisplayName("Create request notifies only active auditors (excluding initiator)")
    void createRequest_notifiesOnlyAuditors() {
        UUID assetId = UUID.randomUUID();
        UUID initiatorId = UUID.randomUUID();
        UUID auditorId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();

        var asset = Asset.builder()
                .id(assetId)
                .name("Chipset")
                .status(AssetStatus.ISSUE_REPORTED)
                .custodianId(UUID.randomUUID())
                .workspaceId(WS)
                .build();

        var saved = ApprovalRequest.builder()
                .id(UUID.randomUUID())
                .assetId(assetId)
                .initiatorId(initiatorId)
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .workspaceId(WS)
                .idempotencyKey("idem-1")
                .build();

        var activeAuditor = User.builder()
                .id(auditorId)
                .email("auditor@test.com")
                .passwordHash("hash")
                .displayName("Auditor")
                .role(Role.AUDITOR)
                .workspaceId(WS)
                .isDemo(true)
                .active(true)
                .build();

        var activeManager = User.builder()
                .id(managerId)
                .email("manager@test.com")
                .passwordHash("hash")
                .displayName("Manager")
                .role(Role.VAULT_MANAGER)
                .workspaceId(WS)
                .isDemo(true)
                .active(true)
                .build();

        var inactiveAuditor = User.builder()
                .id(UUID.randomUUID())
                .email("inactive-auditor@test.com")
                .passwordHash("hash")
                .displayName("Inactive Auditor")
                .role(Role.AUDITOR)
                .workspaceId(WS)
                .isDemo(true)
                .active(false)
                .build();

        when(approvalRepo.existsByIdempotencyKeyAndWorkspaceId("idem-1", WS)).thenReturn(false);
        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(approvalRepo.save(any())).thenReturn(saved);
        when(userRepo.findByWorkspaceId(WS)).thenReturn(java.util.List.of(activeAuditor, activeManager, inactiveAuditor));
        when(userRepo.findByWorkspaceIdAndRole(WS, Role.ADMIN)).thenReturn(List.of());
        when(userRepo.findByIdAndWorkspaceId(initiatorId, WS)).thenReturn(Optional.of(activeManager));

        approvalService.createRequest(assetId, ApprovalType.DISPOSAL, "Dispose", "idem-1", initiatorId, WS);

        verify(notificationService, times(1)).create(
                eq(auditorId),
                eq(dev.vladyslavm.vault.model.enums.NotificationType.APPROVAL_REQUESTED),
                eq("New Approval Request"),
                eq("Chipset — disposal requested by Manager"),
                eq(saved.getId()),
                eq(WS));
        verify(notificationService, times(1)).create(
                eq(asset.getCustodianId()),
                eq(NotificationType.ASSET_PENDING_DISPOSAL),
                eq("Pending Disposal"), eq("Chipset — requested by Manager"),
                eq(assetId),
                eq(WS));
        verify(notificationService, never()).create(eq(managerId), any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("Issue queue returns only ISSUE_REPORTED assets sorted by latest report timestamp")
    void getIssues_returnsStatusDrivenRowsAndSortsDesc() {
        UUID assetOpenId = UUID.randomUUID();
        UUID assetSecondId = UUID.randomUUID();
        UUID reporterId = UUID.randomUUID();

        Instant now = Instant.now();
        AuditEntry newerOpen = AuditEntry.builder()
                .id(UUID.randomUUID())
                .assetId(assetOpenId)
                .userId(reporterId)
                .action(AuditAction.ISSUE_REPORTED)
                .description("First Asset — First issue")
                .workspaceId(WS)
                .createdAt(now)
                .hash("h1")
                .previousHash("p1")
                .build();
        AuditEntry olderSecond = AuditEntry.builder()
                .id(UUID.randomUUID())
                .assetId(assetSecondId)
                .userId(reporterId)
                .action(AuditAction.ISSUE_REPORTED)
                .description("Second Asset — Second issue")
                .workspaceId(WS)
                .createdAt(now.minusSeconds(120))
                .hash("h2")
                .previousHash("p2")
                .build();

        Asset openAsset = Asset.builder()
                .id(assetOpenId)
                .name("First Asset")
                .status(AssetStatus.ISSUE_REPORTED)
                .updatedAt(now.minusSeconds(300))
                .workspaceId(WS)
                .build();
        Asset secondAsset = Asset.builder()
                .id(assetSecondId)
                .name("Second Asset")
                .status(AssetStatus.ISSUE_REPORTED)
                .updatedAt(now.minusSeconds(60))
                .workspaceId(WS)
                .build();

        User reporter = User.builder()
                .id(reporterId)
                .email("custodian@test.com")
                .passwordHash("hash")
                .displayName("Custodian")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .isDemo(true)
                .active(true)
                .build();

        when(assetRepo.findByWorkspaceIdAndStatus(WS, AssetStatus.ISSUE_REPORTED))
                .thenReturn(List.of(secondAsset, openAsset));
        when(auditEntryRepository.findTopByAssetIdAndWorkspaceIdAndActionOrderByCreatedAtDescIdDesc(
                assetOpenId, WS, AuditAction.ISSUE_REPORTED))
                .thenReturn(Optional.of(newerOpen));
        when(auditEntryRepository.findTopByAssetIdAndWorkspaceIdAndActionOrderByCreatedAtDescIdDesc(
                assetSecondId, WS, AuditAction.ISSUE_REPORTED))
                .thenReturn(Optional.of(olderSecond));
        when(userRepo.findByIdAndWorkspaceId(reporterId, WS)).thenReturn(Optional.of(reporter));

        var all = approvalService.getIssues(WS);

        assertEquals(2, all.size());
        assertEquals("First Asset", all.getFirst().assetName());
        assertEquals("ISSUE_REPORTED", all.getFirst().assetStatus());
        assertEquals("First issue", all.getFirst().reason());
        assertEquals("ISSUE_REPORTED", all.getFirst().reportedAction());
        assertEquals(newerOpen.getId(), all.getFirst().reportedEntryId());
        assertEquals(assetOpenId, all.getFirst().assetId());
    }

    @Test
    @DisplayName("Request disposal from ISSUE_REPORTED creates pending request without quarantine transition")
    void requestDisposalForIssue_fromReported_createsPendingWithoutQuarantine() {
        UUID assetId = UUID.randomUUID();
        UUID vmId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        Asset asset = Asset.builder()
                .id(assetId)
                .name("Reported Asset")
                .status(AssetStatus.ISSUE_REPORTED)
                .custodianId(UUID.randomUUID())
                .workspaceId(WS)
                .build();

        ApprovalRequest saved = ApprovalRequest.builder()
                .id(requestId)
                .assetId(assetId)
                .initiatorId(vmId)
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .details("Broken beyond repair")
                .workspaceId(WS)
                .idempotencyKey("idem")
                .build();

        User auditor = User.builder()
                .id(UUID.randomUUID())
                .email("auditor@test.com")
                .passwordHash("hash")
                .displayName("Auditor")
                .role(Role.AUDITOR)
                .workspaceId(WS)
                .active(true)
                .isDemo(true)
                .build();
        User admin = User.builder()
                .id(UUID.randomUUID())
                .email("admin@test.com")
                .passwordHash("hash")
                .displayName("Admin")
                .role(Role.ADMIN)
                .workspaceId(WS)
                .active(true)
                .isDemo(true)
                .build();

        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(approvalRepo.existsByIdempotencyKeyAndWorkspaceId(anyString(), eq(WS))).thenReturn(false);
        when(approvalRepo.existsByAssetIdAndWorkspaceIdAndTypeAndStatus(
                assetId, WS, ApprovalType.DISPOSAL, ApprovalStatus.PENDING)).thenReturn(false);
        when(approvalRepo.save(any())).thenReturn(saved);
        when(userRepo.findByWorkspaceId(WS)).thenReturn(List.of(auditor));
        when(userRepo.findByWorkspaceIdAndRole(WS, Role.ADMIN)).thenReturn(List.of(admin));
        when(userRepo.findByIdAndWorkspaceId(vmId, WS)).thenReturn(Optional.of(User.builder()
                .id(vmId)
                .email("manager@test.com")
                .passwordHash("hash")
                .displayName("Manager")
                .role(Role.VAULT_MANAGER)
                .workspaceId(WS)
                .active(true)
                .build()));

        ApprovalRequest result = approvalService.requestDisposalForIssue(assetId, "Broken beyond repair", vmId, WS);

        assertEquals(ApprovalStatus.PENDING, result.getStatus());
        assertEquals(AssetStatus.PENDING_DISPOSAL, asset.getStatus());
        verify(assetRepo, atLeastOnce()).save(asset);
        verify(auditService).createEntry(eq(assetId), eq(vmId), eq(AuditAction.DISPOSAL_REQUESTED),
                eq("Reported Asset — Broken beyond repair"), eq(WS));
        verify(notificationService).create(eq(asset.getCustodianId()), eq(NotificationType.ASSET_PENDING_DISPOSAL),
                eq("Pending Disposal"), eq("Reported Asset — requested by Manager"), eq(assetId), eq(WS));
    }

    @Test
    @DisplayName("Direct disposal request for unassigned active asset skips custodian notification")
    void requestDisposalForActiveUnassigned_createsPendingApproval() {
        UUID assetId = UUID.randomUUID();
        UUID vmId = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();

        Asset asset = Asset.builder()
                .id(assetId)
                .name("Vault Stock")
                .status(AssetStatus.ACTIVE)
                .custodianId(null)
                .workspaceId(WS)
                .build();

        ApprovalRequest saved = ApprovalRequest.builder()
                .id(requestId)
                .assetId(assetId)
                .initiatorId(vmId)
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .details("Obsolete stock")
                .workspaceId(WS)
                .idempotencyKey("idem-unassigned")
                .build();

        User auditor = User.builder()
                .id(UUID.randomUUID())
                .email("auditor@test.com")
                .passwordHash("hash")
                .displayName("Auditor")
                .role(Role.AUDITOR)
                .workspaceId(WS)
                .active(true)
                .isDemo(true)
                .build();

        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(approvalRepo.existsByIdempotencyKeyAndWorkspaceId(anyString(), eq(WS))).thenReturn(false);
        when(approvalRepo.existsByAssetIdAndWorkspaceIdAndTypeAndStatus(
                assetId, WS, ApprovalType.DISPOSAL, ApprovalStatus.PENDING)).thenReturn(false);
        when(approvalRepo.save(any())).thenReturn(saved);
        when(userRepo.findByWorkspaceId(WS)).thenReturn(List.of(auditor));
        when(userRepo.findByWorkspaceIdAndRole(WS, Role.ADMIN)).thenReturn(List.of());
        when(userRepo.findByIdAndWorkspaceId(vmId, WS)).thenReturn(Optional.of(User.builder()
                .id(vmId)
                .email("manager@test.com")
                .passwordHash("hash")
                .displayName("Manager")
                .role(Role.VAULT_MANAGER)
                .workspaceId(WS)
                .active(true)
                .build()));

        ApprovalRequest result = approvalService.requestDisposalForActiveUnassigned(assetId, "Obsolete stock", vmId, WS);

        assertEquals(ApprovalStatus.PENDING, result.getStatus());
        assertEquals(AssetStatus.PENDING_DISPOSAL, asset.getStatus());
        verify(notificationService, never()).create(isNull(), any(), anyString(), anyString(), any(), anyString());
        verify(auditService).createEntry(eq(assetId), eq(vmId), eq(AuditAction.DISPOSAL_REQUESTED),
                eq("Vault Stock — Obsolete stock"), eq(WS));
    }

    @Test
    @DisplayName("Issue rejection restores ACTIVE and notifies reporting custodian")
    void rejectIssue_restoresActiveAndNotifiesCustodian() {
        UUID assetId = UUID.randomUUID();
        UUID vmId = UUID.randomUUID();
        UUID custodianId = UUID.randomUUID();

        Asset asset = Asset.builder()
                .id(assetId)
                .name("Vault Tablet")
                .status(AssetStatus.ISSUE_REPORTED)
                .custodianId(custodianId)
                .workspaceId(WS)
                .build();

        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(userRepo.findByIdAndWorkspaceId(vmId, WS)).thenReturn(Optional.of(User.builder()
                .id(vmId)
                .email("manager@test.com")
                .passwordHash("hash")
                .displayName("Manager")
                .role(Role.VAULT_MANAGER)
                .workspaceId(WS)
                .active(true)
                .build()));

        approvalService.rejectIssue(assetId, vmId, WS);

        assertEquals(AssetStatus.ACTIVE, asset.getStatus());
        verify(assetRepo).save(asset);
        verify(auditService).createEntry(eq(assetId), eq(vmId), eq(AuditAction.REJECTED),
                eq("Vault Tablet — issue report rejected"), eq(WS));
        verify(notificationService).create(eq(custodianId), eq(NotificationType.ISSUE_REPORT_REJECTED),
                eq("Issue Report Rejected"),
                eq("Vault Tablet — rejected by Manager"),
                eq(assetId), eq(WS));
    }

    @Test
    @DisplayName("Auditor page-position matches deterministic approval ordering")
    void findAuditorApprovalPagePosition_matchesSortedOrder() {
        UUID oldId = UUID.randomUUID();
        UUID midId = UUID.randomUUID();
        UUID newId = UUID.randomUUID();
        Instant base = Instant.parse("2026-01-01T10:00:00Z");

        ApprovalRequest old = ApprovalRequest.builder()
                .id(oldId)
                .assetId(UUID.randomUUID())
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .workspaceId(WS)
                .createdAt(base)
                .build();
        ApprovalRequest mid = ApprovalRequest.builder()
                .id(midId)
                .assetId(UUID.randomUUID())
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .workspaceId(WS)
                .createdAt(base.plusSeconds(60))
                .build();
        ApprovalRequest newest = ApprovalRequest.builder()
                .id(newId)
                .assetId(UUID.randomUUID())
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.APPROVED)
                .workspaceId(WS)
                .createdAt(base.plusSeconds(120))
                .build();

        when(approvalRepo.findByWorkspaceId(WS)).thenReturn(List.of(mid, old, newest));

        var all = approvalService.getAllApprovals(WS);
        assertEquals(List.of(newId, midId, oldId),
                all.stream().map(ApprovalRequest::getId).toList());

        var posAll = approvalService.findAuditorApprovalPagePosition(midId, WS, "ALL", 1);
        assertEquals(1, posAll.page());
        assertEquals(0, posAll.indexOnPage());

        var posPending = approvalService.findAuditorApprovalPagePosition(oldId, WS, "PENDING", 1);
        assertEquals(1, posPending.page());
        assertEquals(0, posPending.indexOnPage());
    }

    @Test
    @DisplayName("Self-assessments only include pending disposal assets")
    void getSelfAssessments_filtersLifecycleAssets() {
        Instant now = Instant.now();
        Asset p = Asset.builder()
                .id(UUID.randomUUID())
                .name("P-Asset")
                .status(AssetStatus.PENDING_DISPOSAL)
                .updatedAt(now.minusSeconds(30))
                .workspaceId(WS)
                .build();

        when(assetRepo.findByWorkspaceIdAndStatusIn(eq(WS), anyList())).thenReturn(List.of(p));

        var all = approvalService.getSelfAssessments(WS);
        assertEquals(1, all.size());
        assertEquals("P-Asset", all.getFirst().assetName());

        verify(assetRepo).findByWorkspaceIdAndStatusIn(WS, List.of(AssetStatus.PENDING_DISPOSAL));
    }
}
