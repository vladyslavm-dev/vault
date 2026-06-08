package dev.vladyslavm.vault.integration;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.ApprovalRequest;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.*;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.ApprovalService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ApprovalIntegrationTest extends IntegrationTestBase {

    @Autowired ApprovalService approvalService;
    @Autowired AssetRepository assetRepository;
    @Autowired UserRepository userRepository;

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

    private Asset createAsset(UUID custodianId, String workspaceId, BigDecimal value) {
        return assetRepository.save(Asset.builder()
                .name("Bond File")
                .description("Integration test asset")
                .category(AssetCategory.FINANCIAL)
                .referenceId("AST-%08X".formatted(UUID.randomUUID().hashCode()))
                .estimatedValue(value)
                .status(AssetStatus.ISSUE_REPORTED)
                .custodianId(custodianId)
                .homeLocation("Finance Unit")
                .workspaceId(workspaceId)
                .build());
    }

    @Test
    @DisplayName("Full four-eyes flow: create disposal request -> approve with different user")
    void fullApprovalFlow() {
        String ws = UUID.randomUUID().toString();

        User manager = createUser("manager@test.demo", Role.VAULT_MANAGER, ws);
        User auditor = createUser("auditor@test.demo", Role.AUDITOR, ws);
        Asset asset = createAsset(manager.getId(), ws, BigDecimal.valueOf(50000));

        ApprovalRequest request = approvalService.createRequest(
                asset.getId(), ApprovalType.DISPOSAL,
                "End-of-life disposal", UUID.randomUUID().toString(),
                manager.getId(), ws);

        assertEquals(ApprovalStatus.PENDING, request.getStatus());
        assertNotNull(request.getId());

        ApprovalRequest approved = approvalService.approve(request.getId(), auditor.getId(), ws);

        assertEquals(ApprovalStatus.APPROVED, approved.getStatus());
        assertEquals(auditor.getId(), approved.getApproverId());
        assertNotNull(approved.getResolvedAt());
    }

    @Test
    @DisplayName("Four-eyes violation: same user cannot approve their own request (real DB)")
    void fourEyesViolation_realDb() {
        String ws = UUID.randomUUID().toString();

        User manager = createUser("manager2@test.demo", Role.VAULT_MANAGER, ws);
        User auditor = createUser("auditor2@test.demo", Role.AUDITOR, ws);
        Asset asset = createAsset(manager.getId(), ws, BigDecimal.valueOf(25000));

        ApprovalRequest request = approvalService.createRequest(
                asset.getId(), ApprovalType.DISPOSAL,
                "Disposal request", UUID.randomUUID().toString(),
                manager.getId(), ws);

        assertThrows(DomainException.class,
                () -> approvalService.approve(request.getId(), manager.getId(), ws));
    }

    @Test
    @DisplayName("Rejection flow: create request -> reject with reason")
    void rejectionFlow() {
        String ws = UUID.randomUUID().toString();

        User manager = createUser("manager3@test.demo", Role.VAULT_MANAGER, ws);
        User auditor = createUser("auditor3@test.demo", Role.AUDITOR, ws);
        Asset asset = createAsset(manager.getId(), ws, BigDecimal.valueOf(15000));

        ApprovalRequest request = approvalService.createRequest(
                asset.getId(), ApprovalType.DISPOSAL,
                "Disposal request", UUID.randomUUID().toString(),
                manager.getId(), ws);

        ApprovalRequest rejected = approvalService.reject(
                request.getId(), auditor.getId(), ws, "Valuation needs update");

        assertEquals(ApprovalStatus.REJECTED, rejected.getStatus());
        assertEquals("Valuation needs update", rejected.getRejectionReason());
    }

    @Test
    @DisplayName("Idempotency key prevents duplicate submissions")
    void idempotencyKey_preventsDuplicate() {
        String ws = UUID.randomUUID().toString();

        User manager = createUser("manager4@test.demo", Role.VAULT_MANAGER, ws);
        createUser("auditor4@test.demo", Role.AUDITOR, ws);
        Asset asset = createAsset(manager.getId(), ws, BigDecimal.valueOf(20000));

        String idempotencyKey = UUID.randomUUID().toString();

        approvalService.createRequest(
                asset.getId(), ApprovalType.DISPOSAL,
                "First attempt", idempotencyKey,
                manager.getId(), ws);

        assertThrows(DomainException.class,
                () -> approvalService.createRequest(
                        asset.getId(), ApprovalType.DISPOSAL,
                        "Duplicate attempt", idempotencyKey,
                        manager.getId(), ws));
    }
}
