package dev.vladyslavm.vault.controller;

import dev.vladyslavm.vault.dto.asset.AssetDetailResponse;
import dev.vladyslavm.vault.dto.asset.AssetAssignmentRequest;
import dev.vladyslavm.vault.dto.asset.AssetResponse;
import dev.vladyslavm.vault.dto.asset.CreateAssetRequest;
import dev.vladyslavm.vault.dto.asset.ReportIssueRequest;
import dev.vladyslavm.vault.dto.asset.UpdateAssetRequest;
import dev.vladyslavm.vault.dto.audit.AuditEntryResponse;
import dev.vladyslavm.vault.dto.common.PageResponse;
import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.mapper.AssetMapper;
import dev.vladyslavm.vault.mapper.AuditMapper;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AssetService;
import dev.vladyslavm.vault.service.AuditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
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
import java.util.UUID;

@RestController
@RequestMapping("/assets")
@RequiredArgsConstructor
public class AssetController {

    private final AssetService assetService;
    private final AuditService auditService;
    private final UserRepository userRepository;
    private final AssetMapper assetMapper;
    private final AuditMapper auditMapper;

    @GetMapping
    public ResponseEntity<PageResponse<AssetResponse>> list(
            Pageable pageable,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category) {
        // Custodians only see their own assets; other roles see all
        UUID custodianFilter = hasRole("ROLE_CUSTODIAN") ? userId() : null;
        String ws = workspaceId();
        var page = assetService.getAll(ws, status, category, custodianFilter, pageable)
                .map(asset -> assetMapper.toResponse(asset, resolveCustodianActive(asset, ws)));
        return ResponseEntity.ok(PageResponse.from(page));
    }

    @GetMapping("/{id}/page-position")
    public ResponseEntity<PagePositionResponse> pagePosition(
            @PathVariable UUID id,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "updatedAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            @RequestParam(defaultValue = "25") int size) {
        UUID custodianFilter = hasRole("ROLE_CUSTODIAN") ? userId() : null;
        return ResponseEntity.ok(assetService.findPagePosition(
                id,
                workspaceId(),
                status,
                category,
                custodianFilter,
                sortBy,
                sortDir,
                size
        ));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AssetDetailResponse> getById(@PathVariable UUID id) {
        String ws = workspaceId();
        Asset asset = assetService.getById(id, ws);
        UUID currentUserId = userId();

        if (hasRole("ROLE_CUSTODIAN") && !currentUserId.equals(asset.getCustodianId())) {
            throw new AccessDeniedException("Custodians can only access assets assigned to them.");
        }

        User custodian = resolveCustodian(asset.getCustodianId(), ws);
        String custodianName = custodian != null ? custodian.getDisplayName() : null;
        Boolean custodianActive = custodian != null ? custodian.isActive() : null;

        List<AuditEntryResponse> recentAudit = auditService.getAssetHistory(id, ws)
                .stream()
                .sorted((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt()))
                .limit(10)
                .map(e -> auditMapper.toResponse(e, resolveUserName(e.getUserId(), ws)))
                .toList();

        return ResponseEntity.ok(assetMapper.toDetailResponse(
                asset,
                asset.getCustodianId(),
                custodianName,
                custodianActive,
                recentAudit
        ));
    }

    @PostMapping
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<AssetResponse> create(@Valid @RequestBody CreateAssetRequest request) {
        String ws = workspaceId();
        Asset asset = assetService.create(request, userId(), ws);
        return ResponseEntity
                .created(URI.create("/assets/" + asset.getId()))
                .body(assetMapper.toResponse(asset, resolveCustodianActive(asset, ws)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<AssetResponse> update(@PathVariable UUID id,
                                                @Valid @RequestBody UpdateAssetRequest request) {
        String ws = workspaceId();
        Asset asset = assetService.update(id, request, userId(), ws);
        return ResponseEntity.ok(assetMapper.toResponse(asset, resolveCustodianActive(asset, ws)));
    }

    @PutMapping("/{id}/assignment")
    @PreAuthorize("hasRole('VAULT_MANAGER')")
    public ResponseEntity<AssetResponse> assign(@PathVariable UUID id,
                                                @RequestBody AssetAssignmentRequest request) {
        String ws = workspaceId();
        Asset asset = assetService.assign(id, request.custodianId(), userId(), ws);
        return ResponseEntity.ok(assetMapper.toResponse(asset, resolveCustodianActive(asset, ws)));
    }

    @PutMapping("/{id}/report")
    @PreAuthorize("hasRole('CUSTODIAN')")
    public ResponseEntity<Void> reportIssue(@PathVariable UUID id,
                                            @Valid @RequestBody ReportIssueRequest request) {
        assetService.reportIssue(id, request.reason(), userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    private String resolveUserName(UUID userId, String ws) {
        return userRepository.findByIdAndWorkspaceId(userId, ws).map(User::getDisplayName).orElse("Unknown");
    }

    private User resolveCustodian(UUID custodianId, String ws) {
        if (custodianId == null) {
            return null;
        }
        return userRepository.findByIdAndWorkspaceId(custodianId, ws).orElse(null);
    }

    private Boolean resolveCustodianActive(Asset asset, String ws) {
        if (asset.getCustodianId() == null) {
            return null;
        }
        return userRepository.findByIdAndWorkspaceId(asset.getCustodianId(), ws)
                .map(User::isActive)
                .orElse(null);
    }

    private UUID userId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }

    private String workspaceId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getDetails().toString();
    }

    private boolean hasRole(String role) {
        return SecurityContextHolder.getContext().getAuthentication()
                .getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(role));
    }
}
