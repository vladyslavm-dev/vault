package dev.vladyslavm.vault.integration;

import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.model.enums.TransferStatus;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import dev.vladyslavm.vault.repository.NotificationRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AssetLocationPolicy;
import dev.vladyslavm.vault.service.AuditService;
import dev.vladyslavm.vault.service.SeederService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SeederIntegrationTest extends IntegrationTestBase {

    private static final Set<String> EXPECTED_ASSET_NAMES = Set.of(
            "Access Badge Set",
            "Recovery Key Pack",
            "Admin Access Token",
            "Engineer Laptop",
            "Signing Token",
            "Test Phone",
            "Neural Processor",
            "Processor Test Board",
            "Chip Sample Tray",
            "Memory Upgrade Kit",
            "Core Switch",
            "Storage Node",
            "Gold Reserve Bar",
            "Treasury Bond File",
            "Escrow Packet",
            "Evidence Drive",
            "Patent Filing Packet",
            "Audit Token",
            "Backup Tape",
            "Archive Drive",
            "Escrow Binder",
            "Pre-release Mockup",
            "Campaign Drive",
            "Event Pass Batch"
    );

    private static final Set<String> ISSUE_REASONS = Set.of(
            "Broken seal",
            "Physical damage",
            "Device fault",
            "Record mismatch"
    );

    private static final Set<String> DISPOSAL_REASONS = Set.of(
            "Failed inspection",
            "Damaged beyond repair",
            "Obsolete unit",
            "Retention expired"
    );

    @Autowired SeederService seederService;
    @Autowired UserRepository userRepository;
    @Autowired AssetRepository assetRepository;
    @Autowired AuditEntryRepository auditEntryRepository;
    @Autowired CustodyTransferRepository custodyTransferRepository;
    @Autowired NotificationRepository notificationRepository;
    @Autowired AuditService auditService;

    @Test
    @DisplayName("Seeder creates baseline users and clones 20 random assets from TEMPLATE")
    void seedWorkspace_clones20AssetsAnd6Users() {
        String ws = UUID.randomUUID().toString();

        seederService.seedWorkspace(ws, Role.VAULT_MANAGER);

        long userCount = userRepository.countByWorkspaceId(ws);
        long assetCount = assetRepository.countByWorkspaceId(ws);

        assertEquals(6, userCount, "Should create baseline demo users including two custodians and one disabled former-employee account");
        assertEquals(20, assetCount, "Should clone exactly 20 assets from TEMPLATE");
    }

    @Test
    @DisplayName("Every workspace gets one tampered real workflow audit entry after full seeding")
    void seedWorkspace_alwaysTampersOneHash() {
        String ws = UUID.randomUUID().toString();
        Instant beforeSeed = Instant.now().minusSeconds(1);

        seederService.seedWorkspace(ws, Role.ADMIN);
        Instant afterSeed = Instant.now().plusSeconds(1);

        var report = auditService.verifyChainIntegrity(ws);
        var auditEntries = auditEntryRepository.findByWorkspaceIdOrderByCreatedAtAsc(ws);
        Set<AuditAction> allowedActions = EnumSet.of(
                AuditAction.TRANSFER_INITIATED,
                AuditAction.ISSUE_REPORTED,
                AuditAction.DISPOSAL_REQUESTED
        );

        assertFalse(report.valid(), "Seeded chain should have exactly one integrity error");
        assertEquals(1, report.errors().size(), "Seeded chain should include exactly one tampered entry");
        assertEquals(48, report.totalEntries(), "Seeded audit trail should include create/assign entries plus workflow actions");
        assertEquals(20, auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.CREATED).count());
        assertEquals(18, auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.UPDATED).count());
        assertEquals(4, auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.TRANSFER_INITIATED).count());
        assertEquals(4, auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.ISSUE_REPORTED).count());
        assertEquals(2, auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.DISPOSAL_REQUESTED).count());
        assertTrue(auditEntries.stream().allMatch(entry ->
                        !entry.getCreatedAt().isBefore(beforeSeed) && !entry.getCreatedAt().isAfter(afterSeed)),
                "Seeded audit entries should use real seed-time timestamps");
        assertTrue(auditEntries.stream()
                        .map(AuditEntry::getCreatedAt)
                        .distinct()
                        .count() == auditEntries.size(),
                "Seeded audit timestamps should be unique for deterministic ordering");
        assertTrue(report.errors().stream()
                        .map(AuditService.IntegrityError::entryId)
                        .map(id -> auditEntries.stream().filter(entry -> entry.getId().equals(id)).findFirst().orElseThrow())
                        .allMatch(entry -> allowedActions.contains(entry.getAction())),
                "The single tampered seeded entry should still come from a real workflow action");
    }

    @Test
    @DisplayName("Tampered entry exists regardless of primary role")
    void seedWorkspace_custodianScenario_alsoTampered() {
        String ws = UUID.randomUUID().toString();

        seederService.seedWorkspace(ws, Role.CUSTODIAN);

        var report = auditService.verifyChainIntegrity(ws);

        assertFalse(report.valid(), "Custodian-seeded chain should also have integrity error");
        assertEquals(1, report.errors().size());
    }

    @Test
    @DisplayName("TEMPLATE assets are never modified by seeding")
    void seedWorkspace_templateUntouched() {
        long templateAssetsBefore = assetRepository
                .findByWorkspaceIdAndStatus("TEMPLATE", AssetStatus.ACTIVE).size();

        seederService.seedWorkspace(UUID.randomUUID().toString(), Role.VAULT_MANAGER);
        seederService.seedWorkspace(UUID.randomUUID().toString(), Role.CUSTODIAN);

        long templateAssetsAfter = assetRepository
                .findByWorkspaceIdAndStatus("TEMPLATE", AssetStatus.ACTIVE).size();

        assertEquals(templateAssetsBefore, templateAssetsAfter,
                "TEMPLATE assets must never be modified by workspace seeding");
    }

    @Test
    @DisplayName("Vault Manager scenario seeds deterministic workload users/assets")
    void seedWorkspace_managerScenario_pendingDisposals() {
        String ws = UUID.randomUUID().toString();

        seederService.seedWorkspace(ws, Role.VAULT_MANAGER);

        long users = userRepository.countByWorkspaceId(ws);
        long assets = assetRepository.countByWorkspaceId(ws);
        assertEquals(6, users);
        assertEquals(20, assets);

        var workspaceUsers = userRepository.findByWorkspaceId(ws);
        long lockedUsers = workspaceUsers.stream().filter(u -> u.isSystemLocked()).count();
        assertEquals(1, lockedUsers, "Only Former Employee should be system-locked");

        var former = workspaceUsers.stream()
                .filter(u -> "Former Employee".equals(u.getDisplayName()))
                .findFirst()
                .orElseThrow();
        var manager = workspaceUsers.stream()
                .filter(u -> u.getRole() == Role.VAULT_MANAGER)
                .findFirst()
                .orElseThrow();
        var admin = workspaceUsers.stream()
                .filter(u -> u.getRole() == Role.ADMIN)
                .findFirst()
                .orElseThrow();
        assertFalse(former.isActive(), "Former Employee must be seeded disabled");
        assertTrue(former.isSystemLocked(), "Former Employee must be seeded protected");

        var workspaceAssets = assetRepository.findByWorkspaceIdAndStatusIn(ws, EnumSet.allOf(AssetStatus.class).stream().toList());
        assertEquals(20, workspaceAssets.size());
        assertTrue(workspaceAssets.stream().allMatch(asset -> EXPECTED_ASSET_NAMES.contains(asset.getName())),
                "Seeded assets should come from the approved 24-item catalog");
        assertTrue(workspaceAssets.stream().allMatch(asset -> AssetLocationPolicy.HOME_LOCATIONS.contains(asset.getHomeLocation())),
                "Seeded assets should use only approved home locations");
        assertTrue(workspaceAssets.stream().allMatch(asset -> asset.getName().length() <= 20),
                "Seeded asset names should respect the 20-character cap");
        assertTrue(workspaceAssets.stream()
                        .filter(asset -> asset.getCategory().name().equals("FINANCIAL"))
                        .allMatch(asset -> asset.getEstimatedValue() != null && asset.getEstimatedValue().signum() > 0),
                "Financial seeded assets should carry an Estimated Value");
        assertTrue(workspaceAssets.stream()
                        .filter(asset -> !asset.getCategory().name().equals("FINANCIAL"))
                        .allMatch(asset -> asset.getEstimatedValue() == null),
                "Non-financial seeded assets should not carry an Estimated Value");

        long issueReported = assetRepository.findByWorkspaceIdAndStatus(ws, AssetStatus.ISSUE_REPORTED).size();
        long pendingDisposal = assetRepository.findByWorkspaceIdAndStatus(ws, AssetStatus.PENDING_DISPOSAL).size();
        long unassignedActive = workspaceAssets.stream()
                .filter(asset -> asset.getStatus() == AssetStatus.ACTIVE && asset.getCustodianId() == null)
                .count();
        long formerEmployeeHeldActive = workspaceAssets.stream()
                .filter(asset -> asset.getStatus() == AssetStatus.ACTIVE)
                .filter(asset -> former.getId().equals(asset.getCustodianId()))
                .count();
        assertEquals(2, issueReported, "Seeder should leave exactly two open issue-reported assets");
        assertEquals(2, pendingDisposal, "Seeder should create exactly two pending-disposal assets");
        assertEquals(2, unassignedActive, "Seeder should expose two unassigned ACTIVE assets immediately");
        assertEquals(1, formerEmployeeHeldActive, "Seeder should leave one ACTIVE asset on Former Employee");

        long syntheticIssueNoise = notificationRepository.findAll().stream()
                .filter(n -> ws.equals(n.getWorkspaceId()))
                .filter(n -> n.getType() == NotificationType.ISSUE_REPORTED)
                .filter(n -> n.getBody() != null && n.getBody().contains("Disposal review required"))
                .count();
        var managerIssueNotifications = notificationRepository
                .findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(manager.getId(), ws)
                .stream()
                .filter(n -> n.getType() == NotificationType.ISSUE_REPORTED)
                .toList();
        var adminIssueNotifications = notificationRepository
                .findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(admin.getId(), ws)
                .stream()
                .filter(n -> n.getType() == NotificationType.ISSUE_REPORTED)
                .toList();
        assertEquals(0, syntheticIssueNoise, "Seeder self-assessment flow should not emit synthetic issue notifications");
        assertEquals(2, managerIssueNotifications.size(), "Vault Manager should start with notifications for the two open seeded issues");
        assertEquals(2, adminIssueNotifications.size(), "Admin should start with notifications for the two open seeded issues");
    }

    @Test
    @DisplayName("Seeded untouched assets carry the same first audit rows as real UI flows")
    void seedWorkspace_initialAuditRowsMatchRealFlow() {
        String ws = UUID.randomUUID().toString();

        seederService.seedWorkspace(ws, Role.VAULT_MANAGER);

        var former = userRepository.findByWorkspaceIdAndRole(ws, Role.CUSTODIAN).stream()
                .filter(user -> !user.isActive())
                .findFirst()
                .orElseThrow();

        Asset unassignedAsset = assetRepository.findByWorkspaceIdAndStatus(ws, AssetStatus.ACTIVE).stream()
                .filter(asset -> asset.getCustodianId() == null)
                .findFirst()
                .orElseThrow();
        Asset assignedAsset = assetRepository.findByWorkspaceIdAndStatus(ws, AssetStatus.ACTIVE).stream()
                .filter(asset -> asset.getCustodianId() != null)
                .filter(asset -> !former.getId().equals(asset.getCustodianId()))
                .findFirst()
                .orElseThrow();
        Asset formerEmployeeAsset = assetRepository.findByWorkspaceIdAndStatus(ws, AssetStatus.ACTIVE).stream()
                .filter(asset -> former.getId().equals(asset.getCustodianId()))
                .findFirst()
                .orElseThrow();

        var unassignedHistory = auditService.getAssetHistory(unassignedAsset.getId(), ws);
        var assignedHistory = auditService.getAssetHistory(assignedAsset.getId(), ws);
        var formerEmployeeHistory = auditService.getAssetHistory(formerEmployeeAsset.getId(), ws);

        assertEquals(List.of(AuditAction.CREATED),
                unassignedHistory.stream().map(entry -> entry.getAction()).toList());
        assertIterableEquals(List.of(unassignedAsset.getName()),
                unassignedHistory.stream().map(entry -> entry.getDescription()).toList());

        assertEquals(List.of(AuditAction.CREATED, AuditAction.UPDATED),
                assignedHistory.stream().map(entry -> entry.getAction()).limit(2).toList());
        assertEquals(assignedAsset.getName(), assignedHistory.get(0).getDescription());
        assertTrue(assignedHistory.get(1).getDescription().startsWith(assignedAsset.getName() + " — assigned to "));

        assertEquals(List.of(AuditAction.CREATED, AuditAction.UPDATED),
                formerEmployeeHistory.stream().map(entry -> entry.getAction()).toList());
        assertEquals(formerEmployeeAsset.getName(), formerEmployeeHistory.get(0).getDescription());
        assertEquals(formerEmployeeAsset.getName() + " — assigned to Former Employee",
                formerEmployeeHistory.get(1).getDescription());
    }

    @Test
    @DisplayName("Seeder splits assets across both custodians and creates disjoint seeded workflow state")
    void seedWorkspace_custodianSplitAndTransferDirections() {
        String ws = UUID.randomUUID().toString();

        seederService.seedWorkspace(ws, Role.ADMIN);

        var custodians = userRepository.findByWorkspaceIdAndRole(ws, Role.CUSTODIAN).stream()
                .filter(user -> user.isActive() && !user.isSystemLocked())
                .toList();
        assertEquals(2, custodians.size(), "Seeder should create exactly two active custodians");

        var allAssets = assetRepository.findByWorkspaceIdAndStatusIn(ws, EnumSet.allOf(AssetStatus.class).stream().toList());
        long firstCustodianAssets = allAssets.stream()
                .filter(asset -> custodians.get(0).getId().equals(asset.getCustodianId()))
                .count();
        long secondCustodianAssets = allAssets.stream()
                .filter(asset -> custodians.get(1).getId().equals(asset.getCustodianId()))
                .count();
        long unassignedAssets = allAssets.stream().filter(asset -> asset.getCustodianId() == null).count();
        var formerEmployee = userRepository.findByWorkspaceIdAndRole(ws, Role.CUSTODIAN).stream()
                .filter(user -> !user.isActive())
                .findFirst()
                .orElseThrow();
        long formerEmployeeAssets = allAssets.stream()
                .filter(asset -> formerEmployee.getId().equals(asset.getCustodianId()))
                .count();
        assertEquals(9, firstCustodianAssets, "Seeder should assign nine assets to the first active custodian");
        assertEquals(8, secondCustodianAssets, "Seeder should assign eight assets to the second active custodian");
        assertEquals(2, unassignedAssets, "Seeder should leave two assets unassigned");
        assertEquals(1, formerEmployeeAssets, "Seeder should leave one ACTIVE asset on the disabled Former Employee");

        var pendingTransfers = custodyTransferRepository.findByWorkspaceIdAndStatus(ws, TransferStatus.PENDING);
        assertEquals(4, pendingTransfers.size(),
                "Seeder should create exactly four pending transfers, got: " + pendingTransfers.size());
        assertTrue(pendingTransfers.stream().allMatch(transfer -> "Routine handoff".equals(transfer.getNotes())),
                "Seeded transfers should use the approved seeded-only transfer note");

        long forward = pendingTransfers.stream()
                .filter(t -> t.getFromCustodianId().equals(custodians.get(0).getId()))
                .filter(t -> t.getToCustodianId().equals(custodians.get(1).getId()))
                .count();
        long backward = pendingTransfers.stream()
                .filter(t -> t.getFromCustodianId().equals(custodians.get(1).getId()))
                .filter(t -> t.getToCustodianId().equals(custodians.get(0).getId()))
                .count();

        assertEquals(2, forward,
                "Seeder should create two pending transfers from custodian 1 to custodian 2");
        assertEquals(2, backward,
                "Seeder should create two pending transfers from custodian 2 to custodian 1");

        long issueReported = assetRepository.findByWorkspaceIdAndStatus(ws, AssetStatus.ISSUE_REPORTED).size();
        long pendingDisposal = assetRepository.findByWorkspaceIdAndStatus(ws, AssetStatus.PENDING_DISPOSAL).size();
        long active = assetRepository.findByWorkspaceIdAndStatus(ws, AssetStatus.ACTIVE).size();

        assertEquals(2, issueReported, "Seeder should leave two issue-reported assets");
        assertEquals(2, pendingDisposal, "Seeder should create two pending-disposal assets");
        assertEquals(20, pendingTransfers.size() + issueReported + pendingDisposal + active,
                "Seeded asset states should remain disjoint and account for all 20 cloned assets");
        assertTrue(pendingTransfers.stream()
                        .map(transfer -> assetRepository.findByIdAndWorkspaceId(transfer.getAssetId(), ws).orElseThrow())
                        .allMatch(asset -> custodians.stream().anyMatch(user -> user.getId().equals(asset.getCustodianId()))),
                "Seeded transfer rows must originate only from active-custodian assets");

        Map<UUID, AssetStatus> seededStatuses = assetRepository.findByWorkspaceIdAndStatusIn(ws, EnumSet.allOf(AssetStatus.class).stream().toList())
                .stream()
                .collect(java.util.stream.Collectors.toMap(asset -> asset.getId(), asset -> asset.getStatus()));
        assertTrue(seededStatuses.entrySet().stream()
                        .filter(entry -> entry.getValue() == AssetStatus.ISSUE_REPORTED)
                        .allMatch(entry -> "Material Review Hold".equals(AssetLocationPolicy.displayLocationFor(entry.getValue(),
                                assetRepository.findByIdAndWorkspaceId(entry.getKey(), ws).orElseThrow().getHomeLocation()))),
                "Issue-reported assets should resolve to Material Review Hold");
        assertTrue(seededStatuses.entrySet().stream()
                        .filter(entry -> entry.getValue() == AssetStatus.PENDING_DISPOSAL)
                        .allMatch(entry -> "Red Tag Storage".equals(AssetLocationPolicy.displayLocationFor(entry.getValue(),
                                assetRepository.findByIdAndWorkspaceId(entry.getKey(), ws).orElseThrow().getHomeLocation()))),
                "Pending-disposal assets should resolve to Red Tag Storage");

        var auditEntries = auditEntryRepository.findByWorkspaceIdOrderByCreatedAtAsc(ws);
        long createdAuditCount = auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.CREATED).count();
        long updatedAuditCount = auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.UPDATED).count();
        long transferAuditCount = auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.TRANSFER_INITIATED).count();
        long issueAuditCount = auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.ISSUE_REPORTED).count();
        long disposalAuditCount = auditEntries.stream().filter(entry -> entry.getAction() == AuditAction.DISPOSAL_REQUESTED).count();

        assertEquals(20, createdAuditCount, "Seeder should create one CREATED audit row per seeded asset");
        assertEquals(18, updatedAuditCount, "Seeder should create one assignment UPDATED row per initially assigned asset");
        assertEquals(pendingTransfers.size(), transferAuditCount, "Each seeded transfer should produce one transfer audit row");
        assertEquals(4, issueAuditCount,
                "Seeder should create exactly four issue audit rows (2 disposals + 2 open issues)");
        assertEquals(2, disposalAuditCount, "Seeder should create two disposal-request audit rows");
        assertTrue(auditEntries.stream()
                        .filter(entry -> entry.getAction() == AuditAction.ISSUE_REPORTED)
                        .map(entry -> entry.getDescription().substring(entry.getDescription().indexOf(" — ") + 3))
                        .allMatch(ISSUE_REASONS::contains),
                "Issue audit rows should use the approved issue reasons");
        assertTrue(auditEntries.stream()
                        .filter(entry -> entry.getAction() == AuditAction.DISPOSAL_REQUESTED)
                        .map(entry -> entry.getDescription().substring(entry.getDescription().indexOf(" — ") + 3))
                        .allMatch(DISPOSAL_REASONS::contains),
                "Disposal audit rows should use the approved disposal reasons");
    }
}
