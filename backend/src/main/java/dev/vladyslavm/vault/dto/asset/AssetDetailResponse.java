package dev.vladyslavm.vault.dto.asset;

import dev.vladyslavm.vault.dto.audit.AuditEntryResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AssetDetailResponse(
    UUID id,
    String name,
    String description,
    String category,
    String referenceId,
    BigDecimal estimatedValue,
    String homeLocation,
    String displayLocation,
    String status,
    UUID custodianId,
    String custodianName,
    Boolean custodianActive,
    String workspaceId,
    Instant createdAt,
    Instant updatedAt,
    List<AuditEntryResponse> recentAuditEntries
) {}
