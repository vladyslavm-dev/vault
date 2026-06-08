package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.CustodyTransfer;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AssetCategory;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.model.enums.TransferStatus;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AuditService;
import dev.vladyslavm.vault.service.CustodyService;
import dev.vladyslavm.vault.service.NotificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustodyServiceTest {

    @Mock CustodyTransferRepository transferRepo;
    @Mock AssetRepository assetRepo;
    @Mock UserRepository userRepo;
    @Mock AuditService auditService;
    @Mock NotificationService notificationService;

    @InjectMocks
    CustodyService custodyService;

    static final String WS = "test-workspace";

    @BeforeEach
    void initSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private Asset buildAsset(UUID id, UUID custodianId, AssetStatus status) {
        return Asset.builder()
                .id(id)
                .name("Test Asset")
                .description("A test asset")
                .category(AssetCategory.HARDWARE)
                .referenceId("AST-%08X".formatted(id.hashCode()))
                .estimatedValue(null)
                .status(status)
                .custodianId(custodianId)
                .homeLocation("Server Room")
                .workspaceId(WS)
                .build();
    }

    @Test
    @DisplayName("Non-custodian cannot initiate transfer")
    void initiateTransfer_nonCustodian_throwsDomainException() {
        UUID assetId = UUID.randomUUID();
        UUID actualCustodianId = UUID.randomUUID();
        UUID wrongUserId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();

        Asset asset = buildAsset(assetId, actualCustodianId, AssetStatus.ACTIVE);
        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        DomainException ex = assertThrows(DomainException.class,
                () -> custodyService.initiateTransfer(assetId, targetId, "notes", wrongUserId, WS));

        assertTrue(ex.getMessage().contains("current custodian"));
    }

    @Test
    @DisplayName("Cannot transfer a non-active asset")
    void initiateTransfer_nonActiveAsset_throwsDomainException() {
        UUID assetId = UUID.randomUUID();
        UUID custodianId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();

        Asset asset = buildAsset(assetId, custodianId, AssetStatus.PENDING_DISPOSAL);
        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        DomainException ex = assertThrows(DomainException.class,
                () -> custodyService.initiateTransfer(assetId, targetId, "notes", custodianId, WS));

        assertTrue(ex.getMessage().contains("Only ACTIVE"));
    }

    @Test
    @DisplayName("Cannot transfer asset to yourself")
    void initiateTransfer_toSelf_throwsDomainException() {
        UUID assetId = UUID.randomUUID();
        UUID custodianId = UUID.randomUUID();

        Asset asset = buildAsset(assetId, custodianId, AssetStatus.ACTIVE);
        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        DomainException ex = assertThrows(DomainException.class,
                () -> custodyService.initiateTransfer(assetId, custodianId, "notes", custodianId, WS));

        assertTrue(ex.getMessage().contains("yourself"));
    }

    @Test
    @DisplayName("Only the target custodian can accept a transfer")
    void acceptTransfer_wrongCustodian_throwsDomainException() {
        UUID transferId = UUID.randomUUID();
        UUID toCustodianId = UUID.randomUUID();
        UUID wrongUserId = UUID.randomUUID();

        CustodyTransfer transfer = CustodyTransfer.builder()
                .id(transferId)
                .assetId(UUID.randomUUID())
                .fromCustodianId(UUID.randomUUID())
                .toCustodianId(toCustodianId)
                .status(TransferStatus.PENDING)
                .workspaceId(WS)
                .build();

        when(transferRepo.findByIdAndWorkspaceId(transferId, WS))
                .thenReturn(Optional.of(transfer));

        DomainException ex = assertThrows(DomainException.class,
                () -> custodyService.acceptTransfer(transferId, wrongUserId, WS));

        assertTrue(ex.getMessage().contains("receiving custodian"));
    }

    @Test
    @DisplayName("Cannot accept an already-resolved transfer")
    void acceptTransfer_alreadyResolved_throwsDomainException() {
        UUID transferId = UUID.randomUUID();
        UUID toCustodianId = UUID.randomUUID();

        CustodyTransfer transfer = CustodyTransfer.builder()
                .id(transferId)
                .assetId(UUID.randomUUID())
                .fromCustodianId(UUID.randomUUID())
                .toCustodianId(toCustodianId)
                .status(TransferStatus.APPROVED)
                .workspaceId(WS)
                .build();

        when(transferRepo.findByIdAndWorkspaceId(transferId, WS))
                .thenReturn(Optional.of(transfer));

        DomainException ex = assertThrows(DomainException.class,
                () -> custodyService.acceptTransfer(transferId, toCustodianId, WS));

        assertTrue(ex.getMessage().contains("no longer pending"));
    }

    @Test
    @DisplayName("Successful transfer changes asset status to IN_TRANSFER")
    void initiateTransfer_success_setsInTransferStatus() {
        UUID assetId = UUID.randomUUID();
        UUID custodianId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();

        Asset asset = buildAsset(assetId, custodianId, AssetStatus.ACTIVE);
        User currentCustodian = User.builder()
                .id(custodianId)
                .email("from@test.com")
                .displayName("Custodian 1_demo")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .passwordHash("hash")
                .build();
        User target = User.builder()
                .id(targetId)
                .email("target@test.com")
                .displayName("Custodian 2_demo")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .passwordHash("hash")
                .build();

        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(userRepo.findByIdAndWorkspaceId(targetId, WS)).thenReturn(Optional.of(target));
        when(userRepo.findByIdAndWorkspaceId(custodianId, WS)).thenReturn(Optional.of(currentCustodian));
        when(assetRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(transferRepo.save(any())).thenAnswer(inv -> {
            CustodyTransfer transfer = inv.getArgument(0);
            transfer.setId(transferId);
            return transfer;
        });

        CustodyTransfer result = custodyService.initiateTransfer(
                assetId, targetId, "Quarterly rotation", custodianId, WS);

        assertEquals(TransferStatus.PENDING, result.getStatus());
        assertEquals(custodianId, result.getFromCustodianId());
        assertEquals(targetId, result.getToCustodianId());
        assertEquals(AssetStatus.IN_TRANSFER, asset.getStatus());
        verify(auditService).createEntry(eq(assetId), eq(custodianId), eq(AuditAction.TRANSFER_INITIATED),
                eq("Test Asset — to Custodian 2_demo"), eq(WS));
        verify(notificationService).create(eq(targetId), eq(NotificationType.TRANSFER_REQUESTED),
                eq("Custody Transfer Request"),
                eq("Test Asset — from Custodian 1_demo"),
                eq(transferId), eq(WS));
    }

    @Test
    @DisplayName("Accept transfer uses display names in audit and sender notification")
    void acceptTransfer_success_usesDisplayNames() {
        UUID transferId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID fromCustodianId = UUID.randomUUID();
        UUID toCustodianId = UUID.randomUUID();

        CustodyTransfer transfer = CustodyTransfer.builder()
                .id(transferId)
                .assetId(assetId)
                .fromCustodianId(fromCustodianId)
                .toCustodianId(toCustodianId)
                .status(TransferStatus.PENDING)
                .workspaceId(WS)
                .build();
        Asset asset = buildAsset(assetId, fromCustodianId, AssetStatus.IN_TRANSFER);
        User fromCustodian = User.builder()
                .id(fromCustodianId)
                .email("from@test.com")
                .displayName("Custodian 1_demo")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .passwordHash("hash")
                .build();
        User toCustodian = User.builder()
                .id(toCustodianId)
                .email("to@test.com")
                .displayName("Custodian 2_demo")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .passwordHash("hash")
                .build();

        when(transferRepo.findByIdAndWorkspaceId(transferId, WS)).thenReturn(Optional.of(transfer));
        when(transferRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(assetRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.findByIdAndWorkspaceId(fromCustodianId, WS)).thenReturn(Optional.of(fromCustodian));
        when(userRepo.findByIdAndWorkspaceId(toCustodianId, WS)).thenReturn(Optional.of(toCustodian));

        CustodyTransfer result = custodyService.acceptTransfer(transferId, toCustodianId, WS);

        assertEquals(TransferStatus.APPROVED, result.getStatus());
        assertEquals(AssetStatus.ACTIVE, asset.getStatus());
        assertEquals(toCustodianId, asset.getCustodianId());
        verify(auditService).createEntry(eq(assetId), eq(toCustodianId), eq(AuditAction.TRANSFER_ACCEPTED),
                eq("Test Asset — from Custodian 1_demo"), eq(WS));
        verify(notificationService).create(eq(fromCustodianId), eq(NotificationType.TRANSFER_COMPLETED),
                eq("Transfer Accepted"),
                eq("Test Asset — accepted by Custodian 2_demo"),
                eq(transferId), eq(WS));
    }

    @Test
    @DisplayName("Reject transfer keeps sender name in audit and recipient name in notification")
    void rejectTransfer_success_usesDisplayNames() {
        UUID transferId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID fromCustodianId = UUID.randomUUID();
        UUID toCustodianId = UUID.randomUUID();

        CustodyTransfer transfer = CustodyTransfer.builder()
                .id(transferId)
                .assetId(assetId)
                .fromCustodianId(fromCustodianId)
                .toCustodianId(toCustodianId)
                .status(TransferStatus.PENDING)
                .workspaceId(WS)
                .build();
        Asset asset = buildAsset(assetId, fromCustodianId, AssetStatus.IN_TRANSFER);
        User fromCustodian = User.builder()
                .id(fromCustodianId)
                .email("from@test.com")
                .displayName("Custodian 1_demo")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .passwordHash("hash")
                .build();
        User rejectingCustodian = User.builder()
                .id(toCustodianId)
                .email("to@test.com")
                .displayName("Custodian 2_demo")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .passwordHash("hash")
                .build();

        when(transferRepo.findByIdAndWorkspaceId(transferId, WS)).thenReturn(Optional.of(transfer));
        when(transferRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(assetRepo.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(assetRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.findByIdAndWorkspaceId(fromCustodianId, WS)).thenReturn(Optional.of(fromCustodian));
        when(userRepo.findByIdAndWorkspaceId(toCustodianId, WS)).thenReturn(Optional.of(rejectingCustodian));

        CustodyTransfer result = custodyService.rejectTransfer(transferId, toCustodianId, WS);

        assertEquals(TransferStatus.REJECTED, result.getStatus());
        assertEquals(AssetStatus.ACTIVE, asset.getStatus());
        verify(auditService).createEntry(eq(assetId), eq(toCustodianId), eq(AuditAction.TRANSFER_REJECTED),
                eq("Test Asset — from Custodian 1_demo"), eq(WS));
        verify(notificationService).create(eq(fromCustodianId), eq(NotificationType.TRANSFER_REJECTED),
                eq("Transfer Rejected"),
                eq("Test Asset — rejected by Custodian 2_demo"),
                eq(transferId), eq(WS));
    }

    @Test
    @DisplayName("Page position uses createdAt desc sort for transfer focus")
    void findUserTransferPagePosition_createdAtDesc() {
        UUID userId = UUID.randomUUID();
        UUID transferOldId = UUID.randomUUID();
        UUID transferMidId = UUID.randomUUID();
        UUID transferNewId = UUID.randomUUID();

        CustodyTransfer oldTransfer = CustodyTransfer.builder()
                .id(transferOldId)
                .assetId(UUID.randomUUID())
                .status(TransferStatus.PENDING)
                .createdAt(Instant.parse("2026-01-01T10:00:00Z"))
                .workspaceId(WS)
                .build();
        CustodyTransfer midTransfer = CustodyTransfer.builder()
                .id(transferMidId)
                .assetId(UUID.randomUUID())
                .status(TransferStatus.PENDING)
                .createdAt(Instant.parse("2026-01-01T11:00:00Z"))
                .workspaceId(WS)
                .build();
        CustodyTransfer newTransfer = CustodyTransfer.builder()
                .id(transferNewId)
                .assetId(UUID.randomUUID())
                .status(TransferStatus.PENDING)
                .createdAt(Instant.parse("2026-01-01T12:00:00Z"))
                .workspaceId(WS)
                .build();

        when(transferRepo.findByWorkspaceIdAndFromCustodianIdOrWorkspaceIdAndToCustodianId(WS, userId, WS, userId))
                .thenReturn(List.of(oldTransfer, midTransfer, newTransfer));

        var pos = custodyService.findUserTransferPagePosition(transferMidId, userId, WS, "ALL", 1, "createdAt", "desc");

        assertEquals(1, pos.page());
        assertEquals(0, pos.indexOnPage());
    }

    @Test
    @DisplayName("Page position supports assetName asc sort for transfer focus")
    void findUserTransferPagePosition_assetNameAsc() {
        UUID userId = UUID.randomUUID();
        UUID assetA = UUID.randomUUID();
        UUID assetZ = UUID.randomUUID();

        CustodyTransfer zetaTransfer = CustodyTransfer.builder()
                .id(UUID.randomUUID())
                .assetId(assetZ)
                .status(TransferStatus.PENDING)
                .workspaceId(WS)
                .build();
        CustodyTransfer alphaTransfer = CustodyTransfer.builder()
                .id(UUID.randomUUID())
                .assetId(assetA)
                .status(TransferStatus.PENDING)
                .workspaceId(WS)
                .build();

        when(transferRepo.findByWorkspaceIdAndFromCustodianIdOrWorkspaceIdAndToCustodianId(WS, userId, WS, userId))
                .thenReturn(List.of(zetaTransfer, alphaTransfer));
        when(assetRepo.findByIdAndWorkspaceId(assetA, WS))
                .thenReturn(Optional.of(Asset.builder().id(assetA).name("Alpha Device").workspaceId(WS).build()));
        when(assetRepo.findByIdAndWorkspaceId(assetZ, WS))
                .thenReturn(Optional.of(Asset.builder().id(assetZ).name("Zeta Device").workspaceId(WS).build()));

        var pos = custodyService.findUserTransferPagePosition(zetaTransfer.getId(), userId, WS, "ALL", 1, "assetName", "asc");

        assertEquals(1, pos.page());
        assertEquals(0, pos.indexOnPage());
    }

    @Test
    @DisplayName("Page position supports status sort asc with stable id tie-break")
    void findUserTransferPagePosition_statusAsc() {
        UUID userId = UUID.randomUUID();
        UUID lowerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID higherId = UUID.fromString("00000000-0000-0000-0000-0000000000ff");

        CustodyTransfer lowerPending = CustodyTransfer.builder()
                .id(lowerId)
                .assetId(UUID.randomUUID())
                .status(TransferStatus.PENDING)
                .workspaceId(WS)
                .build();
        CustodyTransfer higherPending = CustodyTransfer.builder()
                .id(higherId)
                .assetId(UUID.randomUUID())
                .status(TransferStatus.PENDING)
                .workspaceId(WS)
                .build();

        when(transferRepo.findByWorkspaceIdAndFromCustodianIdOrWorkspaceIdAndToCustodianId(WS, userId, WS, userId))
                .thenReturn(List.of(higherPending, lowerPending));

        var pos = custodyService.findUserTransferPagePosition(higherId, userId, WS, "ALL", 25, "status", "asc");

        assertEquals(0, pos.page());
        assertEquals(1, pos.indexOnPage());
    }
}
