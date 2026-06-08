package dev.vladyslavm.vault.controller;

import dev.vladyslavm.vault.dto.audit.AuditEntryResponse;
import dev.vladyslavm.vault.dto.audit.IntegrityCheckResponse;
import dev.vladyslavm.vault.dto.common.PageResponse;
import dev.vladyslavm.vault.mapper.AuditMapper;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.service.AuditService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;
    private final AuditMapper auditMapper;
    private final AuditEntryRepository auditEntryRepository;
    private final UserRepository userRepository;

    @GetMapping
    @PreAuthorize("hasAnyRole('AUDITOR','ADMIN')")
    public ResponseEntity<PageResponse<AuditEntryResponse>> list(
            Pageable pageable,
            @RequestParam(required = false) String search) {
        String ws = workspaceId();
        var page = auditService.getAuditTrail(ws, search, pageable)
                .map(e -> auditMapper.toResponse(e, resolveUserName(e.getUserId(), ws)));
        return ResponseEntity.ok(PageResponse.from(page));
    }

    @GetMapping("/verify")
    @PreAuthorize("hasAnyRole('AUDITOR','ADMIN')")
    public ResponseEntity<IntegrityCheckResponse> verify() {
        AuditService.IntegrityReport report = auditService.verifyChainIntegrity(workspaceId());
        List<UUID> brokenIds = report.errors().stream()
                .map(AuditService.IntegrityError::entryId)
                .toList();
        return ResponseEntity.ok(new IntegrityCheckResponse(
                report.valid(), report.totalEntries(), brokenIds.size(), brokenIds));
    }

    @GetMapping("/asset/{assetId}")
    public ResponseEntity<List<AuditEntryResponse>> byAsset(@PathVariable UUID assetId) {
        String ws = workspaceId();
        List<AuditEntryResponse> entries = auditService.getAssetHistory(assetId, ws)
                .stream()
                .map(e -> auditMapper.toResponse(e, resolveUserName(e.getUserId(), ws)))
                .toList();
        return ResponseEntity.ok(entries);
    }

    // Returns which page a specific entry falls on (default sort: createdAt DESC)
    @GetMapping("/{id}/page-position")
    @PreAuthorize("hasAnyRole('AUDITOR','ADMIN')")
    public ResponseEntity<Map<String, Integer>> pagePosition(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "25") int size) {
        String ws = workspaceId();
        AuditEntry entry = auditEntryRepository.findById(id)
                .filter(e -> e.getWorkspaceId().equals(ws))
                .orElseThrow(() -> new EntityNotFoundException("Audit entry not found"));
        long entriesBefore = auditEntryRepository.countByWorkspaceIdAndCreatedAtGreaterThan(ws, entry.getCreatedAt());
        int pageIndex = (int) (entriesBefore / size);
        return ResponseEntity.ok(Map.of("page", pageIndex));
    }

    private String resolveUserName(UUID userId, String ws) {
        return userRepository.findByIdAndWorkspaceId(userId, ws).map(User::getDisplayName).orElse("Unknown");
    }

    private String workspaceId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getDetails().toString();
    }
}
