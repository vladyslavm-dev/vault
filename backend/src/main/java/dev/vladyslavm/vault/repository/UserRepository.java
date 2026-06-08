package dev.vladyslavm.vault.repository;

import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmailAndWorkspaceId(String email, String workspaceId);

    // Case-insensitive lookup for nickname/password login across both seeded and admin-created users.
    List<User> findByDisplayNameIgnoreCase(String displayName);

    Optional<User> findByIdAndWorkspaceId(UUID id, String workspaceId);

    List<User> findByWorkspaceId(String workspaceId);

    List<User> findByWorkspaceIdAndActiveTrue(String workspaceId);

    List<User> findByWorkspaceIdAndRole(String workspaceId, Role role);

    List<User> findByWorkspaceIdAndRoleAndActiveTrue(String workspaceId, Role role);

    Optional<User> findByDisplayNameIgnoreCaseAndWorkspaceId(String displayName, String workspaceId);

    List<User> findByWorkspaceIdAndRoleAndIsDemoTrue(String workspaceId, Role role);

    boolean existsByEmailAndWorkspaceId(String email, String workspaceId);

    void deleteByWorkspaceId(String workspaceId);

    long countByWorkspaceId(String workspaceId);
}
