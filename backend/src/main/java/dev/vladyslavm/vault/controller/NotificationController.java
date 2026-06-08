package dev.vladyslavm.vault.controller;

import dev.vladyslavm.vault.dto.notification.NotificationResolveResponse;
import dev.vladyslavm.vault.dto.notification.NotificationResponse;
import dev.vladyslavm.vault.mapper.NotificationMapper;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.service.NotificationResolverService;
import dev.vladyslavm.vault.service.NotificationService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final NotificationResolverService notificationResolverService;
    private final NotificationMapper notificationMapper;

    @GetMapping
    public ResponseEntity<List<NotificationResponse>> list() {
        UUID currentUserId = userId();
        String currentWorkspaceId = workspaceId();
        Role currentRole = role();

        List<NotificationResponse> notifications = notificationService
                .getForUser(currentUserId, currentWorkspaceId)
                .stream()
                .map(notification -> {
                    var hydration = notificationResolverService.hydrate(
                            notification,
                            currentRole,
                            currentUserId,
                            currentWorkspaceId
                    );
                    return notificationMapper.toResponse(
                            notification,
                            hydration.openable(),
                            hydration.resolutionState(),
                            hydration.targetType()
                    );
                })
                .toList();

        return ResponseEntity.ok(notifications);
    }

    @GetMapping("/unread-count")
    public ResponseEntity<Map<String, Long>> unreadCount() {
        long count = notificationService.getUnreadCount(userId(), workspaceId());
        return ResponseEntity.ok(Map.of("count", count));
    }

    @PutMapping("/{id}/read")
    public ResponseEntity<Void> markRead(@PathVariable UUID id) {
        notificationService.markRead(id, userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/read-all")
    public ResponseEntity<Void> markAllRead() {
        notificationService.markAllRead(userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteAll() {
        notificationService.deleteAll(userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/resolve")
    public ResponseEntity<NotificationResolveResponse> resolve(@PathVariable UUID id) {
        UUID currentUserId = userId();
        String currentWorkspaceId = workspaceId();
        Role currentRole = role();

        var notification = notificationService.findOwned(id, currentUserId, currentWorkspaceId)
                .orElseThrow(() -> new EntityNotFoundException("Notification not found"));

        NotificationResolveResponse result = notificationResolverService.resolve(
                notification,
                currentRole,
                currentUserId,
                currentWorkspaceId
        );

        return ResponseEntity.ok(result);
    }

    private UUID userId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }

    private String workspaceId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getDetails().toString();
    }

    private Role role() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .map(this::toRole)
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("Missing role authority."));
    }

    private Role toRole(String roleValue) {
        try {
            return Role.valueOf(roleValue);
        } catch (IllegalArgumentException e) {
            throw new AccessDeniedException("Invalid role authority: " + roleValue);
        }
    }
}
