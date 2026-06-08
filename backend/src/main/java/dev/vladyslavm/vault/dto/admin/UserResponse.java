package dev.vladyslavm.vault.dto.admin;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(
    UUID id,
    String displayName,
    String role,
    boolean active,
    boolean adminLocked,
    Instant createdAt,
    Instant lastLoginAt
) {}
