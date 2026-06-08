package dev.vladyslavm.vault.repository;

import dev.vladyslavm.vault.model.ApprovalRequest;
import dev.vladyslavm.vault.model.enums.ApprovalStatus;
import dev.vladyslavm.vault.model.enums.ApprovalType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, UUID> {

    List<ApprovalRequest> findByWorkspaceId(String workspaceId);

    List<ApprovalRequest> findByWorkspaceIdAndStatus(String workspaceId, ApprovalStatus status);

    Optional<ApprovalRequest> findByIdAndWorkspaceId(UUID id, String workspaceId);

    boolean existsByIdempotencyKeyAndWorkspaceId(String idempotencyKey, String workspaceId);

    boolean existsByAssetIdAndWorkspaceIdAndTypeAndStatus(
            UUID assetId, String workspaceId, ApprovalType type, ApprovalStatus status);

    void deleteByWorkspaceId(String workspaceId);
}
