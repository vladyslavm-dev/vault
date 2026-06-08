package dev.vladyslavm.vault.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
    @NotBlank @Size(max = 20) String displayName,
    @NotBlank @Size(max = 128) String password
) {}
