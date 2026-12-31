package com.alechilles.alecstamework.api;

import java.util.Objects;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * A mod's hold on a stored companion; see {@link NpcProfilesApi#reserve}.
 *
 * @param namespace    the id of the mod that reserved it
 * @param reasonKey    that mod's translation key for the reason, or null
 * @param reservedAtMs wall-clock time it was reserved
 */
public record CompanionReservation(@Nonnull String namespace, @Nullable String reasonKey, long reservedAtMs) {
    public CompanionReservation {
        Objects.requireNonNull(namespace, "namespace");
    }
}
