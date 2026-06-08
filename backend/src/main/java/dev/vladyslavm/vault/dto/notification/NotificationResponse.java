package dev.vladyslavm.vault.dto.notification;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        UUID userId,
        String title,
        String message,
        String type,
        boolean read,
        UUID referenceId,
        String workspaceId,
        Instant createdAt,
        boolean openable,
        String resolutionState,
        String targetType
) {}
