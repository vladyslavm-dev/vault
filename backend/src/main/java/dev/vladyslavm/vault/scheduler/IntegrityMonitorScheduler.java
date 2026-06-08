package dev.vladyslavm.vault.scheduler;

import dev.vladyslavm.vault.service.IntegrityAlertService;
import dev.vladyslavm.vault.service.WorkspaceLifecycleService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

@Component
@Profile("!test")
@RequiredArgsConstructor
public class IntegrityMonitorScheduler {

    private static final Logger log = LoggerFactory.getLogger(IntegrityMonitorScheduler.class);

    private final IntegrityAlertService integrityAlertService;
    private final WorkspaceLifecycleService workspaceLifecycleService;

    @Scheduled(fixedRate = 60_000, initialDelay = 20_000)
    public void monitorIntegrity() {
        try {
            List<String> workspaces = findActiveDemoWorkspaces(Instant.now());
            for (String workspaceId : workspaces) {
                integrityAlertService.emitForWorkspace(workspaceId);
            }
        } catch (Exception e) {
            log.debug("Integrity monitor skipped: {}", e.getMessage());
        }
    }

    private List<String> findActiveDemoWorkspaces(Instant now) {
        return workspaceLifecycleService.findActiveDemoWorkspaceIds(now);
    }
}
