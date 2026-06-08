package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.dto.auth.AuthResponse;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SeederService seederService;
    private final WorkspaceLifecycleService workspaceLifecycleService;

    // Multiple workspaces can share a display name, so login resolves the matching password hash.
    @Transactional
    public LoginResult login(String displayName, String password) {
        var candidates = userRepository.findByDisplayNameIgnoreCase(displayName);
        User user = candidates.stream()
                .filter(u -> passwordEncoder.matches(password, u.getPasswordHash()))
                .findFirst()
                .orElseThrow(() -> new DomainException("Invalid nickname or password."));

        if (!user.isActive()) {
            throw new DomainException("Account has been disabled.");
        }

        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        JwtService.TokenPair tokens = jwtService.generateTokenPair(user);
        return new LoginResult(tokens, user);
    }

    @Transactional
    public LoginResult demoLogin(Role role, String existingWorkspaceId, Integer custodianIndex) {
        if (existingWorkspaceId != null && !existingWorkspaceId.isBlank()
                && workspaceLifecycleService.exists(existingWorkspaceId)) {
            var existing = userRepository.findByWorkspaceIdAndRoleAndIsDemoTrue(existingWorkspaceId, role);
            if (!existing.isEmpty()) {
                User user = selectDemoUserForRole(existing, role, custodianIndex);
                if (!user.isActive()) {
                    throw new DomainException("Account has been disabled.");
                }
                user.setLastLoginAt(Instant.now());
                userRepository.save(user);
                JwtService.TokenPair tokens = jwtService.generateTokenPair(user);
                log.debug("Demo reuse: {} in workspace {}", role, existingWorkspaceId.substring(0, 8));
                return new LoginResult(tokens, user);
            }
            // Missing users means the workspace has already been cleaned up.
        }

        String workspaceId = UUID.randomUUID().toString();
        workspaceLifecycleService.createDemoWorkspace(workspaceId);
        seederService.seedWorkspace(workspaceId, role);

        List<User> seededUsers = userRepository.findByWorkspaceIdAndRoleAndIsDemoTrue(workspaceId, role);
        if (seededUsers.isEmpty()) {
            throw new IllegalStateException("Seeder failed to create " + role + " user");
        }
        User user = selectDemoUserForRole(seededUsers, role, custodianIndex);

        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        JwtService.TokenPair tokens = jwtService.generateTokenPair(user);
        return new LoginResult(tokens, user);
    }

    @Transactional
    public JwtService.TokenPair refreshTokens(String rawRefreshToken) {
        return jwtService.refreshTokens(rawRefreshToken);
    }

    @Transactional(readOnly = true)
    public AuthResponse toAuthResponse(User user) {
        Instant workspaceExpiresAt = workspaceLifecycleService.resolveWorkspaceExpiresAt(user.getWorkspaceId());
        return new AuthResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole().name(),
                user.getWorkspaceId(),
                workspaceExpiresAt
        );
    }

    @Transactional
    public void logout(UUID userId) {
        jwtService.revokeAllUserTokens(userId);
    }

    private User selectDemoUserForRole(List<User> candidates, Role role, Integer custodianIndex) {
        if (role != Role.CUSTODIAN) {
            return candidates.getFirst();
        }

        List<User> sorted = candidates.stream()
                .sorted(Comparator.comparing(User::getDisplayName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        int requested = custodianIndex != null && custodianIndex == 2 ? 2 : 1;
        int idx = Math.min(requested - 1, sorted.size() - 1);
        return sorted.get(idx);
    }

    public record LoginResult(JwtService.TokenPair tokens, User user) {}
}
