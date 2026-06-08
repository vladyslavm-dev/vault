package dev.vladyslavm.vault.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "simulation_transfer_state")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SimulationTransferState {

    @Id
    @Column(name = "workspace_id", nullable = false, length = 36)
    private String workspaceId;

    @Column(name = "active_cycle", nullable = false)
    @Builder.Default
    private boolean activeCycle = false;

    @Column(name = "pending_generated_count", nullable = false)
    @Builder.Default
    private int pendingGeneratedCount = 0;

    @Column(name = "reject_streak", nullable = false)
    @Builder.Default
    private int rejectStreak = 0;

    @Column(name = "next_emit_at")
    private Instant nextEmitAt;

    @Column(name = "last_event_at", nullable = false)
    private Instant lastEventAt;

    @Column(name = "last_vm_reminder_at")
    private Instant lastVmReminderAt;

    @Column(name = "last_vm_actionable_count", nullable = false)
    @Builder.Default
    private int lastVmActionableCount = 0;

    @Column(name = "last_auditor_reminder_at")
    private Instant lastAuditorReminderAt;

    @Column(name = "last_auditor_actionable_count", nullable = false)
    @Builder.Default
    private int lastAuditorActionableCount = 0;

    @Column(name = "last_custodian_reminder_at")
    private Instant lastCustodianReminderAt;

    @Column(name = "last_custodian_actionable_count", nullable = false)
    @Builder.Default
    private int lastCustodianActionableCount = 0;

    @PrePersist
    void onCreate() {
        if (lastEventAt == null) {
            lastEventAt = Instant.now();
        }
    }
}
