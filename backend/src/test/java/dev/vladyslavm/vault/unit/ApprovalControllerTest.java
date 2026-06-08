package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.controller.ApprovalController;
import dev.vladyslavm.vault.dto.approval.ApprovalRequestDto;
import dev.vladyslavm.vault.dto.approval.ApprovalResponse;
import dev.vladyslavm.vault.dto.approval.IssueDisposalRequest;
import dev.vladyslavm.vault.dto.approval.IssueQueueItemResponse;
import dev.vladyslavm.vault.dto.approval.SelfAssessmentItemResponse;
import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.mapper.ApprovalMapper;
import dev.vladyslavm.vault.model.ApprovalRequest;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.ApprovalStatus;
import dev.vladyslavm.vault.model.enums.ApprovalType;
import dev.vladyslavm.vault.model.enums.AssetCategory;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.ApprovalService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApprovalControllerTest {

    @Mock ApprovalService approvalService;
    @Mock ApprovalMapper approvalMapper;
    @Mock UserRepository userRepository;
    @Mock AssetRepository assetRepository;

    @InjectMocks ApprovalController controller;

    @AfterEach
    void tearDown() {
        TestSecurityContext.clear();
    }

    @Test
    void create_returnsMappedApprovalResponse() {
        UUID actorId = UUID.randomUUID();
        ApprovalRequest approval = approval();
        ApprovalResponse response = approvalResponse(approval);
        TestSecurityContext.setUser(actorId, "ws-1", Role.VAULT_MANAGER);
        when(approvalService.createRequest(approval.getAssetId(), ApprovalType.DISPOSAL, "Dispose cracked seal", "idem-1", actorId, "ws-1"))
                .thenReturn(approval);
        when(assetRepository.findByIdAndWorkspaceId(approval.getAssetId(), "ws-1")).thenReturn(Optional.of(asset(approval.getAssetId())));
        when(userRepository.findByIdAndWorkspaceId(approval.getInitiatorId(), "ws-1")).thenReturn(Optional.of(user(approval.getInitiatorId(), "Vault Manager")));
        when(approvalMapper.toResponse(approval, "Gold Bar", "Vault Manager", null)).thenReturn(response);

        ResponseEntity<ApprovalResponse> result = controller.create(new ApprovalRequestDto(
                approval.getAssetId(), "disposal", "Dispose cracked seal", "idem-1"));

        assertEquals(HttpStatus.CREATED, result.getStatusCode());
        assertEquals(response, result.getBody());
        assertEquals("/approvals/" + approval.getId(), result.getHeaders().getLocation().toString());
    }

    @Test
    void listPendingAndGetById_mapResponses() {
        UUID actorId = UUID.randomUUID();
        ApprovalRequest approval = approval();
        ApprovalResponse response = approvalResponse(approval);
        TestSecurityContext.setUser(actorId, "ws-1", Role.AUDITOR);
        when(approvalService.getAllApprovals("ws-1")).thenReturn(List.of(approval));
        when(approvalService.getPendingApprovals("ws-1")).thenReturn(List.of(approval));
        when(approvalService.getById(approval.getId(), "ws-1")).thenReturn(approval);
        when(assetRepository.findByIdAndWorkspaceId(approval.getAssetId(), "ws-1")).thenReturn(Optional.of(asset(approval.getAssetId())));
        when(userRepository.findByIdAndWorkspaceId(approval.getInitiatorId(), "ws-1")).thenReturn(Optional.of(user(approval.getInitiatorId(), "Vault Manager")));
        when(approvalMapper.toResponse(approval, "Gold Bar", "Vault Manager", null)).thenReturn(response);

        assertEquals(List.of(response), controller.list().getBody());
        assertEquals(List.of(response), controller.pending().getBody());
        assertEquals(response, controller.getById(approval.getId()).getBody());
    }

    @Test
    void approveRejectAndIssues_delegateToService() {
        UUID actorId = UUID.randomUUID();
        UUID approvalId = UUID.randomUUID();
        TestSecurityContext.setUser(actorId, "ws-1", Role.AUDITOR, Role.VAULT_MANAGER);
        IssueQueueItemResponse issue = new IssueQueueItemResponse(
                UUID.randomUUID(), "Gold Bar", "Broken seal", UUID.randomUUID(), "ISSUE_REPORTED",
                UUID.randomUUID(), "Custodian", "ISSUE_REPORTED", Instant.now());
        when(approvalService.getIssues("ws-1")).thenReturn(List.of(issue));

        assertEquals(HttpStatus.NO_CONTENT, controller.approve(approvalId).getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, controller.reject(approvalId, Map.of("reason", "Need photos")).getStatusCode());
        assertEquals(List.of(issue), controller.issues().getBody());

        verify(approvalService).approve(approvalId, actorId, "ws-1");
        verify(approvalService).reject(approvalId, actorId, "ws-1", "Need photos");
    }

    @Test
    void selfAssessmentsAndPageEndpoints_delegate() {
        UUID actorId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        UUID approvalId = UUID.randomUUID();
        ApprovalRequest approval = approval();
        ApprovalResponse response = approvalResponse(approval);
        TestSecurityContext.setUser(actorId, "ws-1", Role.VAULT_MANAGER, Role.AUDITOR);
        SelfAssessmentItemResponse assessment = new SelfAssessmentItemResponse(assetId, "Gold Bar", "PENDING_DISPOSAL", Instant.now());
        when(approvalService.getSelfAssessments("ws-1"))
                .thenReturn(List.of(assessment));
        when(approvalService.findAuditorApprovalPagePosition(approvalId, "ws-1", "PENDING", 25))
                .thenReturn(new PagePositionResponse(2, 0, 40));
        when(approvalService.findVaultManagerAssetPagePosition(assetId, "ws-1", "issues", 25))
                .thenReturn(new PagePositionResponse(1, 0, 10));
        when(approvalService.requestDisposalForIssue(assetId, "Disposed after review", actorId, "ws-1"))
                .thenReturn(approval);
        when(assetRepository.findByIdAndWorkspaceId(approval.getAssetId(), "ws-1")).thenReturn(Optional.of(asset(approval.getAssetId())));
        when(userRepository.findByIdAndWorkspaceId(approval.getInitiatorId(), "ws-1")).thenReturn(Optional.of(user(approval.getInitiatorId(), "Vault Manager")));
        when(approvalMapper.toResponse(approval, "Gold Bar", "Vault Manager", null)).thenReturn(response);

        assertEquals(List.of(assessment), controller.selfAssessments().getBody());
        assertEquals(2, controller.approvalPagePosition(approvalId, "PENDING", 25).getBody().page());
        assertEquals(1, controller.vmAssetPagePosition(assetId, "issues", 25).getBody().page());
        assertEquals(HttpStatus.CREATED, controller.requestDisposalFromIssue(assetId, new IssueDisposalRequest("Disposed after review")).getStatusCode());
    }

    @Test
    void create_invalidType_throwsDomainException() {
        TestSecurityContext.setUser(UUID.randomUUID(), "ws-1", Role.VAULT_MANAGER);

        DomainException ex = assertThrows(DomainException.class, () -> controller.create(new ApprovalRequestDto(
                UUID.randomUUID(), "ghost", "Bad", "idem-1")));

        assertEquals("Invalid approval type: ghost. Valid types: DISPOSAL, STATUS_CHANGE, BULK_TRANSFER", ex.getMessage());
    }

    private ApprovalRequest approval() {
        return ApprovalRequest.builder()
                .id(UUID.randomUUID())
                .assetId(UUID.randomUUID())
                .initiatorId(UUID.randomUUID())
                .type(ApprovalType.DISPOSAL)
                .status(ApprovalStatus.PENDING)
                .details("Dispose cracked seal")
                .idempotencyKey("idem-1")
                .workspaceId("ws-1")
                .createdAt(Instant.now())
                .build();
    }

    private ApprovalResponse approvalResponse(ApprovalRequest approval) {
        return new ApprovalResponse(
                approval.getId(),
                approval.getAssetId(),
                "Gold Bar",
                approval.getType().name(),
                approval.getDetails(),
                approval.getStatus().name(),
                approval.getInitiatorId(),
                "Vault Manager",
                null,
                null,
                null,
                approval.getIdempotencyKey(),
                approval.getWorkspaceId(),
                approval.getCreatedAt(),
                approval.getResolvedAt()
        );
    }

    private Asset asset(UUID id) {
        return Asset.builder()
                .id(id)
                .name("Gold Bar")
                .category(AssetCategory.FINANCIAL)
                .referenceId("AST-1234ABCD")
                .estimatedValue(java.math.BigDecimal.valueOf(10_000))
                .status(AssetStatus.ACTIVE)
                .custodianId(UUID.randomUUID())
                .homeLocation("Finance Unit")
                .workspaceId("ws-1")
                .build();
    }

    private User user(UUID id, String displayName) {
        return User.builder()
                .id(id)
                .email(displayName.toLowerCase().replace(' ', '.') + "@demo.local")
                .passwordHash("hash")
                .displayName(displayName)
                .role(Role.VAULT_MANAGER)
                .workspaceId("ws-1")
                .isDemo(false)
                .active(true)
                .systemLocked(false)
                .build();
    }
}
