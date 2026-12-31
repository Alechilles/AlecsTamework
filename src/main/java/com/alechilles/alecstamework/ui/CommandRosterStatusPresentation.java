package com.alechilles.alecstamework.ui;

import com.alechilles.alecstamework.api.CommandTimedSummoningState;
import com.alechilles.alecstamework.api.CompanionReservation;
import java.util.Objects;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Immutable per-row timed-roster status derived from replacement APIs. */
public record CommandRosterStatusPresentation(
        @Nonnull String profileId,
        @Nonnull String commandFamilyId,
        @Nonnull CommandTimedSummoningState state,
        long revision,
        @Nullable Long remainingMs,
        long configuredDurationMs,
        boolean unlimitedDuration,
        long cooldownRemainingMs,
        int activeCount,
        int activeLimit,
        @Nullable String blockingGroupId,
        @Nullable String blockingReason,
        @Nullable CompanionReservation reservation
) {
    /** A row that no mod has reserved. */
    public CommandRosterStatusPresentation(
            @Nonnull String profileId, @Nonnull String commandFamilyId, @Nonnull CommandTimedSummoningState state,
            long revision, @Nullable Long remainingMs, long configuredDurationMs, boolean unlimitedDuration,
            long cooldownRemainingMs, int activeCount, int activeLimit, @Nullable String blockingGroupId,
            @Nullable String blockingReason
    ) {
        this(profileId, commandFamilyId, state, revision, remainingMs, configuredDurationMs, unlimitedDuration,
                cooldownRemainingMs, activeCount, activeLimit, blockingGroupId, blockingReason, null);
    }

    public CommandRosterStatusPresentation {
        profileId = requireText(profileId, "profileId");
        commandFamilyId = requireText(commandFamilyId, "commandFamilyId");
        state = Objects.requireNonNull(state, "state");
        if (revision < 0L
                || remainingMs != null && remainingMs < 0L
                || configuredDurationMs < 0L
                || cooldownRemainingMs < 0L
                || activeCount < 0
                || activeLimit < 0) {
            throw new IllegalArgumentException(
                    "Roster presentation values cannot be negative."
            );
        }
        blockingGroupId = normalize(blockingGroupId);
        blockingReason = normalize(blockingReason);
    }

    public boolean capUnlimited() {
        return activeLimit == 0;
    }

    public boolean capBlocked() {
        return activeLimit > 0 && activeCount >= activeLimit;
    }

    public boolean summonVisible() {
        return state == CommandTimedSummoningState.ROSTER_STORED;
    }

    public boolean summonEnabled() {
        return summonVisible()
                && reservation == null
                && cooldownRemainingMs == 0L
                && !capBlocked();
    }

    public boolean dismissVisible() {
        return state == CommandTimedSummoningState.ACTIVE
                || state == CommandTimedSummoningState.UNLOADED;
    }

    public boolean dismissEnabled() {
        return dismissVisible();
    }

    public boolean paidRevivalState() {
        return state == CommandTimedSummoningState.DEAD_REVIVABLE
                || state == CommandTimedSummoningState.LOST;
    }

    private static String requireText(String value, String field) {
        String normalized = Objects.requireNonNull(value, field).trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(field + " is required.");
        }
        return normalized;
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
