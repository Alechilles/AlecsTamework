package com.alechilles.alecstamework.mountedflight;

import java.util.Locale;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Durable lifecycle phase shared by the rider and source-NPC session components. */
public enum MountedFlightMountPhase {
    PREPARING,
    ACTIVE,
    RESTORING;

    @Nonnull
    public static MountedFlightMountPhase parse(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return PREPARING;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return PREPARING;
        }
    }
}
