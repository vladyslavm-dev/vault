package dev.vladyslavm.vault.service;

import dev.vladyslavm.vault.model.enums.AssetStatus;

import java.util.List;
import java.util.Set;

public final class AssetLocationPolicy {

    // Locked demo-domain presets mirrored in the frontend asset-options model; keep in sync intentionally.
    public static final List<String> HOME_LOCATIONS = List.of(
            "Information Security",
            "Software Engineering",
            "R&D Hardware Lab",
            "Server Room",
            "Finance Unit",
            "Legal Counsel",
            "Secure Archives",
            "Marketing Studio"
    );

    private static final Set<String> HOME_LOCATION_SET = Set.copyOf(HOME_LOCATIONS);

    private AssetLocationPolicy() {
    }

    public static boolean isAllowedHomeLocation(String homeLocation) {
        return homeLocation != null && HOME_LOCATION_SET.contains(homeLocation);
    }

    public static String displayLocationFor(AssetStatus status, String homeLocation) {
        if (status == null) {
            return homeLocation;
        }

        return switch (status) {
            case ISSUE_REPORTED -> "Material Review Hold";
            case PENDING_DISPOSAL -> "Red Tag Storage";
            case DISPOSED -> "Certificate of Destruction";
            default -> homeLocation;
        };
    }
}
