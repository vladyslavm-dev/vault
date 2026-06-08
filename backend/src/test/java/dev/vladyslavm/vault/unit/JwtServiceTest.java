package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.RefreshToken;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.RefreshTokenRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.security.JwtTokenProvider;
import dev.vladyslavm.vault.service.JwtService;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtServiceTest {

    @Mock JwtTokenProvider jwtTokenProvider;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock UserRepository userRepository;
    @Mock HttpServletResponse response;

    @InjectMocks JwtService jwtService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(jwtService, "refreshExpiryDays", 7L);
        ReflectionTestUtils.setField(jwtService, "refreshCookiePath", "/auth/refresh");
        ReflectionTestUtils.setField(jwtService, "activeProfile", "dev");
    }

    @Test
    void generateTokenPair_savesRefreshTokenAndReturnsOpaquePair() {
        User user = demoUser(true);
        when(jwtTokenProvider.generateAccessToken(user.getId(), user.getWorkspaceId(), user.getRole().name(), user.getDisplayName()))
                .thenReturn("access-token");
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        JwtService.TokenPair pair = jwtService.generateTokenPair(user);

        assertEquals("access-token", pair.accessToken());
        assertNotNull(pair.refreshToken());
        assertNotEquals("", pair.refreshToken());

        ArgumentCaptor<RefreshToken> tokenCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(tokenCaptor.capture());
        RefreshToken saved = tokenCaptor.getValue();
        assertEquals(user.getId(), saved.getUserId());
        assertEquals(user.getWorkspaceId(), saved.getWorkspaceId());
        assertNotNull(saved.getExpiresAt());
    }

    @Test
    void refreshTokens_rotatesRefreshTokenAndLinksReplacement() {
        User user = demoUser(true);
        RefreshToken existing = RefreshToken.builder()
                .id(UUID.randomUUID())
                .userId(user.getId())
                .tokenHash("old-hash")
                .workspaceId(user.getWorkspaceId())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        RefreshToken replacement = RefreshToken.builder()
                .id(UUID.randomUUID())
                .userId(user.getId())
                .tokenHash("new-hash")
                .workspaceId(user.getWorkspaceId())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString()))
                .thenReturn(Optional.of(existing))
                .thenReturn(Optional.of(replacement));
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(jwtTokenProvider.generateAccessToken(user.getId(), user.getWorkspaceId(), user.getRole().name(), user.getDisplayName()))
                .thenReturn("rotated-access");
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        JwtService.TokenPair pair = jwtService.refreshTokens("raw-refresh");

        assertEquals("rotated-access", pair.accessToken());
        assertNotNull(pair.refreshToken());
        assertEquals(true, existing.isRevoked());
        assertEquals(replacement.getId(), existing.getReplacedBy());
    }

    @Test
    void refreshTokens_expiredRefreshToken_revokesAndThrows() {
        RefreshToken expired = RefreshToken.builder()
                .id(UUID.randomUUID())
                .userId(UUID.randomUUID())
                .tokenHash("expired-hash")
                .workspaceId("ws-1")
                .expiresAt(Instant.now().minusSeconds(5))
                .build();

        when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.of(expired));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        DomainException ex = assertThrows(DomainException.class, () -> jwtService.refreshTokens("expired"));

        assertEquals("Refresh token has expired. Please log in again.", ex.getMessage());
        assertEquals(true, expired.isRevoked());
        verify(refreshTokenRepository).save(expired);
    }

    @Test
    void refreshTokens_disabledUser_throws() {
        User disabled = demoUser(false);
        RefreshToken token = RefreshToken.builder()
                .id(UUID.randomUUID())
                .userId(disabled.getId())
                .tokenHash("active-hash")
                .workspaceId(disabled.getWorkspaceId())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();

        when(refreshTokenRepository.findByTokenHashAndRevokedFalse(anyString())).thenReturn(Optional.of(token));
        when(userRepository.findById(disabled.getId())).thenReturn(Optional.of(disabled));

        DomainException ex = assertThrows(DomainException.class, () -> jwtService.refreshTokens("disabled"));

        assertEquals("Account has been disabled.", ex.getMessage());
    }

    @Test
    void setAuthCookies_devProfile_skipsSecureFlag() {
        jwtService.setAuthCookies(response, new JwtService.TokenPair("access", "refresh"));

        ArgumentCaptor<String> headerCaptor = ArgumentCaptor.forClass(String.class);
        verify(response, org.mockito.Mockito.times(2)).addHeader(org.mockito.Mockito.eq("Set-Cookie"), headerCaptor.capture());
        assertEquals(true, headerCaptor.getAllValues().stream().noneMatch(value -> value.contains("; Secure")));
    }

    @Test
    void setAuthCookies_usesConfiguredRefreshCookiePath() {
        ReflectionTestUtils.setField(jwtService, "activeProfile", "prod");
        ReflectionTestUtils.setField(jwtService, "refreshCookiePath", "/backend/auth/refresh");

        jwtService.setAuthCookies(response, new JwtService.TokenPair("access", "refresh"));
        jwtService.clearAuthCookies(response);

        ArgumentCaptor<String> headerCaptor = ArgumentCaptor.forClass(String.class);
        verify(response, org.mockito.Mockito.times(4)).addHeader(org.mockito.Mockito.eq("Set-Cookie"), headerCaptor.capture());
        var refreshHeaders = headerCaptor.getAllValues().stream()
                .filter(value -> value.startsWith("vault_refresh="))
                .toList();
        assertEquals(2, refreshHeaders.size());
        assertEquals(true, refreshHeaders.stream().allMatch(value -> value.contains("Path=/backend/auth/refresh")));
    }

    @Test
    void setAuthCookies_prodProfile_addsSecureFlagAndClearCookiesUseMaxAgeZero() {
        ReflectionTestUtils.setField(jwtService, "activeProfile", "prod");

        jwtService.setAuthCookies(response, new JwtService.TokenPair("access", "refresh"));
        jwtService.clearAuthCookies(response);

        ArgumentCaptor<String> headerCaptor = ArgumentCaptor.forClass(String.class);
        verify(response, org.mockito.Mockito.times(4)).addHeader(org.mockito.Mockito.eq("Set-Cookie"), headerCaptor.capture());
        assertEquals(true, headerCaptor.getAllValues().stream().anyMatch(value -> value.contains("; Secure")));
        assertEquals(true, headerCaptor.getAllValues().stream().anyMatch(value -> value.contains("Max-Age=0")));
    }

    private User demoUser(boolean active) {
        return User.builder()
                .id(UUID.randomUUID())
                .email("demo@test.local")
                .passwordHash("hash")
                .displayName("Demo")
                .role(Role.ADMIN)
                .workspaceId("ws-1")
                .isDemo(true)
                .active(active)
                .systemLocked(false)
                .build();
    }
}
