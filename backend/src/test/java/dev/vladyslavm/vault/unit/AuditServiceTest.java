package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.service.AuditService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditServiceTest {

    @Mock
    AuditEntryRepository auditEntryRepository;

    @Mock
    SimpMessagingTemplate messagingTemplate;

    @InjectMocks
    AuditService auditService;

    static final String WS = "test-workspace";

    @Test
    @DisplayName("First entry in workspace uses GENESIS as previous hash")
    void createEntry_firstEntryUsesGenesis() {
        when(auditEntryRepository.findTopByWorkspaceIdOrderByCreatedAtDesc(WS))
                .thenReturn(Optional.empty());
        when(auditEntryRepository.save(any()))
                .thenAnswer(inv -> inv.getArgument(0));

        AuditEntry entry = auditService.createEntry(
                UUID.randomUUID(), UUID.randomUUID(), AuditAction.CREATED, "init", WS);

        assertEquals("GENESIS", entry.getPreviousHash());
        assertNotNull(entry.getHash());
        // SHA-256 hex digest is always 64 characters
        assertEquals(64, entry.getHash().length());
        assertNotNull(entry.getCreatedAt());
    }

    @Test
    @DisplayName("Subsequent entries chain to the previous entry's hash")
    void createEntry_chainsToLastEntry() {
        String previousHash = "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2";

        AuditEntry lastEntry = AuditEntry.builder().hash(previousHash).build();

        when(auditEntryRepository.findTopByWorkspaceIdOrderByCreatedAtDesc(WS))
                .thenReturn(Optional.of(lastEntry));
        when(auditEntryRepository.save(any()))
                .thenAnswer(inv -> inv.getArgument(0));

        AuditEntry entry = auditService.createEntry(
                UUID.randomUUID(), UUID.randomUUID(), AuditAction.UPDATED, "update", WS);

        assertEquals(previousHash, entry.getPreviousHash());
        assertNotEquals(previousHash, entry.getHash());
        assertEquals(64, entry.getHash().length());
    }

    @Test
    @DisplayName("Hash chain verification passes for valid chain")
    void verifyChainIntegrity_validChain_reportsNoErrors() {
        List<AuditEntry> chain = new ArrayList<>();

        // Mock: findTop returns the last element in the chain being built
        when(auditEntryRepository.findTopByWorkspaceIdOrderByCreatedAtDesc(WS))
                .thenAnswer(inv -> chain.isEmpty()
                        ? Optional.empty()
                        : Optional.of(chain.getLast()));
        when(auditEntryRepository.save(any())).thenAnswer(inv -> {
            AuditEntry e = inv.getArgument(0);
            chain.add(e);
            return e;
        });

        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        auditService.createEntry(assetId, userId, AuditAction.CREATED, "first", WS);
        auditService.createEntry(assetId, userId, AuditAction.UPDATED, "second", WS);
        auditService.createEntry(assetId, userId, AuditAction.STATUS_CHANGED, "third", WS);

        when(auditEntryRepository.findByWorkspaceIdOrderByCreatedAtAsc(WS)).thenReturn(chain);

        var report = auditService.verifyChainIntegrity(WS);

        assertTrue(report.valid());
        assertEquals(3, report.totalEntries());
        assertTrue(report.errors().isEmpty());
    }

    @Test
    @DisplayName("Hash chain verification detects tampered entry")
    void verifyChainIntegrity_tamperedEntry_detectsError() {
        List<AuditEntry> chain = new ArrayList<>();

        when(auditEntryRepository.findTopByWorkspaceIdOrderByCreatedAtDesc(WS))
                .thenAnswer(inv -> chain.isEmpty()
                        ? Optional.empty()
                        : Optional.of(chain.getLast()));
        when(auditEntryRepository.save(any())).thenAnswer(inv -> {
            AuditEntry e = inv.getArgument(0);
            chain.add(e);
            return e;
        });

        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        auditService.createEntry(assetId, userId, AuditAction.CREATED, "first", WS);
        auditService.createEntry(assetId, userId, AuditAction.UPDATED, "second", WS);
        auditService.createEntry(assetId, userId, AuditAction.STATUS_CHANGED, "third", WS);

        // Corrupt the second entry's hash -- breaks the chain from this point onward
        chain.get(1).setHash("TAMPERED_0000000000000000000000000000000000000000000000000000");

        when(auditEntryRepository.findByWorkspaceIdOrderByCreatedAtAsc(WS)).thenReturn(chain);

        var report = auditService.verifyChainIntegrity(WS);

        assertFalse(report.valid());
        assertFalse(report.errors().isEmpty());
        // Tampering one hash causes cascading errors (entry 2 hash mismatch + entry 3 previousHash mismatch)
        assertTrue(report.errors().size() >= 1);
    }

    @Test
    @DisplayName("Hash is deterministic for the same inputs")
    void hashComputation_isDeterministic() {
        List<AuditEntry> chain = new ArrayList<>();

        when(auditEntryRepository.findTopByWorkspaceIdOrderByCreatedAtDesc(WS))
                .thenReturn(Optional.empty());
        when(auditEntryRepository.save(any())).thenAnswer(inv -> {
            AuditEntry e = inv.getArgument(0);
            chain.add(e);
            return e;
        });

        UUID assetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        auditService.createEntry(assetId, userId, AuditAction.CREATED, "test", WS);

        AuditEntry entry = chain.getFirst();

        // Recompute using the same algorithm: SHA-256(assetId|userId|epochMillis|action|previousHash)
        String input = assetId + "|" + userId + "|" + entry.getCreatedAt().toEpochMilli()
                + "|" + AuditAction.CREATED.name() + "|" + "GENESIS";
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String expected = java.util.HexFormat.of().formatHex(hash);
            assertEquals(expected, entry.getHash());
        } catch (java.security.NoSuchAlgorithmException e) {
            fail("SHA-256 not available");
        }
    }
}
