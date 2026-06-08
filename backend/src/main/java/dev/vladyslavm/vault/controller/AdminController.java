package dev.vladyslavm.vault.controller;

import dev.vladyslavm.vault.dto.admin.CreateUserRequest;
import dev.vladyslavm.vault.dto.admin.CreateUserResponse;
import dev.vladyslavm.vault.dto.admin.ResetPasswordResponse;
import dev.vladyslavm.vault.dto.admin.UserResponse;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.mapper.UserMapper;
import dev.vladyslavm.vault.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminController {

    private final UserService userService;
    private final UserMapper userMapper;

    @GetMapping("/users")
    public ResponseEntity<List<UserResponse>> listUsers() {
        List<UserResponse> users = userService.getAll(workspaceId())
                .stream().map(userMapper::toResponse).toList();
        return ResponseEntity.ok(users);
    }

    @PostMapping("/users")
    public ResponseEntity<CreateUserResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        var result = userService.createUser(
                request.displayName(), request.role(), userId(), workspaceId());
        var response = new CreateUserResponse(
                result.user().getId(),
                result.user().getDisplayName(),
                result.user().getRole().name(),
                result.rawPassword());
        return ResponseEntity
                .created(URI.create("/admin/users/" + result.user().getId()))
                .body(response);
    }

    @PutMapping("/users/{id}/reset-password")
    public ResponseEntity<ResetPasswordResponse> resetPassword(@PathVariable UUID id) {
        String newPassword = userService.resetPassword(id, userId(), workspaceId());
        return ResponseEntity.ok(new ResetPasswordResponse(id, newPassword));
    }

    @PutMapping("/users/{id}/disable")
    public ResponseEntity<Void> disableUser(@PathVariable UUID id) {
        if (id.equals(userId())) {
            throw new DomainException("Cannot disable your own account");
        }
        userService.disableUser(id, userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/users/{id}/enable")
    public ResponseEntity<Void> enableUser(@PathVariable UUID id) {
        userService.enableUser(id, userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    private UUID userId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }

    private String workspaceId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getDetails().toString();
    }
}
