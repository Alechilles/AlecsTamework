package com.alechilles.alecstamework.api;

import java.util.Objects;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * How {@link ProgressionApi#awardXp} or {@link ProgressionApi#setLevel} ended. Only
 * {@link ProgressionMutationStatus#APPLIED} changed anything.
 *
 * @param before       the level data before the change; set when {@code status} is APPLIED
 * @param after        the level data after the change; set when {@code status} is APPLIED
 * @param talentsReset true when the new level no longer allowed the bought talents, so they were refunded
 */
public record CompanionLevelingResult(@Nonnull ProgressionMutationStatus status,
                                      @Nonnull String message,
                                      @Nullable ProgressionView.LevelingView before,
                                      @Nullable ProgressionView.LevelingView after,
                                      boolean talentsReset) {
    public CompanionLevelingResult {
        status = Objects.requireNonNull(status, "status");
        message = Objects.requireNonNullElse(message, "");
    }

    /** A result that changed nothing. */
    @Nonnull
    public static CompanionLevelingResult notApplied(@Nonnull ProgressionMutationStatus status,
                                                     @Nonnull String message) {
        return new CompanionLevelingResult(status, message, null, null, false);
    }

    public boolean applied() {
        return status == ProgressionMutationStatus.APPLIED;
    }
}
