package dev.vladyslavm.vault.dto.approval;

import java.time.Instant;
import java.util.UUID;

public record SelfAssessmentItemResponse(
        UUID assetId,
        String assetName,
        String status,
        Instant lastActionAt
) {}
