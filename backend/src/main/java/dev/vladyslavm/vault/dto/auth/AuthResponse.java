package dev.vladyslavm.vault.dto.auth;

import java.time.Instant;
import java.util.UUID;

public record AuthResponse(
    UUID id,
    String email,
    String displayName,
    String role,
    String workspaceId,
    Instant workspaceExpiresAt
) {}
