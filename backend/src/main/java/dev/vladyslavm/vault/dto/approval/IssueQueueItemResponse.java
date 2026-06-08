package dev.vladyslavm.vault.dto.approval;

import java.time.Instant;
import java.util.UUID;

public record IssueQueueItemResponse(
        UUID assetId,
        String assetName,
        String reason,
        UUID reportedEntryId,
        String reportedAction,
        UUID reportedById,
        String reportedByName,
        String assetStatus,
        Instant reportedAt
) {}
