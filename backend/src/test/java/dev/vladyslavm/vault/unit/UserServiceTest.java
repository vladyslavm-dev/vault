package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AuditService;
import dev.vladyslavm.vault.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock AuditService auditService;

    @InjectMocks UserService userService;

    private static final String WS = "test-workspace";

    @Test
    @DisplayName("Protected account cannot reset password")
    void resetPassword_protectedAccount_throws() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        User user = buildUser(userId, true, false);
        when(userRepository.findByIdAndWorkspaceId(userId, WS)).thenReturn(Optional.of(user));

        DomainException ex = assertThrows(DomainException.class,
                () -> userService.resetPassword(userId, adminId, WS));

        assertEquals("Protected account password cannot be reset.", ex.getMessage());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("Protected account cannot be disabled")
    void disableUser_protectedAccount_throws() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        User user = buildUser(userId, true, true);
        when(userRepository.findByIdAndWorkspaceId(userId, WS)).thenReturn(Optional.of(user));

        DomainException ex = assertThrows(DomainException.class,
                () -> userService.disableUser(userId, adminId, WS));

        assertEquals("Protected account cannot be disabled.", ex.getMessage());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("Protected account cannot be enabled")
    void enableUser_protectedAccount_throws() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        User user = buildUser(userId, true, false);
        when(userRepository.findByIdAndWorkspaceId(userId, WS)).thenReturn(Optional.of(user));

        DomainException ex = assertThrows(DomainException.class,
                () -> userService.enableUser(userId, adminId, WS));

        assertEquals("Protected account cannot be enabled.", ex.getMessage());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("Normal users keep full reset/disable/enable behavior")
    void normalUser_managementPaths_work() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        User user = buildUser(userId, false, true);
        when(userRepository.findByIdAndWorkspaceId(userId, WS)).thenReturn(Optional.of(user));
        when(passwordEncoder.encode(anyString())).thenReturn("new-hash");

        userService.resetPassword(userId, adminId, WS);
        userService.disableUser(userId, adminId, WS);
        userService.enableUser(userId, adminId, WS);

        verify(userRepository, times(3)).save(user);
        verify(auditService).createEntry(eq(null), eq(adminId), eq(AuditAction.PASSWORD_RESET),
                anyString(), eq(WS));
        verify(auditService).createEntry(eq(null), eq(adminId), eq(AuditAction.USER_DISABLED),
                anyString(), eq(WS));
        verify(auditService).createEntry(eq(null), eq(adminId), eq(AuditAction.USER_ENABLED),
                anyString(), eq(WS));
    }

    private User buildUser(UUID id, boolean systemLocked, boolean active) {
        return User.builder()
                .id(id)
                .email("user@example.com")
                .passwordHash("hash")
                .displayName("Test User")
                .role(Role.CUSTODIAN)
                .workspaceId(WS)
                .isDemo(true)
                .active(active)
                .systemLocked(systemLocked)
                .build();
    }
}
