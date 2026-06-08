package dev.vladyslavm.vault.dto.asset;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AssetResponse(
    UUID id,
    String name,
    String category,
    String referenceId,
    BigDecimal estimatedValue,
    String homeLocation,
    String displayLocation,
    String status,
    UUID custodianId,
    Boolean custodianActive,
    String workspaceId,
    Instant createdAt,
    Instant updatedAt
) {}
