package dev.vladyslavm.vault.integration;

import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.WorkspaceRepository;
import dev.vladyslavm.vault.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AuthServiceIntegrationTest extends IntegrationTestBase {

    @Autowired AuthService authService;
    @Autowired WorkspaceRepository workspaceRepository;

    @Test
    @DisplayName("Demo workspace reuse keeps the same expiry for same-role and role-switch logins")
    void demoWorkspaceReuse_keepsStableExpiry() {
        long workspaceCountBefore = workspaceRepository.count();

        AuthService.LoginResult first = authService.demoLogin(Role.ADMIN, null, null);
        var firstProfile = authService.toAuthResponse(first.user());
        String workspaceId = firstProfile.workspaceId();

        assertEquals(workspaceCountBefore + 1, workspaceRepository.count());

        authService.logout(first.user().getId());

        AuthService.LoginResult sameRole = authService.demoLogin(Role.ADMIN, workspaceId, null);
        var sameRoleProfile = authService.toAuthResponse(sameRole.user());

        assertEquals(firstProfile.workspaceExpiresAt(), sameRoleProfile.workspaceExpiresAt());
        assertEquals(workspaceId, sameRoleProfile.workspaceId());
        assertEquals(workspaceCountBefore + 1, workspaceRepository.count());

        authService.logout(sameRole.user().getId());

        AuthService.LoginResult differentRole = authService.demoLogin(Role.VAULT_MANAGER, workspaceId, null);
        var differentRoleProfile = authService.toAuthResponse(differentRole.user());

        assertEquals(firstProfile.workspaceExpiresAt(), differentRoleProfile.workspaceExpiresAt());
        assertEquals(workspaceId, differentRoleProfile.workspaceId());
        assertEquals(workspaceCountBefore + 1, workspaceRepository.count());
    }
}
