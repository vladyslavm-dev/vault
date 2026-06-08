package dev.vladyslavm.vault.scheduler;

import dev.vladyslavm.vault.repository.ApprovalRequestRepository;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.CustodyTransferRepository;
import dev.vladyslavm.vault.repository.NotificationRepository;
import dev.vladyslavm.vault.repository.RefreshTokenRepository;
import dev.vladyslavm.vault.repository.SimulationTransferStateRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.repository.WorkspaceRepository;
import dev.vladyslavm.vault.service.WorkspaceLifecycleService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.util.List;

@Component
@Profile("!test")
@RequiredArgsConstructor
public class CleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(CleanupScheduler.class);
    private static final String TEMPLATE_WS = "TEMPLATE";
    private static final long INTERVAL_HOURS = 6;

    private final UserRepository userRepository;
    private final AssetRepository assetRepository;
    private final AuditEntryRepository auditEntryRepository;
    private final CustodyTransferRepository custodyTransferRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final NotificationRepository notificationRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final SimulationTransferStateRepository simulationTransferStateRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceLifecycleService workspaceLifecycleService;
    private final PlatformTransactionManager txManager;

    @PostConstruct
    void onStartup() {
        log.info("Cleanup scheduler registered: runs every {}h, cleans workspaces older than 24h", INTERVAL_HOURS);
    }

    @Scheduled(fixedRate = INTERVAL_HOURS * 60 * 60 * 1000)
    public void cleanupExpiredWorkspaces() {
        List<String> staleWorkspaces = workspaceLifecycleService.findExpiredDemoWorkspaceIds(Instant.now()).stream()
                .filter(ws -> !TEMPLATE_WS.equals(ws))
                .toList();

        if (staleWorkspaces.isEmpty()) {
            log.info("Cleanup heartbeat: nothing to clean");
            return;
        }

        int cleaned = 0;
        for (String ws : staleWorkspaces) {
            if (cleanWorkspace(ws)) cleaned++;
        }

        log.info("Cleanup complete: cleaned {}/{} stale workspaces", cleaned, staleWorkspaces.size());
    }

    // One workspace per transaction keeps a single FK failure from aborting the whole run.
    private boolean cleanWorkspace(String ws) {
        var tt = new TransactionTemplate(txManager);
        try {
            tt.executeWithoutResult(status -> {
                // Delete leaf tables before parents.
                notificationRepository.deleteByWorkspaceId(ws);
                refreshTokenRepository.deleteByWorkspaceId(ws);
                simulationTransferStateRepository.deleteByWorkspaceId(ws);
                custodyTransferRepository.deleteByWorkspaceId(ws);
                approvalRequestRepository.deleteByWorkspaceId(ws);
                auditEntryRepository.deleteByWorkspaceId(ws);
                assetRepository.deleteByWorkspaceId(ws);
                userRepository.deleteByWorkspaceId(ws);
                workspaceRepository.deleteById(ws);
            });
            log.info("Cleaned workspace {}", ws.substring(0, 8));
            return true;
        } catch (Exception e) {
            log.warn("Failed to clean workspace {}: {}", ws.substring(0, 8), e.getMessage());
            return false;
        }
    }
}
