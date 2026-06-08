package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.model.Notification;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final Set<NotificationType> ACTIONABLE_TYPES = EnumSet.of(
            NotificationType.APPROVAL_REQUESTED,
            NotificationType.APPROVAL_GRANTED,
            NotificationType.APPROVAL_REJECTED,
            NotificationType.TRANSFER_REQUESTED,
            NotificationType.TRANSFER_COMPLETED,
            NotificationType.TRANSFER_REJECTED,
            NotificationType.INTEGRITY_ALERT,
            NotificationType.ASSET_ACTIVATED,
            NotificationType.ASSET_DISPOSED,
            NotificationType.ASSET_PENDING_DISPOSAL,
            NotificationType.ISSUE_REPORTED,
            NotificationType.ISSUE_REPORT_REJECTED
    );

    private final NotificationRepository notificationRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @Transactional
    public Notification create(UUID userId, NotificationType type, String title,
                               String body, UUID referenceId, String workspaceId) {
        validateReference(type, referenceId);

        var notification = Notification.builder()
                .userId(userId)
                .type(type)
                .title(title)
                .body(body)
                .referenceId(referenceId)
                .workspaceId(workspaceId)
                .build();

        Notification saved = notificationRepository.save(notification);

        broadcastToWorkspace("notifications", workspaceId);

        log.debug("Notification [{}] sent to user {} in workspace {}",
                type, userId, workspaceId.substring(0, 8));
        return saved;
    }

    private void validateReference(NotificationType type, UUID referenceId) {
        if (ACTIONABLE_TYPES.contains(type) && referenceId == null) {
            throw new IllegalArgumentException("Actionable notification type " + type + " requires referenceId.");
        }
    }

    @Transactional(readOnly = true)
    public List<Notification> getForUser(UUID userId, String workspaceId) {
        return notificationRepository.findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(userId, workspaceId);
    }

    @Transactional(readOnly = true)
    public long getUnreadCount(UUID userId, String workspaceId) {
        return notificationRepository.countUnreadByUserIdAndWorkspaceId(userId, workspaceId);
    }

    @Transactional(readOnly = true)
    public Optional<Notification> findOwned(UUID notificationId, UUID userId, String workspaceId) {
        return notificationRepository.findById(notificationId)
                .filter(n -> n.getUserId().equals(userId) && n.getWorkspaceId().equals(workspaceId));
    }

    @Transactional
    public void markRead(UUID notificationId, UUID userId, String workspaceId) {
        findOwned(notificationId, userId, workspaceId)
                .ifPresent(n -> {
                    n.setRead(true);
                    notificationRepository.save(n);
                });
    }

    @Transactional
    public void markAllRead(UUID userId, String workspaceId) {
        List<Notification> unread = notificationRepository
                .findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(userId, workspaceId)
                .stream()
                .filter(n -> !n.isRead())
                .toList();

        unread.forEach(n -> n.setRead(true));
        notificationRepository.saveAll(unread);
    }

    @Transactional
    public void deleteAll(UUID userId, String workspaceId) {
        List<Notification> all = notificationRepository
                .findByUserIdAndWorkspaceIdOrderByCreatedAtDesc(userId, workspaceId);
        notificationRepository.deleteAll(all);
    }

    // Broadcast a lightweight workspace event so clients re-fetch via REST.
    // Approvals, transfers, audit, and notifications all use this pattern.
    public void broadcastToWorkspace(String channel, String workspaceId) {
        messagingTemplate.convertAndSend(
                "/topic/" + channel + "/" + workspaceId,
                (Object) Map.of("event", channel, "ts", System.currentTimeMillis()));
    }
}
