package dev.vladyslavm.vault.unit;

import dev.vladyslavm.vault.controller.CustodyController;
import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.dto.custody.TransferRequest;
import dev.vladyslavm.vault.dto.custody.TransferResponse;
import dev.vladyslavm.vault.mapper.CustodyMapper;
import dev.vladyslavm.vault.model.Asset;
import dev.vladyslavm.vault.model.CustodyTransfer;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.AssetCategory;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.model.enums.TransferStatus;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.CustodyService;
import dev.vladyslavm.vault.service.SystemActorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustodyControllerTest {

    @Mock CustodyService custodyService;
    @Mock CustodyMapper custodyMapper;
    @Mock UserRepository userRepository;
    @Mock AssetRepository assetRepository;
    @Mock SystemActorService systemActorService;

    @InjectMocks CustodyController controller;

    @AfterEach
    void tearDown() {
        TestSecurityContext.clear();
    }

    @Test
    void listCustodians_filtersCurrentInactiveAndSystemActors() {
        UUID currentUserId = UUID.randomUUID();
        UUID eligibleId = UUID.randomUUID();
        UUID systemId = UUID.randomUUID();
        TestSecurityContext.setUser(currentUserId, "ws-1", Role.CUSTODIAN);
        User current = user(currentUserId, "Current", true, false);
        User eligible = user(eligibleId, "Eligible", true, false);
        User inactive = user(UUID.randomUUID(), "Inactive", false, false);
        User system = user(systemId, "System", true, false);
        User manager = User.builder().id(UUID.randomUUID()).displayName("Manager").email("manager@test.local")
                .passwordHash("hash").role(Role.VAULT_MANAGER).workspaceId("ws-1").active(true).systemLocked(false).build();
        when(userRepository.findByWorkspaceId("ws-1")).thenReturn(List.of(current, eligible, inactive, system, manager));
        when(systemActorService.isSystemActor(any(User.class))).thenReturn(false);
        when(systemActorService.isSystemActor(system)).thenReturn(true);

        var result = controller.listCustodians();

        assertEquals(1, result.getBody().size());
        assertEquals(true, ((Object) result.getBody().get(0)).toString().contains("Eligible"));
    }

    @Test
    void initiate_returnsCreatedMappedTransfer() {
        UUID currentUserId = UUID.randomUUID();
        UUID targetCustodian = UUID.randomUUID();
        CustodyTransfer transfer = transfer(currentUserId, targetCustodian);
        TransferResponse response = transferResponse(transfer);
        TestSecurityContext.setUser(currentUserId, "ws-1", Role.CUSTODIAN);
        when(custodyService.initiateTransfer(transfer.getAssetId(), targetCustodian, "Hand-off", currentUserId, "ws-1"))
                .thenReturn(transfer);
        when(assetRepository.findByIdAndWorkspaceId(transfer.getAssetId(), "ws-1")).thenReturn(Optional.of(asset(transfer.getAssetId())));
        when(userRepository.findByIdAndWorkspaceId(currentUserId, "ws-1")).thenReturn(Optional.of(user(currentUserId, "From", true, false)));
        when(userRepository.findByIdAndWorkspaceId(targetCustodian, "ws-1")).thenReturn(Optional.of(user(targetCustodian, "To", true, false)));
        when(custodyMapper.toResponse(transfer, "Gold Bar", "From", "To")).thenReturn(response);

        var result = controller.initiate(new TransferRequest(transfer.getAssetId(), targetCustodian, "Hand-off"));

        assertEquals(HttpStatus.CREATED, result.getStatusCode());
        assertEquals(response, result.getBody());
    }

    @Test
    void listAndWorkspaceList_mapTransferResponses() {
        UUID currentUserId = UUID.randomUUID();
        UUID targetCustodian = UUID.randomUUID();
        CustodyTransfer transfer = transfer(currentUserId, targetCustodian);
        TransferResponse response = transferResponse(transfer);
        when(custodyService.getTransfersForUser(currentUserId, "ws-1")).thenReturn(List.of(transfer));
        when(custodyService.getTransfersForWorkspace("ws-1")).thenReturn(List.of(transfer));
        when(assetRepository.findByIdAndWorkspaceId(transfer.getAssetId(), "ws-1")).thenReturn(Optional.of(asset(transfer.getAssetId())));
        when(userRepository.findByIdAndWorkspaceId(currentUserId, "ws-1")).thenReturn(Optional.of(user(currentUserId, "From", true, false)));
        when(userRepository.findByIdAndWorkspaceId(targetCustodian, "ws-1")).thenReturn(Optional.of(user(targetCustodian, "To", true, false)));
        when(custodyMapper.toResponse(transfer, "Gold Bar", "From", "To")).thenReturn(response);

        TestSecurityContext.setUser(currentUserId, "ws-1", Role.CUSTODIAN);
        assertEquals(List.of(response), controller.list().getBody());

        TestSecurityContext.setUser(UUID.randomUUID(), "ws-1", Role.ADMIN);
        assertEquals(List.of(response), controller.listWorkspaceTransfers().getBody());
    }

    @Test
    void pagePositionAcceptAndReject_delegateToService() {
        UUID currentUserId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        TestSecurityContext.setUser(currentUserId, "ws-1", Role.CUSTODIAN);
        when(custodyService.findUserTransferPagePosition(transferId, currentUserId, "ws-1", "ALL", 25, "createdAt", "desc"))
                .thenReturn(new PagePositionResponse(1, 0, 5));

        assertEquals(1, controller.pagePosition(transferId, "ALL", 25, "createdAt", "desc").getBody().page());
        assertEquals(HttpStatus.NO_CONTENT, controller.accept(transferId).getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, controller.reject(transferId).getStatusCode());

        verify(custodyService).acceptTransfer(transferId, currentUserId, "ws-1");
        verify(custodyService).rejectTransfer(transferId, currentUserId, "ws-1");
    }

    private CustodyTransfer transfer(UUID from, UUID to) {
        return CustodyTransfer.builder()
                .id(UUID.randomUUID())
                .assetId(UUID.randomUUID())
                .fromCustodianId(from)
                .toCustodianId(to)
                .status(TransferStatus.PENDING)
                .notes("Hand-off")
                .workspaceId("ws-1")
                .createdAt(Instant.now())
                .build();
    }

    private TransferResponse transferResponse(CustodyTransfer transfer) {
        return new TransferResponse(transfer.getId(), transfer.getAssetId(), "Gold Bar",
                transfer.getFromCustodianId(), "From", transfer.getToCustodianId(), "To",
                transfer.getStatus().name(), transfer.getNotes(), transfer.getWorkspaceId(),
                transfer.getCreatedAt(), transfer.getResolvedAt());
    }

    private Asset asset(UUID id) {
        return Asset.builder()
                .id(id)
                .name("Gold Bar")
                .category(AssetCategory.FINANCIAL)
                .referenceId("AST-1234ABCD")
                .estimatedValue(BigDecimal.valueOf(1000))
                .homeLocation("Finance Unit")
                .workspaceId("ws-1")
                .build();
    }

    private User user(UUID id, String displayName, boolean active, boolean systemLocked) {
        return User.builder()
                .id(id)
                .email(displayName.toLowerCase() + "@demo.local")
                .passwordHash("hash")
                .displayName(displayName)
                .role(Role.CUSTODIAN)
                .workspaceId("ws-1")
                .isDemo(false)
                .active(active)
                .systemLocked(systemLocked)
                .build();
    }
}
