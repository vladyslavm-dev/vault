package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.controller.AssetController;
import dev.vladyslavm.vault.dto.asset.AssetDetailResponse;
import dev.vladyslavm.vault.dto.asset.AssetAssignmentRequest;
import dev.vladyslavm.vault.dto.asset.AssetResponse;
import dev.vladyslavm.vault.dto.asset.CreateAssetRequest;
import dev.vladyslavm.vault.dto.asset.ReportIssueRequest;
import dev.vladyslavm.vault.dto.asset.UpdateAssetRequest;
import dev.vladyslavm.vault.dto.audit.AuditEntryResponse;
import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.mapper.AssetMapper;
import dev.vladyslavm.vault.mapper.AuditMapper;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AssetCategory;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AssetLocationPolicy;
import dev.vladyslavm.vault.service.AssetService;
import dev.vladyslavm.vault.service.AuditService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssetControllerTest {

    @Mock AssetService assetService;
    @Mock AuditService auditService;
    @Mock UserRepository userRepository;
    @Mock AssetMapper assetMapper;
    @Mock AuditMapper auditMapper;

    @InjectMocks AssetController controller;

    @AfterEach
    void tearDown() {
        TestSecurityContext.clear();
    }

    @Test
    void list_custodianRole_usesCustodianFilter() {
        UUID userId = UUID.randomUUID();
        PageRequest pageable = PageRequest.of(0, 25);
        Asset asset = asset(userId);
        AssetResponse response = assetResponse(asset);
        TestSecurityContext.setUser(userId, "ws-1", Role.CUSTODIAN);
        when(assetService.getAll("ws-1", "ACTIVE", "FINANCIAL", userId, pageable))
                .thenReturn(new PageImpl<>(List.of(asset), pageable, 1));
        when(userRepository.findByIdAndWorkspaceId(asset.getCustodianId(), "ws-1"))
                .thenReturn(Optional.of(user(asset.getCustodianId(), "Custodian", Role.CUSTODIAN, true)));
        when(assetMapper.toResponse(asset, true)).thenReturn(response);

        var result = controller.list(pageable, "ACTIVE", "FINANCIAL");

        assertEquals(List.of(response), result.getBody().content());
    }

    @Test
    void getById_returnsDetailWithCustodianAndAuditHistory() {
        UUID currentUserId = UUID.randomUUID();
        Asset asset = asset(currentUserId);
        AuditEntry auditEntry = AuditEntry.builder()
                .id(UUID.randomUUID())
                .assetId(asset.getId())
                .userId(currentUserId)
                .action(AuditAction.CREATED)
                .description("Asset created")
                .hash("hash")
                .previousHash("GENESIS")
                .workspaceId("ws-1")
                .createdAt(Instant.now())
                .build();
        AuditEntryResponse auditResponse = new AuditEntryResponse(
                auditEntry.getId(), auditEntry.getAssetId(), auditEntry.getAction().name(),
                auditEntry.getDescription(), auditEntry.getUserId(), "Vault Manager",
                auditEntry.getPreviousHash(), auditEntry.getHash(), true, auditEntry.getWorkspaceId(), auditEntry.getCreatedAt());
        AssetDetailResponse detailResponse = new AssetDetailResponse(
                asset.getId(), asset.getName(), asset.getDescription(), asset.getCategory().name(),
                asset.getReferenceId(), asset.getEstimatedValue(), asset.getHomeLocation(),
                AssetLocationPolicy.displayLocationFor(asset.getStatus(), asset.getHomeLocation()),
                asset.getStatus().name(), asset.getCustodianId(), "Vault Manager", true, asset.getWorkspaceId(),
                asset.getCreatedAt(), asset.getUpdatedAt(), List.of(auditResponse));
        TestSecurityContext.setUser(currentUserId, "ws-1", Role.ADMIN);
        when(assetService.getById(asset.getId(), "ws-1")).thenReturn(asset);
        when(userRepository.findByIdAndWorkspaceId(asset.getCustodianId(), "ws-1"))
                .thenReturn(Optional.of(user(asset.getCustodianId(), "Vault Manager", Role.CUSTODIAN, true)));
        when(auditService.getAssetHistory(asset.getId(), "ws-1")).thenReturn(List.of(auditEntry));
        when(auditMapper.toResponse(auditEntry, "Vault Manager")).thenReturn(auditResponse);
        when(assetMapper.toDetailResponse(asset, asset.getCustodianId(), "Vault Manager", true, List.of(auditResponse)))
                .thenReturn(detailResponse);

        var result = controller.getById(asset.getId());

        assertEquals(detailResponse, result.getBody());
    }

    @Test
    void getById_foreignCustodian_throwsAccessDenied() {
        UUID currentUserId = UUID.randomUUID();
        UUID assignedCustodian = UUID.randomUUID();
        Asset asset = asset(assignedCustodian);
        TestSecurityContext.setUser(currentUserId, "ws-1", Role.CUSTODIAN);
        when(assetService.getById(asset.getId(), "ws-1")).thenReturn(asset);

        AccessDeniedException ex = assertThrows(AccessDeniedException.class, () -> controller.getById(asset.getId()));

        assertEquals("Custodians can only access assets assigned to them.", ex.getMessage());
    }

    @Test
    void createUpdateAndReportIssue_delegateToService() {
        UUID vaultManagerId = UUID.randomUUID();
        UUID custodianId = UUID.randomUUID();
        Asset asset = asset(custodianId);
        AssetResponse response = assetResponse(asset);
        CreateAssetRequest createRequest = new CreateAssetRequest(
                "Gold Bar", "Reserve asset", "FINANCIAL", BigDecimal.valueOf(10_000), "Finance Unit", custodianId);
        UpdateAssetRequest updateRequest = new UpdateAssetRequest(
                "Gold Bar", "Updated", "FINANCIAL", BigDecimal.valueOf(11_000), "Finance Unit");

        TestSecurityContext.setUser(vaultManagerId, "ws-1", Role.VAULT_MANAGER);
        when(userRepository.findByIdAndWorkspaceId(custodianId, "ws-1"))
                .thenReturn(Optional.of(user(custodianId, "Assigned Custodian", Role.CUSTODIAN, true)));
        when(assetService.create(createRequest, vaultManagerId, "ws-1")).thenReturn(asset);
        when(assetService.update(asset.getId(), updateRequest, vaultManagerId, "ws-1")).thenReturn(asset);
        when(assetMapper.toResponse(asset, true)).thenReturn(response);

        assertEquals(HttpStatus.CREATED, controller.create(createRequest).getStatusCode());
        assertEquals(response, controller.update(asset.getId(), updateRequest).getBody());

        TestSecurityContext.setUser(custodianId, "ws-1", Role.CUSTODIAN);
        assertEquals(HttpStatus.NO_CONTENT, controller.reportIssue(asset.getId(), new ReportIssueRequest("Broken seal")).getStatusCode());
        verify(assetService).reportIssue(asset.getId(), "Broken seal", custodianId, "ws-1");
    }

    @Test
    void assign_delegatesAndMapsNullableCustodianState() {
        UUID vaultManagerId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID inactiveCustodianId = UUID.randomUUID();
        Asset asset = asset(null);
        asset.setId(assetId);
        AssetResponse response = assetResponse(asset);

        TestSecurityContext.setUser(vaultManagerId, "ws-1", Role.VAULT_MANAGER);
        when(assetService.assign(assetId, null, vaultManagerId, "ws-1")).thenReturn(asset);
        when(assetMapper.toResponse(asset, null)).thenReturn(response);

        var result = controller.assign(assetId, new AssetAssignmentRequest(null));

        assertEquals(response, result.getBody());
    }

    @Test
    void pagePosition_passesFiltersToService() {
        UUID userId = UUID.randomUUID();
        TestSecurityContext.setUser(userId, "ws-1", Role.CUSTODIAN);
        when(assetService.findPagePosition(UUID.fromString("00000000-0000-0000-0000-000000000001"), "ws-1",
                "ACTIVE", "FINANCIAL", userId, "updatedAt", "desc", 25))
                .thenReturn(new PagePositionResponse(3, 0, 77));

        var result = controller.pagePosition(UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "ACTIVE", "FINANCIAL", "updatedAt", "desc", 25);

        assertEquals(3, result.getBody().page());
    }

    private Asset asset(UUID custodianId) {
        return Asset.builder()
                .id(UUID.randomUUID())
                .name("Gold Bar")
                .description("Reserve asset")
                .category(AssetCategory.FINANCIAL)
                .referenceId("AST-1234ABCD")
                .estimatedValue(BigDecimal.valueOf(10_000))
                .status(AssetStatus.ACTIVE)
                .custodianId(custodianId)
                .homeLocation("Finance Unit")
                .workspaceId("ws-1")
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
    }

    private AssetResponse assetResponse(Asset asset) {
        return new AssetResponse(
                asset.getId(),
                asset.getName(),
                asset.getCategory().name(),
                asset.getReferenceId(),
                asset.getEstimatedValue(),
                asset.getHomeLocation(),
                AssetLocationPolicy.displayLocationFor(asset.getStatus(), asset.getHomeLocation()),
                asset.getStatus().name(),
                asset.getCustodianId(),
                asset.getCustodianId() == null ? null : Boolean.TRUE,
                asset.getWorkspaceId(),
                asset.getCreatedAt(),
                asset.getUpdatedAt()
        );
    }

    private User user(UUID id, String displayName, Role role, boolean active) {
        return User.builder()
                .id(id)
                .email(displayName.toLowerCase().replace(' ', '.') + "@demo.local")
                .passwordHash("hash")
                .displayName(displayName)
                .role(role)
                .workspaceId("ws-1")
                .isDemo(false)
                .active(active)
                .systemLocked(false)
                .build();
    }
}
