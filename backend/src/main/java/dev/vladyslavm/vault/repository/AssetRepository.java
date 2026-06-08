package dev.vladyslavm.vault.repository;

import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.enums.AssetCategory;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AssetRepository extends JpaRepository<Asset, UUID> {

    Page<Asset> findByWorkspaceId(String workspaceId, Pageable pageable);

    Page<Asset> findByWorkspaceIdAndStatus(String workspaceId, AssetStatus status, Pageable pageable);

    Page<Asset> findByWorkspaceIdAndCategory(String workspaceId, AssetCategory category, Pageable pageable);

    Page<Asset> findByWorkspaceIdAndStatusAndCategory(String workspaceId, AssetStatus status, AssetCategory category, Pageable pageable);

    Optional<Asset> findByIdAndWorkspaceId(UUID id, String workspaceId);

    List<Asset> findByWorkspaceIdAndStatus(String workspaceId, AssetStatus status);

    List<Asset> findByWorkspaceIdAndStatusIn(String workspaceId, List<AssetStatus> statuses);

    List<Asset> findByCustodianIdAndWorkspaceId(UUID custodianId, String workspaceId);

    Page<Asset> findByWorkspaceIdAndCustodianId(String workspaceId, UUID custodianId, Pageable pageable);

    Page<Asset> findByWorkspaceIdAndCustodianIdAndStatus(String workspaceId, UUID custodianId, AssetStatus status, Pageable pageable);

    Page<Asset> findByWorkspaceIdAndCustodianIdAndCategory(String workspaceId, UUID custodianId, AssetCategory category, Pageable pageable);

    Page<Asset> findByWorkspaceIdAndCustodianIdAndStatusAndCategory(String workspaceId, UUID custodianId, AssetStatus status, AssetCategory category, Pageable pageable);

    boolean existsByWorkspaceIdAndNameIgnoreCase(String workspaceId, String name);

    boolean existsByWorkspaceIdAndReferenceId(String workspaceId, String referenceId);

    long countByWorkspaceId(String workspaceId);

    void deleteByWorkspaceId(String workspaceId);
}
