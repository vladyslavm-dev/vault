package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.repository.AssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class AssetReferenceIdService {

    private static final int MAX_ATTEMPTS = 20;

    private final AssetRepository assetRepository;

    public String generate(String workspaceId) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String candidate = ("AST-%08X".formatted(ThreadLocalRandom.current().nextInt()))
                    .toUpperCase(Locale.ROOT);
            if (!assetRepository.existsByWorkspaceIdAndReferenceId(workspaceId, candidate)) {
                return candidate;
            }
        }

        throw new IllegalStateException("Unable to allocate a unique asset reference ID.");
    }
}
