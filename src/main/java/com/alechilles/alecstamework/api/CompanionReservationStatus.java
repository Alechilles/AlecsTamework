package com.alechilles.alecstamework.api;

/**
 * How {@link NpcProfilesApi#reserve} or {@link NpcProfilesApi#unreserve} ended. Any other status than
 * {@link #APPLIED} changed nothing.
 */
public enum CompanionReservationStatus {
    /** Done and saved. Also returned when there was nothing left to change. */
    APPLIED,
    /** No profile has this id, or it was released. */
    NOT_FOUND,
    /** Another mod holds the companion. */
    RESERVED_BY_OTHER,
    /** The companion is in a capture item or a coop, dead, or a regular companion that is lost. */
    UNSUPPORTED,
    /** The companion is out in the world and has no saved state it could be stored from. */
    NOT_STORABLE,
    /** The profile id or the namespace is not valid. */
    INVALID_ARGUMENT,
    /** The change could not be saved, or the companion kept changing. Try again later. */
    ERROR
}
