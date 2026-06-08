package dev.vladyslavm.vault.dto.common;

public record PagePositionResponse(
        int page,
        int indexOnPage,
        int total
) {}
