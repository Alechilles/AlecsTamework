package com.alechilles.alecstamework.config.assets;

import java.util.Locale;
import javax.annotation.Nullable;

/** How an avatar-flight profile carries the player. */
public enum AvatarFlightProfileMode {
    /** The player takes the companion's model and flies as the avatar. The default. */
    AVATAR,
    /** The player rides the real companion NPC as a passenger and the server flies the NPC. */
    HYBRID;

    /**
     * Parses a config value case-insensitively. Returns null for an unknown value so the caller
     * can warn; a missing or blank value is the default, {@link #AVATAR}.
     */
    @Nullable
    public static AvatarFlightProfileMode parse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return AVATAR;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "avatar" -> AVATAR;
            case "hybrid" -> HYBRID;
            default -> null;
        };
    }
}
