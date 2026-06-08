package dev.vladyslavm.vault.dto.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditEntryResponse(
    UUID id,
    UUID assetId,
    String action,
    String details,
    UUID userId,
    String userName,
    String previousHash,
    String hash,
    boolean valid,
    String workspaceId,
    Instant createdAt
) {}
