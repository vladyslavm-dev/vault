package dev.vladyslavm.vault.integration;

import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AssetCategory;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AuditService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuditChainIntegrationTest extends IntegrationTestBase {

    @Autowired AuditService auditService;
    @Autowired AuditEntryRepository auditEntryRepository;
    @Autowired UserRepository userRepository;
    @Autowired AssetRepository assetRepository;

    private User createUser(String email, Role role, String workspaceId) {
        return userRepository.save(User.builder()
                .email(email)
                .passwordHash("$2a$10$testHashValue")
                .displayName(role.name())
                .role(role)
                .workspaceId(workspaceId)
                .isDemo(true)
                .active(true)
                .build());
    }

    private Asset createAsset(UUID custodianId, String workspaceId) {
        return assetRepository.save(Asset.builder()
                .name("Audit Asset")
                .description("Integration test asset for audit chain")
                .category(AssetCategory.HARDWARE)
                .referenceId("AST-%08X".formatted(UUID.randomUUID().hashCode()))
                .estimatedValue(null)
                .status(AssetStatus.ACTIVE)
                .custodianId(custodianId)
                .homeLocation("Server Room")
                .workspaceId(workspaceId)
                .build());
    }

    @Test
    @DisplayName("Audit chain integrity: all entries valid after normal operations")
    void verifyIntegrity_allValid() {
        String ws = UUID.randomUUID().toString();
        User user = createUser("audit-user@test.demo", Role.AUDITOR, ws);
        Asset asset = createAsset(user.getId(), ws);

        auditService.createEntry(asset.getId(), user.getId(), AuditAction.CREATED, "Asset registered", ws);
        auditService.createEntry(asset.getId(), user.getId(), AuditAction.UPDATED, "Description updated", ws);
        auditService.createEntry(asset.getId(), user.getId(), AuditAction.STATUS_CHANGED, "Status changed", ws);
        auditService.createEntry(asset.getId(), user.getId(), AuditAction.TRANSFER_INITIATED, "Transfer started", ws);
        auditService.createEntry(asset.getId(), user.getId(), AuditAction.TRANSFER_ACCEPTED, "Transfer completed", ws);

        var report = auditService.verifyChainIntegrity(ws);

        assertTrue(report.valid(), "Chain should be valid but errors: " + report.errors());
        assertEquals(5, report.totalEntries());
    }

    @Test
    @DisplayName("Audit chain integrity: detects tampered entry via direct DB update")
    void verifyIntegrity_detectsTampering() {
        String ws = UUID.randomUUID().toString();
        User user = createUser("tamper-user@test.demo", Role.AUDITOR, ws);
        Asset asset = createAsset(user.getId(), ws);

        auditService.createEntry(asset.getId(), user.getId(), AuditAction.CREATED, "first", ws);
        AuditEntry second = auditService.createEntry(asset.getId(), user.getId(), AuditAction.UPDATED, "second", ws);
        auditService.createEntry(asset.getId(), user.getId(), AuditAction.STATUS_CHANGED, "third", ws);

        second.setHash("TAMPERED_0000000000000000000000000000000000000000000000000000");
        auditEntryRepository.save(second);

        var report = auditService.verifyChainIntegrity(ws);

        assertFalse(report.valid(), "Chain should detect tampering");
        assertFalse(report.errors().isEmpty());
    }

    @Test
    @DisplayName("Audit chain integrity: later valid actions do not heal a tampered real row")
    void verifyIntegrity_tamperedRowStaysBrokenAfterLaterValidAction() {
        String ws = UUID.randomUUID().toString();
        User user = createUser("workflow-user@test.demo", Role.VAULT_MANAGER, ws);
        Asset asset = createAsset(user.getId(), ws);

        auditService.createEntry(asset.getId(), user.getId(), AuditAction.TRANSFER_INITIATED,
                asset.getName() + " -> Custodian 2_demo", ws);
        AuditEntry tampered = auditService.createEntry(asset.getId(), user.getId(), AuditAction.DISPOSAL_REQUESTED,
                asset.getName() + " — Retention expired", ws);
        auditService.createEntry(asset.getId(), user.getId(), AuditAction.UPDATED,
                "Asset updated after tamper", ws);

        String originalHash = tampered.getHash();
        String corruptedHash = (originalHash.charAt(0) == '0' ? "1" : "0") + originalHash.substring(1);
        tampered.setHash(corruptedHash);
        auditEntryRepository.save(tampered);

        var report = auditService.verifyChainIntegrity(ws);

        assertFalse(report.valid(), "Tampered row should remain broken after later valid actions");
        assertEquals(1, report.errors().size(), "Only the directly tampered row should be flagged");
        assertEquals(tampered.getId(), report.errors().getFirst().entryId());
    }

    @Test
    @DisplayName("Audit entries are workspace-isolated")
    void verifyIntegrity_workspaceIsolation() {
        String ws1 = UUID.randomUUID().toString();
        String ws2 = UUID.randomUUID().toString();

        User user1 = createUser("iso-user1@test.demo", Role.CUSTODIAN, ws1);
        Asset asset1 = createAsset(user1.getId(), ws1);

        User user2 = createUser("iso-user2@test.demo", Role.CUSTODIAN, ws2);
        Asset asset2 = createAsset(user2.getId(), ws2);

        auditService.createEntry(asset1.getId(), user1.getId(), AuditAction.CREATED, "ws1-entry", ws1);
        auditService.createEntry(asset2.getId(), user2.getId(), AuditAction.CREATED, "ws2-entry", ws2);

        var report1 = auditService.verifyChainIntegrity(ws1);
        var report2 = auditService.verifyChainIntegrity(ws2);

        assertTrue(report1.valid());
        assertEquals(1, report1.totalEntries());
        assertTrue(report2.valid());
        assertEquals(1, report2.totalEntries());
    }
}
