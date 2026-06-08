package dev.vladyslavm.vault.dto.asset;

import java.util.UUID;

public record AssetAssignmentRequest(
        UUID custodianId
) {}
