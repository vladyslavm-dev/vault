package dev.vladyslavm.vault.repository;

import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.enums.AuditAction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AuditEntryRepository extends JpaRepository<AuditEntry, UUID> {

    List<AuditEntry> findByWorkspaceIdOrderByCreatedAtAsc(String workspaceId);

    List<AuditEntry> findByAssetIdAndWorkspaceIdOrderByCreatedAtAsc(UUID assetId, String workspaceId);

    List<AuditEntry> findByWorkspaceIdAndActionOrderByCreatedAtDescIdDesc(String workspaceId, AuditAction action);

    Optional<AuditEntry> findTopByAssetIdAndWorkspaceIdAndActionOrderByCreatedAtDescIdDesc(
            UUID assetId, String workspaceId, AuditAction action);

    // Fetch the latest entry for hash chain continuation
    Optional<AuditEntry> findTopByWorkspaceIdOrderByCreatedAtDesc(String workspaceId);

    Page<AuditEntry> findByWorkspaceId(String workspaceId, Pageable pageable);

    Page<AuditEntry> findByWorkspaceIdAndDescriptionContainingIgnoreCase(
            String workspaceId, String description, Pageable pageable);

    // Count entries created after a given timestamp (for page position calculation)
    long countByWorkspaceIdAndCreatedAtGreaterThan(String workspaceId, java.time.Instant createdAt);

    void deleteByWorkspaceId(String workspaceId);
}
