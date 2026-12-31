package com.alechilles.alecstamework.api;

/** Stable transient profile-view keys used to explain bonded roster capacity. */
public final class BondedCompanionPresentationAttributes {
    public static final String LIVE_NPC_UUID = "bonded.liveNpcUuid";
    public static final String FLIGHT_TOGGLE_AVAILABLE =
            "bonded.flightToggle.available";
    public static final String FLIGHT_TOGGLE_AIRBORNE =
            "bonded.flightToggle.airborne";
    public static final String SHOULDER_RIDE_AVAILABLE =
            "bonded.shoulderRide.available";
    public static final String SHOULDER_RIDE_MOUNTED =
            "bonded.shoulderRide.mounted";
    public static final String ACTIVE_CAPACITY_COUNT =
            "bonded.activeCapacity.count";
    public static final String ACTIVE_CAPACITY_LIMIT =
            "bonded.activeCapacity.limit";
    public static final String ACTIVE_CAPACITY_LABEL =
            "bonded.activeCapacity.label";

    /** The id of the mod that reserved the companion; absent when it is not reserved. */
    public static final String RESERVED_BY = "bonded.reservation.namespace";
    /** That mod's translation key for the reason; absent when it gave none. */
    public static final String RESERVED_REASON_KEY = "bonded.reservation.reasonKey";

    private BondedCompanionPresentationAttributes() {
    }
}
