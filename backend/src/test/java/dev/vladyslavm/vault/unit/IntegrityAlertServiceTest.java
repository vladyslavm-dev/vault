package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.NotificationType;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.NotificationRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AuditService;
import dev.vladyslavm.vault.service.IntegrityAlertService;
import dev.vladyslavm.vault.service.NotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IntegrityAlertServiceTest {

    @Mock
    AuditService auditService;

    @Mock
    UserRepository userRepository;

    @Mock
    NotificationRepository notificationRepository;

    @Mock
    NotificationService notificationService;

    @InjectMocks
    IntegrityAlertService integrityAlertService;

    private static final String WS = "workspace-1";

    @Test
    @DisplayName("emits integrity alert only when broken entry has no existing notification")
    void emitForWorkspace_emitsWhenNotExists() {
        UUID entryId = UUID.randomUUID();
        UUID auditorId = UUID.randomUUID();

        var report = new AuditService.IntegrityReport(false, 3,
                List.of(new AuditService.IntegrityError(entryId, 2, "expected", "actual")));

        User auditor = User.builder()
                .id(auditorId)
                .workspaceId(WS)
                .role(Role.AUDITOR)
                .active(true)
                .build();

        when(auditService.verifyChainIntegrity(WS)).thenReturn(report);
        when(userRepository.findByWorkspaceIdAndRoleAndActiveTrue(WS, Role.AUDITOR)).thenReturn(List.of(auditor));
        when(userRepository.findByWorkspaceIdAndRoleAndActiveTrue(WS, Role.ADMIN)).thenReturn(List.of());
        when(notificationRepository.existsByUserIdAndWorkspaceIdAndTypeAndReferenceId(
                auditorId, WS, NotificationType.INTEGRITY_ALERT, entryId)).thenReturn(false);

        int emitted = integrityAlertService.emitForWorkspace(WS);

        assertEquals(1, emitted);
        verify(notificationService).create(
                auditorId,
                NotificationType.INTEGRITY_ALERT,
                "Integrity Alert",
                "Hash mismatch detected in the audit trail.",
                entryId,
                WS
        );
    }

    @Test
    @DisplayName("does not emit duplicate integrity alert for same broken entry reference")
    void emitForWorkspace_skipsDuplicate() {
        UUID entryId = UUID.randomUUID();
        UUID auditorId = UUID.randomUUID();

        var report = new AuditService.IntegrityReport(false, 3,
                List.of(new AuditService.IntegrityError(entryId, 2, "expected", "actual")));

        User auditor = User.builder()
                .id(auditorId)
                .workspaceId(WS)
                .role(Role.AUDITOR)
                .active(true)
                .build();

        when(auditService.verifyChainIntegrity(WS)).thenReturn(report);
        when(userRepository.findByWorkspaceIdAndRoleAndActiveTrue(WS, Role.AUDITOR)).thenReturn(List.of(auditor));
        when(userRepository.findByWorkspaceIdAndRoleAndActiveTrue(WS, Role.ADMIN)).thenReturn(List.of());
        when(notificationRepository.existsByUserIdAndWorkspaceIdAndTypeAndReferenceId(
                auditorId, WS, NotificationType.INTEGRITY_ALERT, entryId)).thenReturn(true);

        int emitted = integrityAlertService.emitForWorkspace(WS);

        assertEquals(0, emitted);
        verify(notificationService, never()).create(
                auditorId,
                NotificationType.INTEGRITY_ALERT,
                "Integrity Alert",
                "Hash mismatch detected in the audit trail.",
                entryId,
                WS
        );
    }

    @Test
    @DisplayName("emits integrity alert to both auditor and admin recipients")
    void emitForWorkspace_emitsForAuditorAndAdmin() {
        UUID entryId = UUID.randomUUID();
        UUID auditorId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        var report = new AuditService.IntegrityReport(false, 2,
                List.of(new AuditService.IntegrityError(entryId, 1, "expected", "actual")));

        User auditor = User.builder()
                .id(auditorId)
                .workspaceId(WS)
                .role(Role.AUDITOR)
                .active(true)
                .build();
        User admin = User.builder()
                .id(adminId)
                .workspaceId(WS)
                .role(Role.ADMIN)
                .active(true)
                .build();

        when(auditService.verifyChainIntegrity(WS)).thenReturn(report);
        when(userRepository.findByWorkspaceIdAndRoleAndActiveTrue(WS, Role.AUDITOR)).thenReturn(List.of(auditor));
        when(userRepository.findByWorkspaceIdAndRoleAndActiveTrue(WS, Role.ADMIN)).thenReturn(List.of(admin));
        when(notificationRepository.existsByUserIdAndWorkspaceIdAndTypeAndReferenceId(
                auditorId, WS, NotificationType.INTEGRITY_ALERT, entryId)).thenReturn(false);
        when(notificationRepository.existsByUserIdAndWorkspaceIdAndTypeAndReferenceId(
                adminId, WS, NotificationType.INTEGRITY_ALERT, entryId)).thenReturn(false);

        int emitted = integrityAlertService.emitForWorkspace(WS);

        assertEquals(2, emitted);
        verify(notificationService).create(
                auditorId,
                NotificationType.INTEGRITY_ALERT,
                "Integrity Alert",
                "Hash mismatch detected in the audit trail.",
                entryId,
                WS
        );
        verify(notificationService).create(
                adminId,
                NotificationType.INTEGRITY_ALERT,
                "Integrity Alert",
                "Hash mismatch detected in the audit trail.",
                entryId,
                WS
        );
    }
}
