package dev.vladyslavm.vault.repository;

import dev.vladyslavm.vault.model.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface WorkspaceRepository extends JpaRepository<Workspace, String> {

    List<Workspace> findByIsDemoTrue();
}
