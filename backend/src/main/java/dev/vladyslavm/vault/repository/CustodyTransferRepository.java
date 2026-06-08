package dev.vladyslavm.vault.repository;

import dev.vladyslavm.vault.model.CustodyTransfer;
import dev.vladyslavm.vault.model.enums.TransferStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CustodyTransferRepository extends JpaRepository<CustodyTransfer, UUID> {

    List<CustodyTransfer> findByWorkspaceId(String workspaceId);

    List<CustodyTransfer> findByWorkspaceIdAndFromCustodianIdOrWorkspaceIdAndToCustodianId(
            String workspaceIdFrom,
            UUID fromCustodianId,
            String workspaceIdTo,
            UUID toCustodianId);

    List<CustodyTransfer> findByWorkspaceIdAndFromCustodianIdAndToCustodianId(
            String workspaceId,
            UUID fromCustodianId,
            UUID toCustodianId);

    List<CustodyTransfer> findByWorkspaceIdAndStatus(String workspaceId, TransferStatus status);

    long countByWorkspaceIdAndStatus(String workspaceId, TransferStatus status);

    long countByWorkspaceIdAndToCustodianIdAndStatus(String workspaceId, UUID toCustodianId, TransferStatus status);

    Optional<CustodyTransfer> findByIdAndWorkspaceId(UUID id, String workspaceId);

    List<CustodyTransfer> findByToCustodianIdAndWorkspaceIdAndStatus(
            UUID toCustodianId, String workspaceId, TransferStatus status);

    void deleteByWorkspaceId(String workspaceId);
}
