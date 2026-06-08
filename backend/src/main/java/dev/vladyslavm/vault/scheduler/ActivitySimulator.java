package dev.vladyslavm.vault.scheduler;

import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.CustodyTransfer;
import dev.vladyslavm.vault.model.SimulationTransferState;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.ApprovalStatus;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.model.enums.TransferStatus;
import dev.vladyslavm.vault.repository.ApprovalRequestRepository;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import dev.vladyslavm.vault.repository.SimulationTransferStateRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.ApprovalService;
import dev.vladyslavm.vault.service.CustodyService;
import dev.vladyslavm.vault.service.WorkspaceLifecycleService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

@Component
@Profile("!test")
@ConditionalOnProperty(prefix = "vault.demo-activity", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class ActivitySimulator {

    private static final Logger log = LoggerFactory.getLogger(ActivitySimulator.class);

    private final UserRepository userRepository;
    private final AssetRepository assetRepository;
    private final CustodyTransferRepository custodyTransferRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final SimulationTransferStateRepository simulationTransferStateRepository;
    private final ApprovalService approvalService;
    private final CustodyService custodyService;
    private final WorkspaceLifecycleService workspaceLifecycleService;

    private final Random random = new Random();

    @Scheduled(fixedRate = 45_000)
    public void simulateActivity() {
        try {
            Instant now = Instant.now();
            List<String> activeWorkspaces = findActiveDemoWorkspaces(now);
            if (activeWorkspaces.isEmpty()) {
                log.debug("Simulator: no active demo workspaces");
                return;
            }

            String workspaceId = activeWorkspaces.get(random.nextInt(activeWorkspaces.size()));

            var existing = simulationTransferStateRepository.findById(workspaceId);
            SimulationTransferState state = existing.orElseGet(() -> SimulationTransferState.builder()
                    .workspaceId(workspaceId)
                    .build());
            boolean stateChanged = existing.isEmpty();

            stateChanged |= runTransferCycle(workspaceId, state, now);
            simulateDisposalRequest(workspaceId);

            if (stateChanged) {
                simulationTransferStateRepository.save(state);
            }
        } catch (Exception e) {
            log.debug("Activity simulation skipped: {}", e.getMessage());
        }
    }

    private List<String> findActiveDemoWorkspaces(Instant now) {
        return workspaceLifecycleService.findActiveDemoWorkspaceIds(now);
    }

    private boolean runTransferCycle(String workspaceId, SimulationTransferState state, Instant now) {
        List<User> activeCustodians = userRepository.findByWorkspaceIdAndRoleAndActiveTrue(workspaceId, Role.CUSTODIAN);
        if (activeCustodians.size() < 2) return false;

        List<User> ordered = activeCustodians.stream()
                .sorted((left, right) -> left.getDisplayName().compareToIgnoreCase(right.getDisplayName()))
                .toList();
        User sender = ordered.get(0);
        User target = ordered.get(1);
        if (target == null) return false;

        long pendingForTarget = custodyTransferRepository
                .countByWorkspaceIdAndToCustodianIdAndStatus(workspaceId, target.getId(), TransferStatus.PENDING);

        if (!state.isActiveCycle()) {
            if (state.getRejectStreak() == 1
                    && state.getNextEmitAt() != null
                    && !now.isBefore(state.getNextEmitAt())
                    && pendingForTarget == 0) {
                int emitted = emitPendingTransfers(workspaceId, sender, target, 1);
                if (emitted > 0) {
                    state.setActiveCycle(true);
                    state.setPendingGeneratedCount(emitted);
                    state.setLastEventAt(now);
                    state.setNextEmitAt(null);
                    return true;
                }
                return false;
            }

            if (state.getRejectStreak() >= 2 || pendingForTarget > 0) {
                return false;
            }

            int requested = random.nextInt(3) + 3; // 3..5
            int emitted = emitPendingTransfers(workspaceId, sender, target, requested);
            if (emitted > 0) {
                state.setActiveCycle(true);
                state.setPendingGeneratedCount(emitted);
                state.setRejectStreak(0);
                state.setLastEventAt(now);
                state.setNextEmitAt(null);
                return true;
            }
            return false;
        }

        Instant cycleStart = state.getLastEventAt() != null ? state.getLastEventAt() : now.minus(1, ChronoUnit.DAYS);
        List<CustodyTransfer> cycleTransfers = custodyTransferRepository
                .findByWorkspaceIdAndFromCustodianIdAndToCustodianId(workspaceId, sender.getId(), target.getId())
                .stream()
                .filter(t -> !t.getCreatedAt().isBefore(cycleStart))
                .toList();

        if (cycleTransfers.isEmpty()) return false;

        boolean approved = cycleTransfers.stream().anyMatch(t -> t.getStatus() == TransferStatus.APPROVED);
        if (approved) {
            resetTransferCycle(state, now);
            return true;
        }

        long pending = cycleTransfers.stream().filter(t -> t.getStatus() == TransferStatus.PENDING).count();
        if (pending > 0) return false;

        long rejected = cycleTransfers.stream().filter(t -> t.getStatus() == TransferStatus.REJECTED).count();
        int expected = Math.max(1, state.getPendingGeneratedCount());
        if (rejected < expected) return false;

        state.setActiveCycle(false);
        state.setPendingGeneratedCount(0);
        state.setLastEventAt(now);

        if (state.getRejectStreak() == 0) {
            state.setRejectStreak(1);
            state.setNextEmitAt(now.plus(random.nextInt(41) + 20, ChronoUnit.MINUTES));
        } else {
            state.setRejectStreak(2);
            state.setNextEmitAt(null);
        }
        return true;
    }

    private int emitPendingTransfers(String workspaceId, User sender, User target, int desiredCount) {
        List<Asset> senderAssets = assetRepository.findByCustodianIdAndWorkspaceId(sender.getId(), workspaceId)
                .stream()
                .filter(a -> a.getStatus() == AssetStatus.ACTIVE)
                .toList();

        if (senderAssets.isEmpty()) return 0;

        List<Asset> mutable = new ArrayList<>(senderAssets);
        Collections.shuffle(mutable);

        int emitted = 0;
        for (Asset asset : mutable) {
            if (emitted >= desiredCount) break;
            try {
                custodyService.initiateTransfer(
                        asset.getId(),
                        target.getId(),
                        "Simulated handover",
                        sender.getId(),
                        workspaceId);
                emitted++;
            } catch (Exception e) {
                log.debug("Simulator transfer skipped: {}", e.getMessage());
            }
        }
        return emitted;
    }

    private void resetTransferCycle(SimulationTransferState state, Instant now) {
        state.setActiveCycle(false);
        state.setPendingGeneratedCount(0);
        state.setRejectStreak(0);
        state.setNextEmitAt(null);
        state.setLastEventAt(now);
    }

    private void simulateDisposalRequest(String workspaceId) {
        List<Asset> reported = assetRepository.findByWorkspaceIdAndStatus(workspaceId, AssetStatus.ISSUE_REPORTED);
        List<User> managers = userRepository.findByWorkspaceIdAndRoleAndActiveTrue(workspaceId, Role.VAULT_MANAGER);
        if (reported.isEmpty() || managers.isEmpty()) return;

        long pendingDisposal = approvalRequestRepository.findByWorkspaceIdAndStatus(workspaceId, ApprovalStatus.PENDING)
                .stream()
                .filter(r -> r.getType() == dev.vladyslavm.vault.model.enums.ApprovalType.DISPOSAL)
                .count();
        if (pendingDisposal >= 2) return;
        if (random.nextInt(10) > 3) return; // 40% chance

        Asset asset = reported.get(random.nextInt(reported.size()));
        User manager = managers.getFirst();
        String[] reasons = {
                "End of lifecycle", "Irreparable damage", "Regulatory requirement", "Counterfeit confirmed"
        };

        try {
            approvalService.requestDisposalForIssue(
                    asset.getId(),
                    reasons[random.nextInt(reasons.length)],
                    manager.getId(),
                    workspaceId);
            log.debug("Simulator: disposal request in {}", workspaceId.substring(0, 8));
        } catch (Exception e) {
            log.debug("Simulator disposal skipped: {}", e.getMessage());
        }
    }
}
