package dev.vladyslavm.vault.controller;

import dev.vladyslavm.vault.dto.approval.ApprovalRequestDto;
import dev.vladyslavm.vault.dto.approval.ApprovalResponse;
import dev.vladyslavm.vault.dto.approval.IssueDisposalRequest;
import dev.vladyslavm.vault.dto.approval.IssueQueueItemResponse;
import dev.vladyslavm.vault.dto.approval.SelfAssessmentItemResponse;
import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.mapper.ApprovalMapper;
import dev.vladyslavm.vault.model.ApprovalRequest;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.ApprovalType;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.ApprovalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/approvals")
@RequiredArgsConstructor
public class ApprovalController {

    private final ApprovalService approvalService;
    private final ApprovalMapper approvalMapper;
    private final UserRepository userRepository;
    private final AssetRepository assetRepository;

    @PostMapping
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<ApprovalResponse> create(@Valid @RequestBody ApprovalRequestDto request) {
        ApprovalType type = parseType(request.type());
        ApprovalRequest approval = approvalService.createRequest(
                request.assetId(), type, request.details(),
                request.idempotencyKey(), userId(), workspaceId());
        return ResponseEntity
                .created(URI.create("/approvals/" + approval.getId()))
                .body(mapApproval(approval));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('VAULT_MANAGER','AUDITOR','ADMIN')")
    public ResponseEntity<List<ApprovalResponse>> list() {
        List<ApprovalResponse> approvals = approvalService.getAllApprovals(workspaceId())
                .stream().map(this::mapApproval).toList();
        return ResponseEntity.ok(approvals);
    }

    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('VAULT_MANAGER','AUDITOR','ADMIN')")
    public ResponseEntity<List<ApprovalResponse>> pending() {
        List<ApprovalResponse> approvals = approvalService.getPendingApprovals(workspaceId())
                .stream().map(this::mapApproval).toList();
        return ResponseEntity.ok(approvals);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('VAULT_MANAGER','AUDITOR','ADMIN')")
    public ResponseEntity<ApprovalResponse> getById(@PathVariable UUID id) {
        ApprovalRequest approval = approvalService.getById(id, workspaceId());
        return ResponseEntity.ok(mapApproval(approval));
    }

    @PutMapping("/{id}/approve")
    @PreAuthorize("hasRole('AUDITOR')")
    public ResponseEntity<Void> approve(@PathVariable UUID id) {
        approvalService.approve(id, userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/reject")
    @PreAuthorize("hasRole('AUDITOR')")
    public ResponseEntity<Void> reject(@PathVariable UUID id,
                                       @RequestBody Map<String, String> body) {
        String reason = body.getOrDefault("reason", "No reason provided.");
        approvalService.reject(id, userId(), workspaceId(), reason);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/issues")
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<List<IssueQueueItemResponse>> issues() {
        return ResponseEntity.ok(approvalService.getIssues(workspaceId()));
    }

    @GetMapping("/self-assessments")
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<List<SelfAssessmentItemResponse>> selfAssessments() {
        return ResponseEntity.ok(approvalService.getSelfAssessments(workspaceId()));
    }

    @GetMapping("/{id}/page-position")
    @PreAuthorize("hasAnyRole('AUDITOR','ADMIN')")
    public ResponseEntity<PagePositionResponse> approvalPagePosition(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(approvalService.findAuditorApprovalPagePosition(id, workspaceId(), status, size));
    }

    @GetMapping("/assets/{assetId}/page-position")
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<PagePositionResponse> vmAssetPagePosition(
            @PathVariable UUID assetId,
            @RequestParam(defaultValue = "issues") String view,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(approvalService.findVaultManagerAssetPagePosition(assetId, workspaceId(), view, size));
    }

    @PostMapping("/issues/{assetId}/request-disposal")
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<ApprovalResponse> requestDisposalFromIssue(
            @PathVariable UUID assetId,
            @Valid @RequestBody IssueDisposalRequest request) {
        ApprovalRequest approval = approvalService.requestDisposalForIssue(
                assetId, request.reason(), userId(), workspaceId());
        return ResponseEntity
                .created(URI.create("/approvals/" + approval.getId()))
                .body(mapApproval(approval));
    }

    @PutMapping("/issues/{assetId}/reject")
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<Void> rejectIssue(@PathVariable UUID assetId) {
        approvalService.rejectIssue(assetId, userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/assets/{assetId}/request-disposal")
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<ApprovalResponse> requestDisposalFromUnassignedAsset(
            @PathVariable UUID assetId,
            @Valid @RequestBody IssueDisposalRequest request) {
        ApprovalRequest approval = approvalService.requestDisposalForActiveUnassigned(
                assetId, request.reason(), userId(), workspaceId());
        return ResponseEntity
                .created(URI.create("/approvals/" + approval.getId()))
                .body(mapApproval(approval));
    }

    private ApprovalResponse mapApproval(ApprovalRequest a) {
        String ws = workspaceId();
        String assetName = assetRepository.findByIdAndWorkspaceId(a.getAssetId(), ws)
                .map(asset -> asset.getName()).orElse("Unknown");
        String initiatorName = resolveUserName(a.getInitiatorId(), ws);
        String approverName = a.getApproverId() != null ? resolveUserName(a.getApproverId(), ws) : null;
        return approvalMapper.toResponse(a, assetName, initiatorName, approverName);
    }

    private ApprovalType parseType(String type) {
        try {
            return ApprovalType.valueOf(type.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new DomainException("Invalid approval type: " + type
                    + ". Valid types: DISPOSAL, STATUS_CHANGE, BULK_TRANSFER");
        }
    }

    private String resolveUserName(UUID id, String ws) {
        return userRepository.findByIdAndWorkspaceId(id, ws).map(User::getDisplayName).orElse("Unknown");
    }

    private UUID userId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }

    private String workspaceId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getDetails().toString();
    }
}
