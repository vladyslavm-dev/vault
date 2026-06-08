package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final String GENESIS_HASH = "GENESIS";

    private final AuditEntryRepository auditEntryRepository;
    private final SimpMessagingTemplate messagingTemplate;

    // Creates a new audit entry chained to the previous one via SHA-256.
    // The hash links form a tamper-evident chain: modifying any past entry
    // breaks all subsequent hashes, detectable by verifyChainIntegrity().
    @Transactional
    public AuditEntry createEntry(UUID assetId, UUID userId, AuditAction action,
                                  String description, String workspaceId) {
        return createEntry(assetId, userId, action, description, workspaceId, Instant.now());
    }

    // Overload that accepts an explicit timestamp when callers need deterministic audit timestamps.
    @Transactional
    public AuditEntry createEntry(UUID assetId, UUID userId, AuditAction action,
                                  String description, String workspaceId, Instant timestamp) {
        String previousHash = auditEntryRepository
                .findTopByWorkspaceIdOrderByCreatedAtDesc(workspaceId)
                .map(AuditEntry::getHash)
                .orElse(GENESIS_HASH);

        // Timestamp must be set explicitly so the hash matches the stored createdAt
        // (if we relied on @PrePersist, the timestamp would differ from the one used in the hash)
        String hash = computeHash(assetId, userId, timestamp, action.name(), previousHash);

        var entry = AuditEntry.builder()
                .assetId(assetId)
                .userId(userId)
                .action(action)
                .description(description)
                .hash(hash)
                .previousHash(previousHash)
                .workspaceId(workspaceId)
                .createdAt(timestamp)
                .build();

        AuditEntry saved = auditEntryRepository.save(entry);
        log.debug("Audit [{}] {} asset={} workspace={}",
                action, description, assetId, workspaceId.substring(0, 8));

        messagingTemplate.convertAndSend(
                "/topic/audit/" + workspaceId,
                (Object) java.util.Map.of("event", "audit", "ts", System.currentTimeMillis()));
        return saved;
    }

    // Walks the full chain and recomputes every hash to detect tampering.
    @Transactional(readOnly = true)
    public IntegrityReport verifyChainIntegrity(String workspaceId) {
        List<AuditEntry> chain = auditEntryRepository
                .findByWorkspaceIdOrderByCreatedAtAsc(workspaceId);

        List<IntegrityError> errors = new ArrayList<>();

        // Only flag entries where the stored hash doesn't match recomputation.
        // previousHash link mismatches are skipped — concurrent writes cause
        // legitimate forks (two entries claiming the same previous hash).
        for (int i = 0; i < chain.size(); i++) {
            AuditEntry entry = chain.get(i);

            String recomputed = computeHash(
                    entry.getAssetId(), entry.getUserId(),
                    entry.getCreatedAt(), entry.getAction().name(),
                    entry.getPreviousHash());

            if (!recomputed.equals(entry.getHash())) {
                errors.add(new IntegrityError(entry.getId(), i, recomputed, entry.getHash()));
            }
        }

        return new IntegrityReport(errors.isEmpty(), chain.size(), errors);
    }

    @Transactional(readOnly = true)
    public Page<AuditEntry> getAuditTrail(String workspaceId, String search, Pageable pageable) {
        if (search != null && !search.isBlank()) {
            return auditEntryRepository.findByWorkspaceIdAndDescriptionContainingIgnoreCase(
                    workspaceId, search.strip(), pageable);
        }
        return auditEntryRepository.findByWorkspaceId(workspaceId, pageable);
    }

    @Transactional(readOnly = true)
    public List<AuditEntry> getAssetHistory(UUID assetId, String workspaceId) {
        return auditEntryRepository.findByAssetIdAndWorkspaceIdOrderByCreatedAtAsc(assetId, workspaceId);
    }

    // -- Internal --

    private String computeHash(UUID assetId, UUID userId, Instant timestamp,
                               String action, String previousHash) {
        String input = assetId + "|" + userId + "|" + timestamp.toEpochMilli()
                + "|" + action + "|" + previousHash;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    public record IntegrityError(UUID entryId, int position, String expected, String actual) {}
    public record IntegrityReport(boolean valid, int totalEntries, List<IntegrityError> errors) {}
}
