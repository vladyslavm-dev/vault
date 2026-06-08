package dev.vladyslavm.vault.dto.approval;

import java.time.Instant;
import java.util.UUID;

public record ApprovalResponse(
    UUID id,
    UUID assetId,
    String assetName,
    String type,
    String details,
    String status,
    UUID initiatorId,
    String initiatorName,
    UUID approverId,
    String approverName,
    String rejectionReason,
    String idempotencyKey,
    String workspaceId,
    Instant createdAt,
    Instant resolvedAt
) {}
