package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.controller.NotificationController;
import dev.vladyslavm.vault.dto.notification.NotificationResolveResponse;
import dev.vladyslavm.vault.dto.notification.NotificationResponse;
import dev.vladyslavm.vault.mapper.NotificationMapper;
import dev.vladyslavm.vault.model.Notification;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.service.NotificationResolverService;
import dev.vladyslavm.vault.service.NotificationService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationControllerTest {

    @Mock NotificationService notificationService;
    @Mock NotificationResolverService notificationResolverService;
    @Mock NotificationMapper notificationMapper;

    @InjectMocks NotificationController controller;

    @AfterEach
    void tearDown() {
        TestSecurityContext.clear();
    }

    @Test
    void listAndUnreadCount_hydrateAndMapNotifications() {
        UUID userId = UUID.randomUUID();
        Notification notification = notification(userId);
        NotificationResponse response = new NotificationResponse(
                notification.getId(), notification.getUserId(), notification.getTitle(), notification.getBody(),
                notification.getType().name(), notification.isRead(), notification.getReferenceId(),
                notification.getWorkspaceId(), notification.getCreatedAt(), true, "DIRECT", "QUEUE_ROW");
        TestSecurityContext.setUser(userId, "ws-1", Role.ADMIN);
        when(notificationService.getForUser(userId, "ws-1")).thenReturn(List.of(notification));
        when(notificationResolverService.hydrate(notification, Role.ADMIN, userId, "ws-1"))
                .thenReturn(new NotificationResolverService.Hydration(true, "DIRECT", "QUEUE_ROW"));
        when(notificationMapper.toResponse(notification, true, "DIRECT", "QUEUE_ROW")).thenReturn(response);
        when(notificationService.getUnreadCount(userId, "ws-1")).thenReturn(3L);

        assertEquals(List.of(response), controller.list().getBody());
        assertEquals(Map.of("count", 3L), controller.unreadCount().getBody());
    }

    @Test
    void markReadMarkAllReadAndDeleteAll_delegate() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        TestSecurityContext.setUser(userId, "ws-1", Role.ADMIN);

        controller.markRead(notificationId);
        controller.markAllRead();
        controller.deleteAll();

        verify(notificationService).markRead(notificationId, userId, "ws-1");
        verify(notificationService).markAllRead(userId, "ws-1");
        verify(notificationService).deleteAll(userId, "ws-1");
    }

    @Test
    void resolve_returnsResolverPayload() {
        UUID userId = UUID.randomUUID();
        Notification notification = notification(userId);
        NotificationResolveResponse response = new NotificationResolveResponse(
                "ROUTE", "QUEUE_ROW", "/dashboard/audit", Map.of("focusEntry", notification.getReferenceId().toString()),
                null, true);
        TestSecurityContext.setUser(userId, "ws-1", Role.AUDITOR);
        when(notificationService.findOwned(notification.getId(), userId, "ws-1")).thenReturn(Optional.of(notification));
        when(notificationResolverService.resolve(notification, Role.AUDITOR, userId, "ws-1")).thenReturn(response);

        assertEquals(response, controller.resolve(notification.getId()).getBody());
    }

    @Test
    void resolve_missingNotification_throwsEntityNotFoundException() {
        UUID userId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        TestSecurityContext.setUser(userId, "ws-1", Role.ADMIN);
        when(notificationService.findOwned(notificationId, userId, "ws-1")).thenReturn(Optional.empty());

        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class, () -> controller.resolve(notificationId));

        assertEquals("Notification not found", ex.getMessage());
    }

    @Test
    void list_withoutRoleAuthority_throwsAccessDeniedException() {
        var auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                UUID.randomUUID().toString(),
                null,
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("SCOPE_demo"))
        );
        auth.setDetails("ws-1");
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        AccessDeniedException ex = assertThrows(AccessDeniedException.class, controller::list);

        assertEquals("Missing role authority.", ex.getMessage());
    }

    private Notification notification(UUID userId) {
        return Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .type(NotificationType.INTEGRITY_ALERT)
                .title("Integrity alert")
                .body("Broken chain")
                .referenceId(UUID.randomUUID())
                .workspaceId("ws-1")
                .createdAt(Instant.now())
                .build();
    }
}
