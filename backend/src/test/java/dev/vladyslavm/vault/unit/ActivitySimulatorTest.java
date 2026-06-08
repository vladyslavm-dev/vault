package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.SimulationTransferState;
import dev.vladyslavm.vault.model.Workspace;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.ApprovalRequestRepository;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import dev.vladyslavm.vault.repository.SimulationTransferStateRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.repository.WorkspaceRepository;
import dev.vladyslavm.vault.scheduler.ActivitySimulator;
import dev.vladyslavm.vault.service.ApprovalService;
import dev.vladyslavm.vault.service.CustodyService;
import dev.vladyslavm.vault.service.WorkspaceLifecycleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ActivitySimulatorTest {

    @Mock UserRepository userRepository;
    @Mock AssetRepository assetRepository;
    @Mock CustodyTransferRepository custodyTransferRepository;
    @Mock ApprovalRequestRepository approvalRequestRepository;
    @Mock SimulationTransferStateRepository simulationTransferStateRepository;
    @Mock ApprovalService approvalService;
    @Mock CustodyService custodyService;
    @Mock WorkspaceRepository workspaceRepository;

    private ActivitySimulator activitySimulator;

    @BeforeEach
    void setUp() {
        activitySimulator = new ActivitySimulator(
                userRepository,
                assetRepository,
                custodyTransferRepository,
                approvalRequestRepository,
                simulationTransferStateRepository,
                approvalService,
                custodyService,
                new WorkspaceLifecycleService(workspaceRepository)
        );
    }

    @Test
    void simulateActivity_usesWorkspaceCreationTimeToSelectFreshWorkspace() {
        Instant now = Instant.now();
        when(workspaceRepository.findByIsDemoTrue()).thenReturn(List.of(
                demoWorkspace("fresh-ws", now.minus(2, ChronoUnit.HOURS)),
                demoWorkspace("stale-ws", now.minus(2, ChronoUnit.DAYS))
        ));
        when(simulationTransferStateRepository.findById("fresh-ws")).thenReturn(Optional.empty());
        when(userRepository.findByWorkspaceIdAndRoleAndActiveTrue("fresh-ws", Role.CUSTODIAN)).thenReturn(List.of());
        when(assetRepository.findByWorkspaceIdAndStatus("fresh-ws", AssetStatus.ISSUE_REPORTED)).thenReturn(List.of());
        when(userRepository.findByWorkspaceIdAndRoleAndActiveTrue("fresh-ws", Role.VAULT_MANAGER)).thenReturn(List.of());

        activitySimulator.simulateActivity();

        verify(simulationTransferStateRepository).findById("fresh-ws");
        verify(userRepository).findByWorkspaceIdAndRoleAndActiveTrue("fresh-ws", Role.CUSTODIAN);
        verify(userRepository, never()).findByWorkspaceIdAndRoleAndActiveTrue("stale-ws", Role.CUSTODIAN);
        verify(assetRepository, never()).findByWorkspaceIdAndStatus("stale-ws", AssetStatus.ISSUE_REPORTED);
        verify(simulationTransferStateRepository).save(any(SimulationTransferState.class));
    }

    private Workspace demoWorkspace(String id, Instant createdAt) {
        return Workspace.builder()
                .id(id)
                .isDemo(true)
                .createdAt(createdAt)
                .build();
    }
}
