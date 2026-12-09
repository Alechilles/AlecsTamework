package com.alechilles.alecstamework.mountedflight;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Regression coverage for transient mounted-flight parking roles in persistence snapshots. */
class MountedFlightSnapshotRoleResolverTest {
    @Test
    void parkedSourceUsesItsOriginalRoleInsteadOfEmptyRole() {
        MountedFlightSourceComponent source = new MountedFlightSourceComponent(
                "rider", "Tamed_NordicDrake", 7
        );

        assertEquals(
                "Tamed_NordicDrake",
                MountedFlightSnapshotRoleResolver.resolve(
                        "Empty_Role", source
                )
        );
    }

    @Test
    void intentionalNonParkingRoleChangeRemainsAuthoritative() {
        MountedFlightSourceComponent source = new MountedFlightSourceComponent(
                "rider", "Tamed_Miniwyvern", 3
        );

        assertEquals(
                "Tamed_Miniwyvern_Flying",
                MountedFlightSnapshotRoleResolver.resolve(
                        "Tamed_Miniwyvern_Flying", source
                )
        );
    }

    @Test
    void emptyRoleWithoutMountedFlightSourceRemainsUnchanged() {
        assertEquals(
                "Empty_Role",
                MountedFlightSnapshotRoleResolver.resolve("Empty_Role", null)
        );
    }
}
