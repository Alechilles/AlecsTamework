package com.alechilles.alecstamework.mountedflight;

import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Identifies mounted-flight sessions created by the currently running server process. */
public final class MountedFlightRuntimeEpoch {
    private static final String CURRENT = UUID.randomUUID().toString();

    private MountedFlightRuntimeEpoch() {
    }

    @Nonnull
    public static String current() {
        return CURRENT;
    }

    public static boolean isCurrent(@Nullable String epoch) {
        return epoch != null && CURRENT.equals(epoch.trim());
    }
}
