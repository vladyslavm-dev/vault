package dev.vladyslavm.vault.dto.admin;

import java.util.UUID;

public record ResetPasswordResponse(
    UUID userId,
    String generatedPassword
) {}
