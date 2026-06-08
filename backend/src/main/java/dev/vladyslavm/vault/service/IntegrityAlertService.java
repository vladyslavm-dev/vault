package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.repository.NotificationRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class IntegrityAlertService {

    private static final Logger log = LoggerFactory.getLogger(IntegrityAlertService.class);

    private final AuditService auditService;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationService notificationService;

    @Transactional
    public int emitForWorkspace(String workspaceId) {
        var report = auditService.verifyChainIntegrity(workspaceId);
        if (report.valid() || report.errors().isEmpty()) {
            return 0;
        }

        List<User> recipients = new ArrayList<>();
        recipients.addAll(userRepository.findByWorkspaceIdAndRoleAndActiveTrue(workspaceId, Role.AUDITOR));
        recipients.addAll(userRepository.findByWorkspaceIdAndRoleAndActiveTrue(workspaceId, Role.ADMIN));
        recipients = new ArrayList<>(new LinkedHashMap<>(
                recipients.stream().collect(java.util.stream.Collectors.toMap(User::getId, u -> u, (a, b) -> a))
        ).values());

        if (recipients.isEmpty()) {
            return 0;
        }

        int emitted = 0;
        for (var error : report.errors()) {
            for (var recipient : recipients) {
                boolean exists = notificationRepository.existsByUserIdAndWorkspaceIdAndTypeAndReferenceId(
                        recipient.getId(),
                        workspaceId,
                        NotificationType.INTEGRITY_ALERT,
                        error.entryId()
                );
                if (exists) {
                    continue;
                }

                notificationService.create(
                        recipient.getId(),
                        NotificationType.INTEGRITY_ALERT,
                        "Integrity Alert",
                        VaultCopyFormatter.notificationIntegrityAlert(),
                        error.entryId(),
                        workspaceId
                );
                emitted++;
            }
        }

        if (emitted > 0) {
            log.debug("Integrity alerts emitted: workspace={} count={}", workspaceId.substring(0, 8), emitted);
        }

        return emitted;
    }
}
