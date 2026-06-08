package dev.vladyslavm.vault.dto.asset;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record UpdateAssetRequest(
    @NotBlank @Size(max = 20) String name,
    @Size(max = 200) String description,
    @NotBlank String category,
    BigDecimal estimatedValue,
    @NotBlank @Size(max = 100) String homeLocation
) {}
