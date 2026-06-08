package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.RefreshToken;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.repository.RefreshTokenRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.security.JwtTokenProvider;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class JwtService {

    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;

    @Value("${jwt.refresh-expiry-days}")
    private long refreshExpiryDays;

    @Value("${jwt.refresh-cookie-path:/auth/refresh}")
    private String refreshCookiePath;

    @Value("${spring.profiles.active:}")
    private String activeProfile;

    private static final int ACCESS_MAX_AGE_SECONDS = 15 * 60;
    private static final String ACCESS_COOKIE = "vault_token";
    private static final String REFRESH_COOKIE = "vault_refresh";

    public record TokenPair(String accessToken, String refreshToken) {}

    // Generates JWT access + opaque refresh, persists the hashed refresh in PostgreSQL
    @Transactional
    public TokenPair generateTokenPair(User user) {
        String accessToken = jwtTokenProvider.generateAccessToken(
                user.getId(),
                user.getWorkspaceId(),
                user.getRole().name(),
                user.getDisplayName()
        );

        String rawRefresh = generateOpaqueToken();
        String hashedRefresh = hashToken(rawRefresh);

        var refreshToken = RefreshToken.builder()
                .userId(user.getId())
                .tokenHash(hashedRefresh)
                .expiresAt(Instant.now().plus(refreshExpiryDays, ChronoUnit.DAYS))
                .workspaceId(user.getWorkspaceId())
                .build();

        refreshTokenRepository.save(refreshToken);

        return new TokenPair(accessToken, rawRefresh);
    }

    // Rotates refresh token: revokes old, issues new pair, links via replacedBy
    @Transactional
    public TokenPair refreshTokens(String rawRefreshToken) {
        String hashedToken = hashToken(rawRefreshToken);

        RefreshToken existing = refreshTokenRepository.findByTokenHashAndRevokedFalse(hashedToken)
                .orElseThrow(() -> new DomainException("Invalid or revoked refresh token."));

        if (existing.getExpiresAt().isBefore(Instant.now())) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
            throw new DomainException("Refresh token has expired. Please log in again.");
        }

        User user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> new DomainException("User no longer exists."));

        if (!user.isActive()) {
            throw new DomainException("Account has been disabled.");
        }

        // Issue new pair before revoking old (so replacedBy can be set)
        TokenPair newPair = generateTokenPairInternal(user);

        // Revoke old token and link to the new one
        String newHash = hashToken(newPair.refreshToken());
        RefreshToken newToken = refreshTokenRepository.findByTokenHashAndRevokedFalse(newHash)
                .orElseThrow();
        existing.setRevoked(true);
        existing.setReplacedBy(newToken.getId());
        refreshTokenRepository.save(existing);

        return newPair;
    }

    @Transactional
    public void revokeAllUserTokens(UUID userId) {
        refreshTokenRepository.revokeAllByUserId(userId);
    }

    // Sets HttpOnly, Secure, SameSite=Strict cookies for both tokens.
    // In dev (HTTP), Secure is skipped so cookies work on localhost.
    public void setAuthCookies(HttpServletResponse response, TokenPair tokenPair) {
        int refreshMaxAge = (int) (refreshExpiryDays * 24 * 60 * 60);
        addCookie(response, ACCESS_COOKIE, tokenPair.accessToken(),
                ACCESS_MAX_AGE_SECONDS, "/");
        addCookie(response, REFRESH_COOKIE, tokenPair.refreshToken(),
                refreshMaxAge, refreshCookiePath);
    }

    public void clearAuthCookies(HttpServletResponse response) {
        addCookie(response, ACCESS_COOKIE, "", 0, "/");
        addCookie(response, REFRESH_COOKIE, "", 0, refreshCookiePath);
    }

    // -- Internal helpers --

    // Same as generateTokenPair but without the transaction annotation (for use within refreshTokens)
    private TokenPair generateTokenPairInternal(User user) {
        String accessToken = jwtTokenProvider.generateAccessToken(
                user.getId(),
                user.getWorkspaceId(),
                user.getRole().name(),
                user.getDisplayName()
        );

        String rawRefresh = generateOpaqueToken();
        String hashedRefresh = hashToken(rawRefresh);

        var refreshToken = RefreshToken.builder()
                .userId(user.getId())
                .tokenHash(hashedRefresh)
                .expiresAt(Instant.now().plus(refreshExpiryDays, ChronoUnit.DAYS))
                .workspaceId(user.getWorkspaceId())
                .build();

        refreshTokenRepository.save(refreshToken);

        return new TokenPair(accessToken, rawRefresh);
    }

    private void addCookie(HttpServletResponse response, String name, String value,
                           int maxAge, String path) {
        boolean isProduction = !"dev".equals(activeProfile);
        String secure = isProduction ? "; Secure" : "";
        String header = String.format("%s=%s; Path=%s; Max-Age=%d; HttpOnly; SameSite=Strict%s",
                name, value, path, maxAge, secure);
        response.addHeader("Set-Cookie", header);
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
