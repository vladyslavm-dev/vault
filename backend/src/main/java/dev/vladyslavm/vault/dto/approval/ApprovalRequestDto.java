package dev.vladyslavm.vault.dto.approval;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record ApprovalRequestDto(
    @NotNull UUID assetId,
    @NotBlank String type,
    @Size(max = 200, message = "Details must not exceed 200 characters") String details,
    @NotBlank String idempotencyKey
) {}
