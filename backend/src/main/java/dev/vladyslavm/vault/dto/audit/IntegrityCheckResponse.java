package dev.vladyslavm.vault.dto.audit;

import java.util.List;
import java.util.UUID;

public record IntegrityCheckResponse(
    boolean valid,
    int totalEntries,
    int brokenLinks,
    List<UUID> brokenEntryIds
) {}
