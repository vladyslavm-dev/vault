package dev.vladyslavm.vault.controller;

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
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.UUID;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;
    private final UserRepository userRepository;

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                              HttpServletResponse response) {
        AuthService.LoginResult result = authService.login(
                request.displayName(), request.password());
        jwtService.setAuthCookies(response, result.tokens());
        return ResponseEntity.ok(authService.toAuthResponse(result.user()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletResponse response) {
        UUID userId = extractUserId();
        authService.logout(userId);
        jwtService.clearAuthCookies(response);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/demo/{role}")
    public ResponseEntity<AuthResponse> demoLogin(
            @PathVariable String role,
            @RequestParam(required = false) String workspaceId,
            @RequestParam(required = false) Integer custodianIndex,
            HttpServletResponse response) {
        Role parsedRole = parseRole(role);
        AuthService.LoginResult result = authService.demoLogin(parsedRole, workspaceId, custodianIndex);
        jwtService.setAuthCookies(response, result.tokens());
        return ResponseEntity.ok(authService.toAuthResponse(result.user()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(HttpServletRequest request,
                                        HttpServletResponse response) {
        String refreshToken = extractRefreshCookie(request);
        if (refreshToken == null) {
            throw new DomainException("No refresh token provided.");
        }
        JwtService.TokenPair newTokens = authService.refreshTokens(refreshToken);
        jwtService.setAuthCookies(response, newTokens);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public ResponseEntity<AuthResponse> me() {
        UUID userId = extractUserId();
        String ws = extractWorkspaceId();
        User user = userRepository.findByIdAndWorkspaceId(userId, ws)
                .orElseThrow(() -> new DomainException("User not found."));
        return ResponseEntity.ok(authService.toAuthResponse(user));
    }

    private UUID extractUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getPrincipal() == null) {
            throw new DomainException("Not authenticated.");
        }
        return UUID.fromString(auth.getPrincipal().toString());
    }

    private String extractWorkspaceId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getDetails().toString();
    }

    private Role parseRole(String role) {
        try {
            return Role.valueOf(role.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new DomainException("Invalid role: " + role
                    + ". Valid roles: ADMIN, VAULT_MANAGER, CUSTODIAN, AUDITOR");
        }
    }

    private String extractRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        return Arrays.stream(cookies)
                .filter(c -> "vault_refresh".equals(c.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }
}
