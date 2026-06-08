package dev.vladyslavm.vault.dto.custody;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record TransferRequest(
    @NotNull UUID assetId,
    @NotNull UUID toCustodianId,
    @Size(max = 200, message = "Notes must not exceed 200 characters") String notes
) {}
