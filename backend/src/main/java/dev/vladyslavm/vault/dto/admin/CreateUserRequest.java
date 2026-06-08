package dev.vladyslavm.vault.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
    @NotBlank @Size(min = 3, max = 20) String displayName,
    @NotBlank String role
) {}
