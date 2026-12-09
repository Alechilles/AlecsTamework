package com.alechilles.alecstamework.mountedflight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies orphan recovery does not take ownership from a live mount lifecycle. */
class MountedFlightSourceRecoveryPolicyTest {
    @Test
    void restoringPairRemainsOwnedByMountLifecycle() {
        String sourceUuid = "26684248-7c9d-4618-bb65-ced5c14bd04a";
        MountedFlightMountSessionComponent session = new MountedFlightMountSessionComponent(
                sourceUuid, "default", "AHMountedFlight", 42L);
        session.setPhase(MountedFlightMountPhase.RESTORING);
        MountedFlightSourceComponent source = new MountedFlightSourceComponent(
                "bb444e41-67ba-3eea-bfc9-0978b7729522", "Tamed_Dragon_Frost", 7);
        source.setPhase(MountedFlightMountPhase.RESTORING);

        assertTrue(MountedFlightSourceRecoveryPolicy.isLifecycleOwned(session, source, sourceUuid));
    }

    @Test
    void differentSourceIsAvailableForOrphanRecovery() {
        MountedFlightMountSessionComponent session = new MountedFlightMountSessionComponent(
                "26684248-7c9d-4618-bb65-ced5c14bd04a", "default", "AHMountedFlight", 42L);
        MountedFlightSourceComponent source = new MountedFlightSourceComponent(
                "bb444e41-67ba-3eea-bfc9-0978b7729522", "Tamed_Dragon_Frost", 7);

        assertFalse(MountedFlightSourceRecoveryPolicy.isLifecycleOwned(
                session, source, "32fcf5cb-2da9-425f-8770-56387868c279"));
    }
}
