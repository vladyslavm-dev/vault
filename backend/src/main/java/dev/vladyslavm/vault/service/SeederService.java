package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.dto.asset.CreateAssetRequest;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AssetStatus;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class SeederService {

    private static final Logger log = LoggerFactory.getLogger(SeederService.class);
    private static final String DEMO_PASSWORD = "Demo123!";
    private static final String TEMPLATE_WS = "TEMPLATE";
    private static final int CLONED_ASSET_COUNT = 20;
    private static final int UNASSIGNED_ASSET_COUNT = 2;
    private static final int DISABLED_CUSTODIAN_ASSET_COUNT = 1;
    private static final int FIRST_ACTIVE_CUSTODIAN_ASSET_COUNT = 9;
    private static final int SECOND_ACTIVE_CUSTODIAN_ASSET_COUNT = 8;
    private static final int FORWARD_TRANSFER_COUNT = 2;
    private static final int BACKWARD_TRANSFER_COUNT = 2;
    private static final int PENDING_DISPOSAL_COUNT_PER_CUSTODIAN = 1;
    private static final int ISSUE_REPORT_COUNT_PER_CUSTODIAN = 1;
    // Locked demo-domain presets mirrored in the frontend asset-options model; keep in sync intentionally.
    private static final String[] ISSUE_REASONS = {
            "Broken seal",
            "Physical damage",
            "Device fault",
            "Record mismatch"
    };
    private static final String[] DISPOSAL_REASONS = {
            "Failed inspection",
            "Damaged beyond repair",
            "Obsolete unit",
            "Retention expired"
    };
    private static final Set<AuditAction> SEED_AUDIT_ACTIONS = EnumSet.of(
            AuditAction.TRANSFER_INITIATED,
            AuditAction.ISSUE_REPORTED,
            AuditAction.DISPOSAL_REQUESTED
    );

    private final UserRepository userRepository;
    private final AssetRepository assetRepository;
    private final AuditEntryRepository auditEntryRepository;
    private final AuditService auditService;
    private final CustodyService custodyService;
    private final AssetService assetService;
    private final ApprovalService approvalService;
    private final IntegrityAlertService integrityAlertService;
    private final PasswordEncoder passwordEncoder;
    private final AssetReferenceIdService assetReferenceIdService;

    @Transactional
    public void seedWorkspace(String workspaceId, Role primaryRole) {
        String hashed = passwordEncoder.encode(DEMO_PASSWORD);
        String shortId = workspaceId.substring(0, 8);
        User admin = saveUser("admin_" + shortId + "@vault.demo", "Admin_" + shortId,
                Role.ADMIN, workspaceId, hashed);
        User manager = saveUser("manager_" + shortId + "@vault.demo", "Manager_" + shortId,
                Role.VAULT_MANAGER, workspaceId, hashed);
        User custodian1 = saveUser("custodian1_" + shortId + "@vault.demo", "Custodian 1_" + shortId,
                Role.CUSTODIAN, workspaceId, hashed);
        User custodian2 = saveUser("custodian2_" + shortId + "@vault.demo", "Custodian 2_" + shortId,
                Role.CUSTODIAN, workspaceId, hashed);
        User auditor = saveUser("auditor_" + shortId + "@vault.demo", "Auditor_" + shortId,
                Role.AUDITOR, workspaceId, hashed);

        User disabled = saveUser("former_" + shortId + "@vault.demo", "Former Employee",
                Role.CUSTODIAN, workspaceId, hashed);

        List<Asset> templates = assetRepository.findByWorkspaceIdAndStatus(TEMPLATE_WS, AssetStatus.ACTIVE);
        if (templates.size() < CLONED_ASSET_COUNT) {
            throw new IllegalStateException("Expected at least %d template assets but found %d"
                    .formatted(CLONED_ASSET_COUNT, templates.size()));
        }
        List<Asset> mutable = new ArrayList<>(templates);
        Collections.shuffle(mutable);
        List<Asset> selectedTemplates = mutable.subList(0, CLONED_ASSET_COUNT);

        SeedAuditClock auditClock = new SeedAuditClock(Instant.now());
        List<Asset> savedAssets = createSeededAssets(
                selectedTemplates,
                manager.getId(),
                workspaceId,
                custodian1.getId(),
                custodian2.getId(),
                disabled.getId(),
                auditClock
        );

        disabled.setActive(false);
        disabled.setSystemLocked(true);
        disabled.setLastLoginAt(disabled.getCreatedAt());
        userRepository.save(disabled);

        SeedPlan seedPlan = buildSeedPlan(savedAssets, custodian1.getId(), custodian2.getId());

        seedCustodyTransfers(seedPlan.forwardTransfers(), custodian1, custodian2, workspaceId, auditClock);
        seedCustodyTransfers(seedPlan.backwardTransfers(), custodian2, custodian1, workspaceId, auditClock);
        seedPendingDisposals(seedPlan.pendingDisposals(), manager, workspaceId, auditClock);
        seedIssueReports(seedPlan.issueReports(), workspaceId, auditClock);
        seedTamperedWorkflowEntry(workspaceId);

        integrityAlertService.emitForWorkspace(workspaceId);

        log.info("Seeded workspace {} for {} with users={}, assets={} and seeded workflow state",
                shortId, primaryRole, 6, savedAssets.size());
    }

    private SeedPlan buildSeedPlan(List<Asset> assets, UUID firstCustodianId, UUID secondCustodianId) {
        List<Asset> firstCustodianAssets = shuffledAssetsForCustodian(assets, firstCustodianId);
        List<Asset> secondCustodianAssets = shuffledAssetsForCustodian(assets, secondCustodianId);

        List<Asset> forwardTransfers = new ArrayList<>(firstCustodianAssets.subList(0, FORWARD_TRANSFER_COUNT));
        List<Asset> backwardTransfers = new ArrayList<>(secondCustodianAssets.subList(0, BACKWARD_TRANSFER_COUNT));

        Set<UUID> reservedAssetIds = new HashSet<>();
        forwardTransfers.forEach(asset -> reservedAssetIds.add(asset.getId()));
        backwardTransfers.forEach(asset -> reservedAssetIds.add(asset.getId()));

        List<Asset> remainingFirstCustodian = remainingAssets(firstCustodianAssets, reservedAssetIds);
        List<Asset> remainingSecondCustodian = remainingAssets(secondCustodianAssets, reservedAssetIds);

        List<Asset> pendingDisposals = new ArrayList<>();
        for (int i = 0; i < PENDING_DISPOSAL_COUNT_PER_CUSTODIAN; i++) {
            pendingDisposals.add(remainingFirstCustodian.removeFirst());
            pendingDisposals.add(remainingSecondCustodian.removeFirst());
        }
        pendingDisposals.forEach(asset -> reservedAssetIds.add(asset.getId()));

        List<Asset> issueReports = new ArrayList<>();
        for (int i = 0; i < ISSUE_REPORT_COUNT_PER_CUSTODIAN; i++) {
            issueReports.add(remainingFirstCustodian.removeFirst());
            issueReports.add(remainingSecondCustodian.removeFirst());
        }

        return new SeedPlan(forwardTransfers, backwardTransfers, pendingDisposals, issueReports);
    }

    private List<Asset> shuffledAssetsForCustodian(List<Asset> assets, UUID custodianId) {
        List<Asset> candidates = new ArrayList<>(assets.stream()
                .filter(asset -> custodianId.equals(asset.getCustodianId()))
                .toList());
        Collections.shuffle(candidates);
        return candidates;
    }

    private List<Asset> remainingAssets(List<Asset> assets, Set<UUID> reservedAssetIds) {
        return new ArrayList<>(assets.stream()
                .filter(asset -> !reservedAssetIds.contains(asset.getId()))
                .toList());
    }

    private List<Asset> createSeededAssets(List<Asset> templates, UUID managerId, String workspaceId,
                                           UUID firstCustodianId, UUID secondCustodianId,
                                           UUID disabledCustodianId, SeedAuditClock auditClock) {
        List<Asset> savedAssets = new ArrayList<>();
        for (int i = 0; i < templates.size(); i++) {
            Asset template = templates.get(i);
            UUID initialCustodianId = seedCustodianForIndex(i, firstCustodianId, secondCustodianId, disabledCustodianId);
            Asset saved = assetService.createForSeeding(
                    new CreateAssetRequest(
                            template.getName(),
                            template.getDescription(),
                            template.getCategory().name(),
                            template.getEstimatedValue(),
                            template.getHomeLocation(),
                            null
                    ),
                    managerId,
                    workspaceId,
                    auditClock.next()
            );
            if (initialCustodianId != null) {
                saved = assetService.assignForSeeding(
                        saved.getId(),
                        initialCustodianId,
                        managerId,
                        workspaceId,
                        auditClock.next()
                );
            }
            savedAssets.add(saved);
        }
        return savedAssets;
    }

    private UUID seedCustodianForIndex(int index, UUID firstCustodianId, UUID secondCustodianId,
                                       UUID disabledCustodianId) {
        if (index < FIRST_ACTIVE_CUSTODIAN_ASSET_COUNT) {
            return firstCustodianId;
        }
        if (index < FIRST_ACTIVE_CUSTODIAN_ASSET_COUNT + SECOND_ACTIVE_CUSTODIAN_ASSET_COUNT) {
            return secondCustodianId;
        }
        if (index < FIRST_ACTIVE_CUSTODIAN_ASSET_COUNT + SECOND_ACTIVE_CUSTODIAN_ASSET_COUNT + DISABLED_CUSTODIAN_ASSET_COUNT) {
            return disabledCustodianId;
        }
        return null;
    }

    private void seedCustodyTransfers(List<Asset> assets, User from, User to, String workspaceId, SeedAuditClock auditClock) {
        for (Asset asset : assets) {
            try {
                custodyService.initiateTransferForSeeding(
                        asset.getId(),
                        to.getId(),
                        "Routine handoff",
                        from.getId(),
                        workspaceId,
                        auditClock.next()
                );
            } catch (Exception e) {
                log.debug("Seed transfer skipped: {}", e.getMessage());
            }
        }
    }

    private void seedIssueReports(List<Asset> assets, String workspaceId, SeedAuditClock auditClock) {
        for (Asset asset : assets) {
            try {
                String reason = ISSUE_REASONS[ThreadLocalRandom.current().nextInt(ISSUE_REASONS.length)];
                assetService.reportIssueForSeedingWithNotifications(
                        asset.getId(),
                        reason,
                        asset.getCustodianId(),
                        workspaceId,
                        auditClock.next()
                );
            } catch (Exception e) {
                log.debug("Seed issue report skipped: {}", e.getMessage());
            }
        }
    }

    private void seedPendingDisposals(List<Asset> assets, User manager, String workspaceId, SeedAuditClock auditClock) {
        for (Asset asset : assets) {
            try {
                String issueReason = ISSUE_REASONS[ThreadLocalRandom.current().nextInt(ISSUE_REASONS.length)];
                assetService.reportIssueForSeeding(
                        asset.getId(),
                        issueReason,
                        asset.getCustodianId(),
                        workspaceId,
                        auditClock.next()
                );
                String reason = DISPOSAL_REASONS[ThreadLocalRandom.current().nextInt(DISPOSAL_REASONS.length)];
                approvalService.requestDisposalForIssueForSeeding(
                        asset.getId(),
                        reason,
                        manager.getId(),
                        workspaceId,
                        auditClock.next()
                );
            } catch (Exception e) {
                log.debug("Seed pending disposal skipped: {}", e.getMessage());
            }
        }
    }

    private void seedTamperedWorkflowEntry(String workspaceId) {
        List<AuditEntry> candidates = auditEntryRepository.findByWorkspaceIdOrderByCreatedAtAsc(workspaceId)
                .stream()
                .filter(entry -> SEED_AUDIT_ACTIONS.contains(entry.getAction()))
                .toList();
        if (candidates.isEmpty()) {
            throw new IllegalStateException("Expected at least one seeded workflow audit entry to tamper");
        }

        AuditEntry tampered = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        tampered.setHash(corruptStoredHash(tampered.getHash()));
        auditEntryRepository.save(tampered);
    }

    private String corruptStoredHash(String currentHash) {
        if (currentHash == null || currentHash.isBlank()) {
            throw new IllegalStateException("Cannot tamper an empty hash");
        }
        char replacement = currentHash.charAt(0) == '0' ? '1' : '0';
        return replacement + currentHash.substring(1);
    }

    private User saveUser(String email, String displayName, Role role,
                          String workspaceId, String hashedPassword) {
        return userRepository.save(User.builder()
                .email(email)
                .passwordHash(hashedPassword)
                .displayName(displayName)
                .role(role)
                .workspaceId(workspaceId)
                .isDemo(true)
                .active(true)
                .build());
    }

    private record SeedPlan(
            List<Asset> forwardTransfers,
            List<Asset> backwardTransfers,
            List<Asset> pendingDisposals,
            List<Asset> issueReports
    ) {
    }

    private static final class SeedAuditClock {
        private Instant current;

        private SeedAuditClock(Instant start) {
            this.current = start;
        }

        private Instant next() {
            Instant value = current;
            current = current.plusMillis(1);
            return value;
        }
    }
}
