package dev.vladyslavm.vault.controller;

import dev.vladyslavm.vault.dto.custody.TransferRequest;
import dev.vladyslavm.vault.dto.custody.TransferResponse;
import dev.vladyslavm.vault.dto.common.PagePositionResponse;
import dev.vladyslavm.vault.mapper.CustodyMapper;
import dev.vladyslavm.vault.model.CustodyTransfer;
import dev.vladyslavm.vault.model.User;
import dev.vladyslavm.vault.model.enums.Role;
import dev.vladyslavm.vault.repository.AssetRepository;
import dev.vladyslavm.vault.repository.UserRepository;
import dev.vladyslavm.vault.service.CustodyService;
import dev.vladyslavm.vault.service.SystemActorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/transfers")
@RequiredArgsConstructor
public class CustodyController {

    private final CustodyService custodyService;
    private final CustodyMapper custodyMapper;
    private final UserRepository userRepository;
    private final AssetRepository assetRepository;
    private final SystemActorService systemActorService;

    @GetMapping("/custodians")
    @PreAuthorize("hasAnyRole('VAULT_MANAGER','CUSTODIAN')")
    public ResponseEntity<List<CustodianOption>> listCustodians() {
        UUID currentUserId = userId();
        var custodians = userRepository.findByWorkspaceId(workspaceId())
                .stream()
                .filter(u -> u.isActive()
                        && !u.getId().equals(currentUserId)
                        && u.getRole() == Role.CUSTODIAN
                        && !systemActorService.isSystemActor(u))
                .map(u -> new CustodianOption(u.getId(), u.getDisplayName()))
                .toList();
        return ResponseEntity.ok(custodians);
    }

    record CustodianOption(UUID id, String displayName) {}

    @PostMapping
    @PreAuthorize("hasRole('CUSTODIAN')")
    public ResponseEntity<TransferResponse> initiate(@Valid @RequestBody TransferRequest request) {
        CustodyTransfer transfer = custodyService.initiateTransfer(
                request.assetId(), request.toCustodianId(),
                request.notes(), userId(), workspaceId());
        return ResponseEntity
                .created(URI.create("/transfers/" + transfer.getId()))
                .body(mapTransfer(transfer));
    }

    @GetMapping
    @PreAuthorize("hasRole('CUSTODIAN')")
    public ResponseEntity<List<TransferResponse>> list() {
        List<TransferResponse> transfers = custodyService.getTransfersForUser(userId(), workspaceId())
                .stream().map(this::mapTransfer).toList();
        return ResponseEntity.ok(transfers);
    }

    @GetMapping("/workspace")
    @PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
    public ResponseEntity<List<TransferResponse>> listWorkspaceTransfers() {
        List<TransferResponse> transfers = custodyService.getTransfersForWorkspace(workspaceId())
                .stream().map(this::mapTransfer).toList();
        return ResponseEntity.ok(transfers);
    }

    @GetMapping("/{id}/page-position")
    @PreAuthorize("hasRole('CUSTODIAN')")
    public ResponseEntity<PagePositionResponse> pagePosition(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return ResponseEntity.ok(custodyService.findUserTransferPagePosition(
                id, userId(), workspaceId(), status, size, sortBy, sortDir));
    }

    @PutMapping("/{id}/accept")
    @PreAuthorize("hasRole('CUSTODIAN')")
    public ResponseEntity<Void> accept(@PathVariable UUID id) {
        custodyService.acceptTransfer(id, userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/reject")
    @PreAuthorize("hasRole('CUSTODIAN')")
    public ResponseEntity<Void> reject(@PathVariable UUID id) {
        custodyService.rejectTransfer(id, userId(), workspaceId());
        return ResponseEntity.noContent().build();
    }

    private TransferResponse mapTransfer(CustodyTransfer t) {
        String ws = workspaceId();
        String assetName = assetRepository.findByIdAndWorkspaceId(t.getAssetId(), ws)
                .map(a -> a.getName()).orElse("Unknown");
        String fromName = resolveUserName(t.getFromCustodianId(), ws);
        String toName = resolveUserName(t.getToCustodianId(), ws);
        return custodyMapper.toResponse(t, assetName, fromName, toName);
    }

    private String resolveUserName(UUID id, String ws) {
        return userRepository.findByIdAndWorkspaceId(id, ws).map(User::getDisplayName).orElse("Unknown");
    }

    private UUID userId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }

    private String workspaceId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth.getDetails().toString();
    }
}
