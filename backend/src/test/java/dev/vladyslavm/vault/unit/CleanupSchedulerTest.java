package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.Workspace;
import dev.vladyslavm.vault.repository.ApprovalRequestRepository;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import dev.vladyslavm.vault.repository.NotificationRepository;
import dev.vladyslavm.vault.repository.RefreshTokenRepository;
import dev.vladyslavm.vault.repository.SimulationTransferStateRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.repository.WorkspaceRepository;
import dev.vladyslavm.vault.scheduler.CleanupScheduler;
import dev.vladyslavm.vault.service.WorkspaceLifecycleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CleanupSchedulerTest {

    @Mock UserRepository userRepository;
    @Mock AssetRepository assetRepository;
    @Mock AuditEntryRepository auditEntryRepository;
    @Mock CustodyTransferRepository custodyTransferRepository;
    @Mock ApprovalRequestRepository approvalRequestRepository;
    @Mock NotificationRepository notificationRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock SimulationTransferStateRepository simulationTransferStateRepository;
    @Mock WorkspaceRepository workspaceRepository;
    @Mock PlatformTransactionManager txManager;

    private CleanupScheduler cleanupScheduler;

    @BeforeEach
    void setUp() {
        cleanupScheduler = new CleanupScheduler(
                userRepository,
                assetRepository,
                auditEntryRepository,
                custodyTransferRepository,
                approvalRequestRepository,
                notificationRepository,
                refreshTokenRepository,
                simulationTransferStateRepository,
                workspaceRepository,
                new WorkspaceLifecycleService(workspaceRepository),
                txManager
        );
    }

    @Test
    void cleanupExpiredWorkspaces_deletesOnlyStaleNonTemplateWorkspace() {
        Instant now = Instant.now();
        when(workspaceRepository.findByIsDemoTrue()).thenReturn(List.of(
                demoWorkspace("stale-ws", now.minus(25, ChronoUnit.HOURS)),
                demoWorkspace("fresh-ws", now.minus(23, ChronoUnit.HOURS).minus(59, ChronoUnit.MINUTES))
        ));
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        cleanupScheduler.cleanupExpiredWorkspaces();

        verify(notificationRepository).deleteByWorkspaceId("stale-ws");
        verify(refreshTokenRepository).deleteByWorkspaceId("stale-ws");
        verify(simulationTransferStateRepository).deleteByWorkspaceId("stale-ws");
        verify(custodyTransferRepository).deleteByWorkspaceId("stale-ws");
        verify(approvalRequestRepository).deleteByWorkspaceId("stale-ws");
        verify(auditEntryRepository).deleteByWorkspaceId("stale-ws");
        verify(assetRepository).deleteByWorkspaceId("stale-ws");
        verify(userRepository).deleteByWorkspaceId("stale-ws");
        verify(workspaceRepository).deleteById("stale-ws");
        verify(txManager).commit(any());

        verify(notificationRepository, never()).deleteByWorkspaceId("fresh-ws");
        verify(workspaceRepository, never()).deleteById("fresh-ws");
    }

    @Test
    void cleanupExpiredWorkspaces_rollsBackWorkspaceWhenDeleteFails() {
        Instant now = Instant.now();
        when(workspaceRepository.findByIsDemoTrue()).thenReturn(List.of(
                demoWorkspace("stale-ws", now.minus(30, ChronoUnit.HOURS))
        ));
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        doThrow(new RuntimeException("boom")).when(notificationRepository).deleteByWorkspaceId("stale-ws");

        assertDoesNotThrow(() -> cleanupScheduler.cleanupExpiredWorkspaces());

        verify(txManager).rollback(any());
        verify(userRepository, never()).deleteByWorkspaceId("stale-ws");
        verify(workspaceRepository, never()).deleteById("stale-ws");
    }

    private Workspace demoWorkspace(String workspaceId, Instant createdAt) {
        return Workspace.builder()
                .id(workspaceId)
                .isDemo(true)
                .createdAt(createdAt)
                .build();
    }
}
