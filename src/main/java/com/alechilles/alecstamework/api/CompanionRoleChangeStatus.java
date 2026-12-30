package com.alechilles.alecstamework.api;

/** How {@link ProgressionApi#changeRole} ended. Except for {@link #ERROR}, any other status than {@link #APPLIED} changed nothing. */
public enum CompanionRoleChangeStatus {
    /** The companion has the new role. Also returned when it already had it. */
    APPLIED,
    /** No profile has this id, or it was released. */
    NOT_FOUND,
    /** Out in a part of the world that is not loaded, or never summoned. */
    NOT_LOADED,
    /** The role does not exist or cannot be spawned, or the profile id is not valid. */
    INVALID_ARGUMENT,
    /** A population group or an admission provider refuses the new role for this owner. */
    LIMIT_REACHED,
    /** The companion is growing up, ridden or dying, or the role is outside its bonded family. */
    UNSUPPORTED,
    /**
     * Nothing was applied, or a loaded companion did not come back with its new role in time. Read its role before
     * you try again.
     */
    ERROR
}
