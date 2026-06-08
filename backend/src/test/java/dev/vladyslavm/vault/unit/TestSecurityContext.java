package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.enums.Role;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

final class TestSecurityContext {

    private TestSecurityContext() {}

    static void setUser(UUID userId, String workspaceId, Role... roles) {
        List<SimpleGrantedAuthority> authorities = Arrays.stream(roles)
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                .toList();

        var authentication = new UsernamePasswordAuthenticationToken(
                userId.toString(),
                null,
                authorities
        );
        authentication.setDetails(workspaceId);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    static void clear() {
        SecurityContextHolder.clearContext();
    }
}
