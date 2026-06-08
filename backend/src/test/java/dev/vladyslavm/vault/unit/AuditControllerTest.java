package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.controller.AuditController;
import dev.vladyslavm.vault.dto.audit.AuditEntryResponse;
import dev.vladyslavm.vault.mapper.AuditMapper;
import dev.vladyslavm.vault.model.AuditEntry;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AuditAction;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.AuditEntryRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.AuditService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditControllerTest {

    @Mock AuditService auditService;
    @Mock AuditMapper auditMapper;
    @Mock AuditEntryRepository auditEntryRepository;
    @Mock UserRepository userRepository;

    @InjectMocks AuditController controller;

    @AfterEach
    void tearDown() {
        TestSecurityContext.clear();
    }

    @Test
    void listVerifyAndByAsset_mapResponses() {
        UUID userId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        AuditEntry entry = auditEntry(assetId, userId);
        AuditEntryResponse response = auditEntryResponse(entry);
        TestSecurityContext.setUser(userId, "ws-1", Role.AUDITOR);
        when(auditService.getAuditTrail("ws-1", "gold", PageRequest.of(0, 25)))
                .thenReturn(new PageImpl<>(List.of(entry), PageRequest.of(0, 25), 1));
        when(auditService.getAssetHistory(assetId, "ws-1")).thenReturn(List.of(entry));
        when(auditService.verifyChainIntegrity("ws-1"))
                .thenReturn(new AuditService.IntegrityReport(false, 3, List.of(new AuditService.IntegrityError(entry.getId(), 1, "expected", "actual"))));
        when(userRepository.findByIdAndWorkspaceId(userId, "ws-1")).thenReturn(Optional.of(user(userId)));
        when(auditMapper.toResponse(entry, "Auditor")).thenReturn(response);

        assertEquals(List.of(response), controller.list(PageRequest.of(0, 25), "gold").getBody().content());
        assertEquals(1, controller.verify().getBody().brokenLinks());
        assertEquals(List.of(response), controller.byAsset(assetId).getBody());
    }

    @Test
    void pagePosition_returnsExpectedPageIndex() {
        UUID userId = UUID.randomUUID();
        AuditEntry entry = auditEntry(UUID.randomUUID(), userId);
        TestSecurityContext.setUser(userId, "ws-1", Role.ADMIN);
        when(auditEntryRepository.findById(entry.getId())).thenReturn(Optional.of(entry));
        when(auditEntryRepository.countByWorkspaceIdAndCreatedAtGreaterThan("ws-1", entry.getCreatedAt())).thenReturn(51L);

        var result = controller.pagePosition(entry.getId(), 25);

        assertEquals(2, result.getBody().get("page"));
    }

    @Test
    void pagePosition_missingEntry_throwsEntityNotFoundException() {
        TestSecurityContext.setUser(UUID.randomUUID(), "ws-1", Role.ADMIN);
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        when(auditEntryRepository.findById(id)).thenReturn(Optional.empty());

        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class, () -> controller.pagePosition(id, 25));

        assertEquals("Audit entry not found", ex.getMessage());
    }

    private AuditEntry auditEntry(UUID assetId, UUID userId) {
        return AuditEntry.builder()
                .id(UUID.randomUUID())
                .assetId(assetId)
                .userId(userId)
                .action(AuditAction.CREATED)
                .description("Asset created")
                .hash("hash")
                .previousHash("GENESIS")
                .workspaceId("ws-1")
                .createdAt(Instant.now())
                .build();
    }

    private AuditEntryResponse auditEntryResponse(AuditEntry entry) {
        return new AuditEntryResponse(entry.getId(), entry.getAssetId(), entry.getAction().name(),
                entry.getDescription(), entry.getUserId(), "Auditor", entry.getPreviousHash(),
                entry.getHash(), true, entry.getWorkspaceId(), entry.getCreatedAt());
    }

    private User user(UUID id) {
        return User.builder()
                .id(id)
                .email("auditor@test.local")
                .passwordHash("hash")
                .displayName("Auditor")
                .role(Role.AUDITOR)
                .workspaceId("ws-1")
                .isDemo(false)
                .active(true)
                .systemLocked(false)
                .build();
    }
}
