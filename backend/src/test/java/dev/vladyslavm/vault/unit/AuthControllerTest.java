package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.controller.AuthController;
import dev.vladyslavm.vault.dto.auth.AuthResponse;
import dev.vladyslavm.vault.dto.auth.LoginRequest;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AuthService;
import dev.vladyslavm.vault.service.JwtService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock AuthService authService;
    @Mock JwtService jwtService;
    @Mock UserRepository userRepository;
    @Mock HttpServletResponse response;
    @Mock HttpServletRequest request;

    @InjectMocks AuthController controller;

    @AfterEach
    void tearDown() {
        TestSecurityContext.clear();
    }

    @Test
    void login_setsCookiesAndReturnsAuthResponse() {
        User user = demoUser();
        AuthResponse authResponse = new AuthResponse(user.getId(), user.getEmail(), user.getDisplayName(),
                user.getRole().name(), user.getWorkspaceId(), Instant.now().plusSeconds(3600));
        JwtService.TokenPair tokens = new JwtService.TokenPair("access", "refresh");
        when(authService.login("Admin", "Secret123!")).thenReturn(new AuthService.LoginResult(tokens, user));
        when(authService.toAuthResponse(user)).thenReturn(authResponse);

        ResponseEntity<AuthResponse> result = controller.login(new LoginRequest("Admin", "Secret123!"), response);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(authResponse, result.getBody());
        verify(jwtService).setAuthCookies(response, tokens);
    }

    @Test
    void logout_clearsCookiesAndReturnsNoContent() {
        UUID userId = UUID.randomUUID();
        TestSecurityContext.setUser(userId, "ws-1", Role.ADMIN);

        ResponseEntity<Void> result = controller.logout(response);

        assertEquals(HttpStatus.NO_CONTENT, result.getStatusCode());
        verify(authService).logout(userId);
        verify(jwtService).clearAuthCookies(response);
    }

    @Test
    void demoLogin_validRole_setsCookiesAndReturnsAuthResponse() {
        User user = demoUser();
        AuthResponse authResponse = new AuthResponse(user.getId(), user.getEmail(), user.getDisplayName(),
                user.getRole().name(), user.getWorkspaceId(), null);
        JwtService.TokenPair tokens = new JwtService.TokenPair("access", "refresh");
        when(authService.demoLogin(Role.ADMIN, "ws-1", 2)).thenReturn(new AuthService.LoginResult(tokens, user));
        when(authService.toAuthResponse(user)).thenReturn(authResponse);

        ResponseEntity<AuthResponse> result = controller.demoLogin("admin", "ws-1", 2, response);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(authResponse, result.getBody());
        verify(jwtService).setAuthCookies(response, tokens);
    }

    @Test
    void demoLogin_invalidRole_throwsDomainException() {
        DomainException ex = assertThrows(DomainException.class,
                () -> controller.demoLogin("ghost", null, null, response));

        assertEquals("Invalid role: ghost. Valid roles: ADMIN, VAULT_MANAGER, CUSTODIAN, AUDITOR", ex.getMessage());
    }

    @Test
    void refresh_withoutCookie_throwsDomainException() {
        when(request.getCookies()).thenReturn(null);

        DomainException ex = assertThrows(DomainException.class, () -> controller.refresh(request, response));

        assertEquals("No refresh token provided.", ex.getMessage());
    }

    @Test
    void me_returnsAuthenticatedUserProfile() {
        UUID userId = UUID.randomUUID();
        TestSecurityContext.setUser(userId, "ws-1", Role.ADMIN);
        User user = demoUser();
        user.setId(userId);
        AuthResponse authResponse = new AuthResponse(userId, user.getEmail(), user.getDisplayName(),
                user.getRole().name(), user.getWorkspaceId(), null);
        when(userRepository.findByIdAndWorkspaceId(userId, "ws-1")).thenReturn(Optional.of(user));
        when(authService.toAuthResponse(user)).thenReturn(authResponse);

        ResponseEntity<AuthResponse> result = controller.me();

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(authResponse, result.getBody());
    }

    @Test
    void refresh_withCookie_rotatesTokensAndReturnsNoContent() {
        JwtService.TokenPair tokens = new JwtService.TokenPair("new-access", "new-refresh");
        when(request.getCookies()).thenReturn(new Cookie[] { new Cookie("vault_refresh", "refresh-123") });
        when(authService.refreshTokens("refresh-123")).thenReturn(tokens);

        ResponseEntity<Void> result = controller.refresh(request, response);

        assertEquals(HttpStatus.NO_CONTENT, result.getStatusCode());
        verify(jwtService).setAuthCookies(response, tokens);
    }

    private User demoUser() {
        return User.builder()
                .id(UUID.randomUUID())
                .email("admin@test.local")
                .passwordHash("hash")
                .displayName("Admin")
                .role(Role.ADMIN)
                .workspaceId("ws-1")
                .isDemo(true)
                .active(true)
                .systemLocked(false)
                .build();
    }
}
