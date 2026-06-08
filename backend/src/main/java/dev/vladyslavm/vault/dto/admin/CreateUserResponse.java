package dev.vladyslavm.vault.dto.admin;

import java.util.UUID;

// One-time response that includes the auto-generated password for the admin to copy
public record CreateUserResponse(
    UUID id,
    String displayName,
    String role,
    String generatedPassword
) {}
