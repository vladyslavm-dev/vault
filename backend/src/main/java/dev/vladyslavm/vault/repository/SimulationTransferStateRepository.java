package dev.vladyslavm.vault.repository;

import dev.vladyslavm.vault.model.SimulationTransferState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SimulationTransferStateRepository extends JpaRepository<SimulationTransferState, String> {

    void deleteByWorkspaceId(String workspaceId);
}
