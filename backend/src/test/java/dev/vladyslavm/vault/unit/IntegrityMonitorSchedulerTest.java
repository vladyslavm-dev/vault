package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.Workspace;
import dev.vladyslavm.vault.repository.WorkspaceRepository;
import dev.vladyslavm.vault.scheduler.IntegrityMonitorScheduler;
import dev.vladyslavm.vault.service.IntegrityAlertService;
import dev.vladyslavm.vault.service.WorkspaceLifecycleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IntegrityMonitorSchedulerTest {

    @Mock WorkspaceRepository workspaceRepository;
    @Mock IntegrityAlertService integrityAlertService;

    private IntegrityMonitorScheduler integrityMonitorScheduler;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        integrityMonitorScheduler = new IntegrityMonitorScheduler(
                integrityAlertService,
                new WorkspaceLifecycleService(workspaceRepository)
        );
    }

    @Test
    void monitorIntegrity_emitsAlertsOnlyForRecentlyActiveDemoWorkspaces() {
        Instant now = Instant.now();
        when(workspaceRepository.findByIsDemoTrue()).thenReturn(List.of(
                demoWorkspace("active-ws", now.minus(2, ChronoUnit.HOURS)),
                demoWorkspace("stale-ws", now.minus(2, ChronoUnit.DAYS))
        ));

        integrityMonitorScheduler.monitorIntegrity();

        verify(integrityAlertService).emitForWorkspace("active-ws");
        verify(integrityAlertService, never()).emitForWorkspace("stale-ws");
    }

    @Test
    void monitorIntegrity_ignoresRepositoryExceptions() {
        when(workspaceRepository.findByIsDemoTrue()).thenThrow(new RuntimeException("db offline"));

        assertDoesNotThrow(() -> integrityMonitorScheduler.monitorIntegrity());

        verifyNoInteractions(integrityAlertService);
    }

    private Workspace demoWorkspace(String workspaceId, Instant createdAt) {
        return Workspace.builder()
                .id(workspaceId)
                .isDemo(true)
                .createdAt(createdAt)
                .build();
    }
}
