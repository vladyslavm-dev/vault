package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.Notification;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.repository.NotificationRepository;
import dev.vladyslavm.vault.service.NotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    NotificationRepository notificationRepository;

    @Mock
    SimpMessagingTemplate messagingTemplate;

    @InjectMocks
    NotificationService notificationService;

    private static final String WS = "test-workspace";
    private static final UUID USER_ID = UUID.randomUUID();

    @Test
    @DisplayName("Unread count returns repository value")
    void getUnreadCount_returnsRepositoryValue() {
        when(notificationRepository.countUnreadByUserIdAndWorkspaceId(USER_ID, WS)).thenReturn(3L);

        long count = notificationService.getUnreadCount(USER_ID, WS);

        assertEquals(3L, count);
        verify(notificationRepository).countUnreadByUserIdAndWorkspaceId(USER_ID, WS);
    }

    @Test
    @DisplayName("List query loads notifications ordered by created timestamp")
    void getForUser_usesOrderedQuery() {
        notificationService.getForUser(USER_ID, WS);
        verify(notificationRepository).findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(USER_ID, WS);
    }

    @Test
    @DisplayName("Actionable notifications require referenceId")
    void create_actionableWithoutReference_throws() {
        assertThrows(IllegalArgumentException.class, () -> notificationService.create(
                USER_ID, NotificationType.APPROVAL_REQUESTED, "Approval", "Needs review", null, WS));

        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    @DisplayName("Actionable notifications with referenceId are created and broadcast")
    void create_actionableWithReference_succeeds() {
        UUID referenceId = UUID.randomUUID();
        var saved = Notification.builder()
                .id(UUID.randomUUID())
                .userId(USER_ID)
                .workspaceId(WS)
                .type(NotificationType.ASSET_PENDING_DISPOSAL)
                .title("Pending Disposal")
                .body("Asset pending disposal")
                .referenceId(referenceId)
                .createdAt(Instant.now())
                .build();

        when(notificationRepository.save(any(Notification.class))).thenReturn(saved);

        Notification result = notificationService.create(
                USER_ID, NotificationType.ASSET_PENDING_DISPOSAL, "Pending Disposal", "Asset pending disposal", referenceId, WS);

        assertEquals(saved, result);
        verify(notificationRepository).save(any(Notification.class));
        verify(messagingTemplate).convertAndSend(eq("/topic/notifications/" + WS), any(Object.class));
    }
}
