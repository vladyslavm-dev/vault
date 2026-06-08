package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.dto.asset.CreateAssetRequest;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AssetReferenceIdService;
import dev.vladyslavm.vault.service.AssetService;
import dev.vladyslavm.vault.service.AuditService;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssetServiceTest {

    @Mock AssetRepository assetRepository;
    @Mock AuditService auditService;
    @Mock NotificationService notificationService;
    @Mock UserRepository userRepository;
    @Mock AssetReferenceIdService assetReferenceIdService;

    @InjectMocks
    AssetService assetService;

    static final String WS = "test-workspace";
    final UUID custodianId = UUID.randomUUID();
    final UUID userId = UUID.randomUUID();

    @BeforeEach
    void initSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private CreateAssetRequest hardwareRequest(String name) {
        return hardwareRequest(name, custodianId);
    }

    private CreateAssetRequest hardwareRequest(String name, UUID requestedCustodianId) {
        return new CreateAssetRequest(
                name,
                "desc",
                "HARDWARE",
                null,
                "Server Room",
                requestedCustodianId
        );
    }

    private User custodian(UUID id, boolean active) {
        return User.builder()
                .id(id)
                .email("custodian@test.com")
                .passwordHash("hash")
                .displayName(active ? "Custodian" : "Former Employee")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .active(active)
                .isDemo(true)
                .build();
    }

    @Test
    @DisplayName("Asset limit: workspace at 50 assets throws DomainException")
    void create_whenWorkspaceAt50Assets_throwsDomainException() {
        when(assetRepository.countByWorkspaceId(WS)).thenReturn(50L);

        DomainException ex = assertThrows(DomainException.class,
                () -> assetService.create(hardwareRequest("TestAsset"), userId, WS));

        assertTrue(ex.getMessage().contains("50"));
        assertTrue(ex.getMessage().toLowerCase().contains("limited"));
    }

    @Test
    @DisplayName("Asset limit: workspace at 49 assets succeeds")
    void create_whenWorkspaceAt49Assets_succeeds() {
        when(assetRepository.countByWorkspaceId(WS)).thenReturn(49L);
        when(assetRepository.existsByWorkspaceIdAndNameIgnoreCase(eq(WS), anyString())).thenReturn(false);
        when(userRepository.findByIdAndWorkspaceId(custodianId, WS))
                .thenReturn(Optional.of(custodian(custodianId, true)));
        when(assetReferenceIdService.generate(WS)).thenReturn("AST-1A2B3C4D");
        UUID savedId = UUID.randomUUID();
        when(assetRepository.save(any(Asset.class))).thenAnswer(inv -> {
            Asset asset = inv.getArgument(0);
            asset.setId(savedId);
            return asset;
        });

        Asset result = assetService.create(hardwareRequest("TestAsset"), userId, WS);

        assertNotNull(result);
        assertEquals("AST-1A2B3C4D", result.getReferenceId());
        assertNull(result.getEstimatedValue());
        assertEquals(custodianId, result.getCustodianId());
        verify(auditService).createEntry(eq(savedId), eq(userId), eq(AuditAction.CREATED),
                eq("TestAsset"), eq(WS), any(Instant.class));
        verify(auditService).createEntry(eq(savedId), eq(userId), eq(AuditAction.UPDATED),
                eq("TestAsset — assigned to Custodian"), eq(WS), any(Instant.class));
    }

    @Test
    @DisplayName("Asset creation supports unassigned assets")
    void create_withoutCustodian_succeedsAsUnassigned() {
        when(assetRepository.countByWorkspaceId(WS)).thenReturn(0L);
        when(assetRepository.existsByWorkspaceIdAndNameIgnoreCase(eq(WS), anyString())).thenReturn(false);
        when(assetReferenceIdService.generate(WS)).thenReturn("AST-UNASSIGN");
        when(assetRepository.save(any(Asset.class))).thenAnswer(inv -> {
            Asset asset = inv.getArgument(0);
            asset.setId(UUID.randomUUID());
            return asset;
        });

        Asset result = assetService.create(hardwareRequest("Vault Asset", null), userId, WS);

        assertNotNull(result);
        assertNull(result.getCustodianId());
        verify(userRepository, never()).findByIdAndWorkspaceId(any(), anyString());
        verify(auditService).createEntry(any(UUID.class), eq(userId), eq(AuditAction.CREATED),
                eq("Vault Asset"), eq(WS), any(Instant.class));
    }

    @Test
    @DisplayName("Duplicate name (case-insensitive) throws DomainException")
    void create_whenDuplicateNameIgnoreCase_throwsDomainException() {
        when(assetRepository.countByWorkspaceId(WS)).thenReturn(0L);
        when(assetRepository.existsByWorkspaceIdAndNameIgnoreCase(eq(WS), anyString())).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class,
                () -> assetService.create(hardwareRequest("SomeAsset"), userId, WS));

        assertTrue(ex.getMessage().toLowerCase().contains("name already exists"));
    }

    @Test
    @DisplayName("Financial assets require estimated value")
    void create_financialWithoutEstimatedValue_throwsValidation() {
        CreateAssetRequest request = new CreateAssetRequest(
                "Bond File",
                "Treasury records",
                "FINANCIAL",
                null,
                "Finance Unit",
                custodianId
        );

        when(assetRepository.countByWorkspaceId(WS)).thenReturn(0L);
        when(assetRepository.existsByWorkspaceIdAndNameIgnoreCase(eq(WS), anyString())).thenReturn(false);

        DomainException.Validation ex = assertThrows(DomainException.Validation.class,
                () -> assetService.create(request, userId, WS));

        assertEquals("Estimated Value is required for financial assets.", ex.getMessage());
    }

    @Test
    @DisplayName("Non-financial asset creation stores null estimated value even if supplied")
    void create_nonFinancialForcesNullEstimatedValue() {
        CreateAssetRequest request = new CreateAssetRequest(
                "Server Kit",
                "Rack spares",
                "HARDWARE",
                BigDecimal.valueOf(1000),
                "Server Room",
                custodianId
        );

        when(assetRepository.countByWorkspaceId(WS)).thenReturn(0L);
        when(assetRepository.existsByWorkspaceIdAndNameIgnoreCase(eq(WS), anyString())).thenReturn(false);
        when(userRepository.findByIdAndWorkspaceId(custodianId, WS))
                .thenReturn(Optional.of(custodian(custodianId, true)));
        when(assetReferenceIdService.generate(WS)).thenReturn("AST-0A0B0C0D");
        when(assetRepository.save(any(Asset.class))).thenAnswer(inv -> {
            Asset asset = inv.getArgument(0);
            asset.setId(UUID.randomUUID());
            return asset;
        });

        Asset saved = assetService.create(request, userId, WS);

        assertNull(saved.getEstimatedValue());
    }

    @Test
    @DisplayName("Invalid home location throws validation")
    void create_invalidHomeLocation_throwsValidation() {
        CreateAssetRequest request = new CreateAssetRequest(
                "Server Kit",
                "Rack spares",
                "HARDWARE",
                null,
                "Unknown Room",
                custodianId
        );

        when(assetRepository.countByWorkspaceId(WS)).thenReturn(0L);
        when(assetRepository.existsByWorkspaceIdAndNameIgnoreCase(eq(WS), anyString())).thenReturn(false);

        DomainException.Validation ex = assertThrows(DomainException.Validation.class,
                () -> assetService.create(request, userId, WS));

        assertTrue(ex.getMessage().contains("Invalid home location"));
    }

    @Test
    @DisplayName("Happy path: saves asset and creates audit entry")
    void create_whenNoDuplicateAndUnderLimit_savesAssetAndCreatesAuditEntry() {
        when(assetRepository.countByWorkspaceId(WS)).thenReturn(0L);
        when(assetRepository.existsByWorkspaceIdAndNameIgnoreCase(eq(WS), anyString())).thenReturn(false);
        when(userRepository.findByIdAndWorkspaceId(custodianId, WS))
                .thenReturn(Optional.of(custodian(custodianId, true)));
        when(assetReferenceIdService.generate(WS)).thenReturn("AST-ABCDEF12");

        UUID savedId = UUID.randomUUID();
        when(assetRepository.save(any(Asset.class))).thenAnswer(inv -> {
            Asset asset = inv.getArgument(0);
            asset.setId(savedId);
            return asset;
        });

        Asset result = assetService.create(hardwareRequest("NewAsset"), userId, WS);

        assertNotNull(result);
        assertEquals("NewAsset", result.getName());
        assertEquals("AST-ABCDEF12", result.getReferenceId());
        verify(assetRepository, times(2)).save(any(Asset.class));
        verify(auditService).createEntry(eq(savedId), eq(userId), eq(AuditAction.CREATED),
                eq("NewAsset"), eq(WS), any(Instant.class));
        verify(auditService).createEntry(eq(savedId), eq(userId), eq(AuditAction.UPDATED),
                eq("NewAsset — assigned to Custodian"), eq(WS), any(Instant.class));
    }

    @Test
    @DisplayName("Assign unassigned asset to active custodian")
    void assign_unassignedAsset_assignsCustodian() {
        UUID assetId = UUID.randomUUID();
        UUID activeCustodianId = UUID.randomUUID();
        Asset asset = Asset.builder()
                .id(assetId)
                .name("Shared Device")
                .status(AssetStatus.ACTIVE)
                .custodianId(null)
                .workspaceId(WS)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(userRepository.findByIdAndWorkspaceId(activeCustodianId, WS))
                .thenReturn(Optional.of(custodian(activeCustodianId, true)));
        when(assetRepository.save(asset)).thenReturn(asset);

        Asset result = assetService.assign(assetId, activeCustodianId, userId, WS);

        assertEquals(activeCustodianId, result.getCustodianId());
        verify(auditService).createEntry(eq(assetId), eq(userId), eq(AuditAction.UPDATED),
                eq("Shared Device — assigned to Custodian"), eq(WS));
    }

    @Test
    @DisplayName("Unassign is allowed when current custodian is inactive")
    void assign_nullCustodian_unassignsInactiveCustodianAsset() {
        UUID assetId = UUID.randomUUID();
        UUID inactiveCustodianId = UUID.randomUUID();
        Asset asset = Asset.builder()
                .id(assetId)
                .name("Recovered Device")
                .status(AssetStatus.ACTIVE)
                .custodianId(inactiveCustodianId)
                .workspaceId(WS)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(userRepository.findByIdAndWorkspaceId(inactiveCustodianId, WS))
                .thenReturn(Optional.of(custodian(inactiveCustodianId, false)));
        when(assetRepository.save(asset)).thenReturn(asset);

        Asset result = assetService.assign(assetId, null, userId, WS);

        assertNull(result.getCustodianId());
        verify(auditService).createEntry(eq(assetId), eq(userId), eq(AuditAction.UPDATED),
                eq("Recovered Device — unassigned to Vault from Former Employee"), eq(WS));
    }

    @Test
    @DisplayName("Vault Manager cannot override active custodian ownership")
    void assign_activeCustodianAsset_throwsDomainException() {
        UUID assetId = UUID.randomUUID();
        UUID activeCustodianId = UUID.randomUUID();
        Asset asset = Asset.builder()
                .id(assetId)
                .name("Protected Device")
                .status(AssetStatus.ACTIVE)
                .custodianId(activeCustodianId)
                .workspaceId(WS)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(userRepository.findByIdAndWorkspaceId(activeCustodianId, WS))
                .thenReturn(Optional.of(custodian(activeCustodianId, true)));

        DomainException ex = assertThrows(DomainException.class,
                () -> assetService.assign(assetId, UUID.randomUUID(), userId, WS));

        assertTrue(ex.getMessage().contains("active custodians"));
        verify(assetRepository, never()).save(any(Asset.class));
    }

    @Test
    @DisplayName("Report issue sets ISSUE_REPORTED status and notifies Vault Manager")
    void reportIssue_setsIssueReportedAndNotifiesVaultManager() {
        UUID assetId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        Asset asset = Asset.builder()
                .id(assetId)
                .name("Sensitive Device")
                .status(AssetStatus.ACTIVE)
                .custodianId(custodianId)
                .workspaceId(WS)
                .build();

        User manager = User.builder()
                .id(managerId)
                .email("manager@test.com")
                .passwordHash("hash")
                .displayName("Manager")
                .role(Role.VAULT_MANAGER)
                .workspaceId(WS)
                .active(true)
                .isDemo(true)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));
        when(userRepository.findByIdAndWorkspaceId(custodianId, WS))
                .thenReturn(Optional.of(custodian(custodianId, true)));
        when(userRepository.findByWorkspaceIdAndRole(WS, Role.VAULT_MANAGER)).thenReturn(List.of(manager));

        assetService.reportIssue(assetId, "Physical damage", custodianId, WS);

        assertEquals(AssetStatus.ISSUE_REPORTED, asset.getStatus());
        verify(assetRepository).save(asset);
        verify(auditService).createEntry(eq(assetId), eq(custodianId), eq(AuditAction.ISSUE_REPORTED),
                eq("Sensitive Device — Physical damage"), eq(WS));
        verify(notificationService).create(eq(managerId), eq(NotificationType.ISSUE_REPORTED),
                eq("Issue Reported"),
                eq("Sensitive Device — reported by Custodian: Physical damage"),
                eq(assetId), eq(WS));
    }

    @Test
    @DisplayName("Report issue rejects blank reason")
    void reportIssue_blankReason_throwsDomainException() {
        UUID assetId = UUID.randomUUID();
        Asset asset = Asset.builder()
                .id(assetId)
                .name("Sensitive Device")
                .status(AssetStatus.ACTIVE)
                .custodianId(custodianId)
                .workspaceId(WS)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        DomainException ex = assertThrows(DomainException.class,
                () -> assetService.reportIssue(assetId, "   ", custodianId, WS));

        assertTrue(ex.getMessage().contains("required"));
        verify(auditService, never()).createEntry(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Seeder report issue path updates status and audit without notifications")
    void reportIssueForSeeding_suppressesNotifications() {
        UUID assetId = UUID.randomUUID();
        Asset asset = Asset.builder()
                .id(assetId)
                .name("Prototype Board")
                .status(AssetStatus.ACTIVE)
                .custodianId(custodianId)
                .workspaceId(WS)
                .build();

        when(assetRepository.findByIdAndWorkspaceId(assetId, WS)).thenReturn(Optional.of(asset));

        assetService.reportIssueForSeeding(assetId, "Broken seal", custodianId, WS);

        assertEquals(AssetStatus.ISSUE_REPORTED, asset.getStatus());
        verify(assetRepository).save(asset);
        verify(auditService).createEntry(eq(assetId), eq(custodianId), eq(AuditAction.ISSUE_REPORTED),
                eq("Prototype Board — Broken seal"), eq(WS));
        verify(notificationService, never()).create(any(), any(), anyString(), anyString(), any(), anyString());
    }
}
