package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    private static final int MAX_MANUAL_USERS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789!@#$";

    @Transactional(readOnly = true)
    public List<User> getAll(String workspaceId) {
        return userRepository.findByWorkspaceId(workspaceId);
    }

    // Admin creates user: auto-generate email + password, return raw password for one-time display
    @Transactional
    public CreateResult createUser(String displayName, String role, UUID adminId, String workspaceId) {
        Role parsedRole = parseRole(role);
        String sanitizedName = SanitizationService.sanitize(displayName);

        var existingUsers = userRepository.findByWorkspaceId(workspaceId);

        long manuallyCreated = existingUsers.stream().filter(u -> !u.isDemo()).count();
        if (manuallyCreated >= MAX_MANUAL_USERS) {
            throw new DomainException("You can add up to 5 additional users in the demo. Please start a fresh session to reset.");
        }

        boolean nameTaken = existingUsers.stream()
                .anyMatch(u -> u.getDisplayName().equalsIgnoreCase(sanitizedName));
        if (nameTaken) {
            throw new DomainException("A user with this display name already exists in this workspace.");
        }

        String rawPassword = generatePassword(16);
        // Internal email: no real email needed for B2B, but DB requires unique email+workspace
        String email = sanitizedName.toLowerCase().replaceAll("\\s+", ".") + "@" + workspaceId.substring(0, 8) + ".vault";

        var user = User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .displayName(sanitizedName)
                .role(parsedRole)
                .workspaceId(workspaceId)
                .isDemo(false)
                .active(true)
                .build();

        User saved = userRepository.save(user);

        auditService.createEntry(null, adminId, AuditAction.USER_CREATED,
                "User created: " + saved.getDisplayName() + " (" + parsedRole + ")", workspaceId);

        return new CreateResult(saved, rawPassword);
    }

    @Transactional
    public String resetPassword(UUID userId, UUID adminId, String workspaceId) {
        User user = findUser(userId, workspaceId);
        if (user.isSystemLocked()) {
            throw new DomainException("Protected account password cannot be reset.");
        }
        String rawPassword = generatePassword(16);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        userRepository.save(user);

        auditService.createEntry(null, adminId, AuditAction.PASSWORD_RESET,
                "Password reset: " + user.getDisplayName(), workspaceId);

        return rawPassword;
    }

    @Transactional
    public void disableUser(UUID userId, UUID adminId, String workspaceId) {
        User user = findUser(userId, workspaceId);
        if (user.isSystemLocked()) {
            throw new DomainException("Protected account cannot be disabled.");
        }
        user.setActive(false);
        userRepository.save(user);

        auditService.createEntry(null, adminId, AuditAction.USER_DISABLED,
                "User disabled: " + user.getDisplayName(), workspaceId);
    }

    @Transactional
    public void enableUser(UUID userId, UUID adminId, String workspaceId) {
        User user = findUser(userId, workspaceId);
        if (user.isSystemLocked()) {
            throw new DomainException("Protected account cannot be enabled.");
        }
        user.setActive(true);
        userRepository.save(user);

        auditService.createEntry(null, adminId, AuditAction.USER_ENABLED,
                "User enabled: " + user.getDisplayName(), workspaceId);
    }

    private User findUser(UUID id, String workspaceId) {
        return userRepository.findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> new EntityNotFoundException("User not found: " + id));
    }

    private Role parseRole(String role) {
        try {
            return Role.valueOf(role.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new DomainException("Invalid role: " + role
                    + ". Valid roles: ADMIN, VAULT_MANAGER, CUSTODIAN, AUDITOR");
        }
    }

    private String generatePassword(int length) {
        var sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(PASSWORD_CHARS.charAt(RANDOM.nextInt(PASSWORD_CHARS.length())));
        }
        return sb.toString();
    }

    public record CreateResult(User user, String rawPassword) {}
}
