package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.controller.AdminController;
import dev.vladyslavm.vault.dto.admin.CreateUserRequest;
import dev.vladyslavm.vault.dto.admin.UserResponse;
import dev.vladyslavm.vault.exception.DomainException;
import dev.vladyslavm.vault.mapper.UserMapper;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminControllerTest {

    @Mock UserService userService;
    @Mock UserMapper userMapper;

    @InjectMocks AdminController controller;

    @AfterEach
    void tearDown() {
        TestSecurityContext.clear();
    }

    @Test
    void listCreateResetAndEnable_delegate() {
        UUID adminId = UUID.randomUUID();
        UUID createdUserId = UUID.randomUUID();
        User user = user(createdUserId, "Vault Manager");
        UserResponse response = new UserResponse(createdUserId, "Vault Manager", Role.VAULT_MANAGER.name(), true, false, Instant.now(), null);
        TestSecurityContext.setUser(adminId, "ws-1", Role.ADMIN);
        when(userService.getAll("ws-1")).thenReturn(List.of(user));
        when(userMapper.toResponse(user)).thenReturn(response);
        when(userService.createUser("Vault Manager", "VAULT_MANAGER", adminId, "ws-1"))
                .thenReturn(new UserService.CreateResult(user, "GeneratedPass1!"));
        when(userService.resetPassword(createdUserId, adminId, "ws-1")).thenReturn("ResetPass2!");

        assertEquals(List.of(response), controller.listUsers().getBody());
        assertEquals(HttpStatus.CREATED, controller.createUser(new CreateUserRequest("Vault Manager", "VAULT_MANAGER")).getStatusCode());
        assertEquals("ResetPass2!", controller.resetPassword(createdUserId).getBody().generatedPassword());
        assertEquals(HttpStatus.NO_CONTENT, controller.enableUser(createdUserId).getStatusCode());
    }

    @Test
    void disableUser_selfDisable_throwsDomainException() {
        UUID adminId = UUID.randomUUID();
        TestSecurityContext.setUser(adminId, "ws-1", Role.ADMIN);

        DomainException ex = assertThrows(DomainException.class, () -> controller.disableUser(adminId));

        assertEquals("Cannot disable your own account", ex.getMessage());
    }

    @Test
    void disableUser_otherAccount_delegates() {
        UUID adminId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        TestSecurityContext.setUser(adminId, "ws-1", Role.ADMIN);

        assertEquals(HttpStatus.NO_CONTENT, controller.disableUser(targetId).getStatusCode());
        verify(userService).disableUser(targetId, adminId, "ws-1");
    }

    private User user(UUID id, String displayName) {
        return User.builder()
                .id(id)
                .email(displayName.toLowerCase().replace(' ', '.') + "@demo.local")
                .passwordHash("hash")
                .displayName(displayName)
                .role(Role.VAULT_MANAGER)
                .workspaceId("ws-1")
                .isDemo(false)
                .active(true)
                .systemLocked(false)
                .build();
    }
}
