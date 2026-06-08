package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.Workspace;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AuthService;
import dev.vladyslavm.vault.service.JwtService;
import dev.vladyslavm.vault.service.SeederService;
import dev.vladyslavm.vault.service.WorkspaceLifecycleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtService jwtService;
    @Mock SeederService seederService;
    @Mock WorkspaceLifecycleService workspaceLifecycleService;

    @InjectMocks AuthService authService;

    @Test
    @DisplayName("Login authenticates seeded user with reset password credentials")
    void login_seededUserPassword_works() {
        User seededAdmin = demoUser("Admin_abc12345", Role.ADMIN, true);
        seededAdmin.setPasswordHash("encoded-new-pass");

        when(userRepository.findByDisplayNameIgnoreCase("Admin_abc12345")).thenReturn(List.of(seededAdmin));
        when(passwordEncoder.matches("fW$gyUAww5Yej8@b", "encoded-new-pass")).thenReturn(true);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jwtService.generateTokenPair(any(User.class)))
                .thenReturn(new JwtService.TokenPair("access", "refresh"));

        AuthService.LoginResult result = authService.login("Admin_abc12345", "fW$gyUAww5Yej8@b");

        assertNotNull(result);
        assertNotNull(result.user());
        verify(userRepository).save(seededAdmin);
        verify(jwtService).generateTokenPair(seededAdmin);
    }

    @Test
    @DisplayName("Login still rejects disabled seeded user even with matching password")
    void login_disabledSeededUser_throwsDisabled() {
        User seededDisabled = demoUser("Former Employee", Role.CUSTODIAN, false);
        seededDisabled.setPasswordHash("encoded-pass");

        when(userRepository.findByDisplayNameIgnoreCase("Former Employee")).thenReturn(List.of(seededDisabled));
        when(passwordEncoder.matches("any-pass", "encoded-pass")).thenReturn(true);

        DomainException ex = assertThrows(DomainException.class,
                () -> authService.login("Former Employee", "any-pass"));

        assertEquals("Account has been disabled.", ex.getMessage());
        verify(jwtService, never()).generateTokenPair(any(User.class));
    }

    @Test
    @DisplayName("Demo login returns disabled error for inactive selected user in existing workspace")
    void demoLogin_existingWorkspaceDisabledUser_throws() {
        String ws = "workspace-1";
        User custodian1 = demoUser("Custodian 1_ws", Role.CUSTODIAN, true);
        User custodian2 = demoUser("Custodian 2_ws", Role.CUSTODIAN, false);
        when(workspaceLifecycleService.exists(ws)).thenReturn(true);
        when(userRepository.findByWorkspaceIdAndRoleAndIsDemoTrue(ws, Role.CUSTODIAN))
                .thenReturn(List.of(custodian1, custodian2));

        DomainException ex = assertThrows(DomainException.class,
                () -> authService.demoLogin(Role.CUSTODIAN, ws, 2));

        assertEquals("Account has been disabled.", ex.getMessage());
        verify(seederService, never()).seedWorkspace(any(), any());
        verify(jwtService, never()).generateTokenPair(any(User.class));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("Fresh demo login creates one workspace and returns workspace-created expiry")
    void demoLogin_freshWorkspace_createsWorkspaceAndUsesStableExpiry() {
        String staleWs = "stale-workspace";
        User seededAdmin = demoUser("Admin_new", Role.ADMIN, true);
        Instant createdAt = Instant.parse("2026-04-06T09:00:00Z");
        Instant expiresAt = createdAt.plusSeconds(24 * 60 * 60);

        when(workspaceLifecycleService.exists(staleWs)).thenReturn(false);
        when(workspaceLifecycleService.createDemoWorkspace(any())).thenAnswer(inv -> Workspace.builder()
                .id(inv.getArgument(0, String.class))
                .isDemo(true)
                .createdAt(createdAt)
                .build());
        when(userRepository.findByWorkspaceIdAndRoleAndIsDemoTrue(any(), eq(Role.ADMIN)))
                .thenAnswer(inv -> {
                    seededAdmin.setWorkspaceId(inv.getArgument(0, String.class));
                    return List.of(seededAdmin);
                });
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(workspaceLifecycleService.resolveWorkspaceExpiresAt(any())).thenReturn(expiresAt);
        when(jwtService.generateTokenPair(any(User.class)))
                .thenReturn(new JwtService.TokenPair("access", "refresh"));

        AuthService.LoginResult result = authService.demoLogin(Role.ADMIN, staleWs, null);
        var response = authService.toAuthResponse(result.user());

        assertNotNull(result);
        assertNotNull(result.user());
        assertEquals(expiresAt, response.workspaceExpiresAt());
        verify(workspaceLifecycleService).createDemoWorkspace(result.user().getWorkspaceId());
        verify(seederService).seedWorkspace(any(), eq(Role.ADMIN));
        verify(jwtService).generateTokenPair(any(User.class));
    }

    @Test
    @DisplayName("Demo workspace reuse updates lastLoginAt without changing workspace expiry")
    void demoLogin_existingWorkspace_keepsExpiryAndUpdatesLastLogin() {
        String ws = "workspace-1";
        Instant oldLastLogin = Instant.parse("2026-01-06T07:00:00Z");
        Instant expiresAt = Instant.parse("2026-04-07T09:00:00Z");
        User admin = demoUser("Admin_ws", Role.ADMIN, true);
        admin.setWorkspaceId(ws);
        admin.setLastLoginAt(oldLastLogin);

        when(workspaceLifecycleService.exists(ws)).thenReturn(true);
        when(userRepository.findByWorkspaceIdAndRoleAndIsDemoTrue(ws, Role.ADMIN)).thenReturn(List.of(admin));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(workspaceLifecycleService.resolveWorkspaceExpiresAt(ws)).thenReturn(expiresAt);
        when(jwtService.generateTokenPair(any(User.class)))
                .thenReturn(new JwtService.TokenPair("access", "refresh"));

        AuthService.LoginResult result = authService.demoLogin(Role.ADMIN, ws, null);
        var response = authService.toAuthResponse(result.user());

        assertNotNull(result.user().getLastLoginAt());
        assertTrue(result.user().getLastLoginAt().isAfter(oldLastLogin));
        assertEquals(expiresAt, response.workspaceExpiresAt());
        verify(seederService, never()).seedWorkspace(any(), any());
    }

    @Test
    @DisplayName("Admin login still updates lastLoginAt while auth response keeps workspace expiry")
    void login_adminLastLoginStillUpdatesWithoutMovingWorkspaceExpiry() {
        Instant oldLastLogin = Instant.parse("2026-01-06T06:00:00Z");
        Instant expiresAt = Instant.parse("2026-04-07T09:00:00Z");
        User seededAdmin = demoUser("Admin_abc12345", Role.ADMIN, true);
        seededAdmin.setPasswordHash("encoded-pass");
        seededAdmin.setLastLoginAt(oldLastLogin);

        when(userRepository.findByDisplayNameIgnoreCase("Admin_abc12345")).thenReturn(List.of(seededAdmin));
        when(passwordEncoder.matches("demo-pass", "encoded-pass")).thenReturn(true);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(workspaceLifecycleService.resolveWorkspaceExpiresAt(seededAdmin.getWorkspaceId())).thenReturn(expiresAt);
        when(jwtService.generateTokenPair(any(User.class)))
                .thenReturn(new JwtService.TokenPair("access", "refresh"));

        AuthService.LoginResult result = authService.login("Admin_abc12345", "demo-pass");
        var response = authService.toAuthResponse(result.user());

        assertNotNull(result.user().getLastLoginAt());
        assertTrue(result.user().getLastLoginAt().isAfter(oldLastLogin));
        assertEquals(expiresAt, response.workspaceExpiresAt());
    }

    private User demoUser(String displayName, Role role, boolean active) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(displayName.toLowerCase().replace(' ', '.') + "@demo")
                .passwordHash("hash")
                .displayName(displayName)
                .role(role)
                .workspaceId("workspace-1")
                .isDemo(true)
                .active(active)
                .systemLocked(false)
                .build();
    }
}
