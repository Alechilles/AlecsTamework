package com.alechilles.alecstamework.api;

import java.util.Objects;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * What {@link NpcProfilesApi#reserve} or {@link NpcProfilesApi#unreserve} did.
 *
 * @param message     what happened, in English, for logs
 * @param reservation the hold on the companion now; null when it is not reserved or was not found
 */
public record CompanionReservationResult(@Nonnull CompanionReservationStatus status, @Nonnull String message,
                                         @Nullable CompanionReservation reservation) {
    public CompanionReservationResult {
        status = Objects.requireNonNull(status, "status");
        message = Objects.requireNonNullElse(message, "");
    }

    public boolean applied() {
        return status == CompanionReservationStatus.APPLIED;
    }
}
