package dev.vladyslavm.vault.dto.custody;

import java.time.Instant;
import java.util.UUID;

public record TransferResponse(
    UUID id,
    UUID assetId,
    String assetName,
    UUID fromCustodianId,
    String fromCustodianName,
    UUID toCustodianId,
    String toCustodianName,
    String status,
    String notes,
    String workspaceId,
    Instant createdAt,
    Instant resolvedAt
) {}
