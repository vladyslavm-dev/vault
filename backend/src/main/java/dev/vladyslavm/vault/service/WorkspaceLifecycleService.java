package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.model.Workspace;
import dev.vladyslavm.vault.repository.WorkspaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WorkspaceLifecycleService {

    private static final long WORKSPACE_TTL_HOURS = 24;

    private final WorkspaceRepository workspaceRepository;

    @Transactional
    public Workspace createDemoWorkspace(String workspaceId) {
        return workspaceRepository.save(Workspace.builder()
                .id(workspaceId)
                .isDemo(true)
                .build());
    }

    @Transactional(readOnly = true)
    public boolean exists(String workspaceId) {
        return workspaceRepository.existsById(workspaceId);
    }

    @Transactional(readOnly = true)
    public Instant resolveWorkspaceExpiresAt(String workspaceId) {
        Workspace workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new IllegalStateException("Workspace not found: " + workspaceId));
        return expiresAt(workspace);
    }

    @Transactional(readOnly = true)
    public List<String> findExpiredDemoWorkspaceIds(Instant now) {
        return workspaceRepository.findByIsDemoTrue().stream()
                .filter(workspace -> !expiresAt(workspace).isAfter(now))
                .map(Workspace::getId)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<String> findActiveDemoWorkspaceIds(Instant now) {
        return workspaceRepository.findByIsDemoTrue().stream()
                .filter(workspace -> expiresAt(workspace).isAfter(now))
                .map(Workspace::getId)
                .toList();
    }

    private Instant expiresAt(Workspace workspace) {
        return workspace.getCreatedAt().plus(WORKSPACE_TTL_HOURS, ChronoUnit.HOURS);
    }
}
