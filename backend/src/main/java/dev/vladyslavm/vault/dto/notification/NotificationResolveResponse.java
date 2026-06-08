package dev.vladyslavm.vault.dto.notification;

import java.util.Map;

public record NotificationResolveResponse(
        String action,
        String targetType,
        String route,
        Map<String, String> query,
        String message,
        boolean markRead
) {}
