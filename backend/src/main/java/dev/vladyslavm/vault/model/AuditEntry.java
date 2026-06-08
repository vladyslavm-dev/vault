package dev.vladyslavm.vault.model;

import dev.vladyslavm.vault.model.enums.AuditAction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

// Append-only audit log. Rows must never be updated or deleted in application code.
// Each entry's hash chains to the previous entry for tamper detection.
@Entity
@Table(
    name = "audit_entries",
    indexes = {
        @Index(name = "idx_audit_workspace", columnList = "workspace_id"),
        @Index(name = "idx_audit_workspace_created", columnList = "workspace_id, created_at"),
        @Index(name = "idx_audit_asset", columnList = "asset_id, workspace_id")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID assetId;

    @Column(nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private AuditAction action;

    @Column(columnDefinition = "TEXT")
    private String description;

    // SHA-256(assetId + userId + createdAt + action + previousHash)
    @Column(nullable = false, length = 64)
    private String hash;

    // Hash of the previous entry in this workspace. First entry uses "GENESIS".
    @Column(nullable = false, length = 64)
    private String previousHash;

    @Column(nullable = false, length = 36)
    private String workspaceId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        // Only set if not already provided (AuditService sets it explicitly for hash consistency)
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
