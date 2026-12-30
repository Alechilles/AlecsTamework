package com.alechilles.alecstamework.api;

import java.util.Objects;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * What {@link ProgressionApi#changeRole} did.
 *
 * @param message      what happened, in English, for logs
 * @param roleBefore   the role before the change; set when {@code status} is APPLIED
 * @param roleAfter    the role now; set when {@code status} is APPLIED
 * @param talentsReset true when bought talents were given back, because the new role has another talent tree or
 *                     its leveling config does not allow them
 * @param messageKey   the translation key to show a player; set when {@code status} is LIMIT_REACHED
 */
public record CompanionRoleChangeResult(@Nonnull CompanionRoleChangeStatus status,
                                        @Nonnull String message,
                                        @Nullable String roleBefore,
                                        @Nullable String roleAfter,
                                        boolean talentsReset,
                                        @Nullable String messageKey) {
    public CompanionRoleChangeResult {
        status = Objects.requireNonNull(status, "status");
        message = Objects.requireNonNullElse(message, "");
    }

    @Nonnull
    public static CompanionRoleChangeResult applied(@Nonnull String roleBefore, @Nonnull String roleAfter,
                                                    boolean talentsReset) {
        return new CompanionRoleChangeResult(CompanionRoleChangeStatus.APPLIED,
                "Role " + roleBefore + " -> " + roleAfter + ".", roleBefore, roleAfter, talentsReset, null);
    }

    /** A result that changed nothing. */
    @Nonnull
    public static CompanionRoleChangeResult notApplied(@Nonnull CompanionRoleChangeStatus status,
                                                       @Nonnull String message) {
        return new CompanionRoleChangeResult(status, message, null, null, false, null);
    }

    public boolean applied() {
        return status == CompanionRoleChangeStatus.APPLIED;
    }
}
