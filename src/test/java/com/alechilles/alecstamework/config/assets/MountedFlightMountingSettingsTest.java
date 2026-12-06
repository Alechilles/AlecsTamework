package com.alechilles.alecstamework.config.assets;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers nested parent fallback for NPC-backed mounted-flight mounting settings. */
class MountedFlightMountingSettingsTest {
    @Test
    void defaultValuesUseGroundedBackCrouchSafety() {
        MountedFlightMountingSettings settings = new MountedFlightMountingSettings();

        assertEquals(750L, settings.getDismountHoldMs());
        assertTrue(settings.isRequireGroundedDismount());
        assertTrue(settings.isRestoreNpcAtLastSafeGround());
        assertEquals(1.75, settings.getPlayerDismountOffset(), 0.00001);
    }

    @Test
    void explicitNestedKeyWinsAndMissingKeysInherit() {
        MountedFlightMountingSettings parent = new MountedFlightMountingSettings();
        parent.dismountHoldMs = 1_200.0;
        parent.requireGroundedDismount = false;
        parent.restoreNpcAtLastSafeGround = false;
        parent.playerDismountOffset = 3.0;
        MountedFlightMountingSettings child = new MountedFlightMountingSettings();
        child.dismountHoldMs = 500.0;

        child.inheritMissingFrom(parent, Set.of("DismountHoldMs"));

        assertEquals(500L, child.getDismountHoldMs());
        assertFalse(child.isRequireGroundedDismount());
        assertFalse(child.isRestoreNpcAtLastSafeGround());
        assertEquals(3.0, child.getPlayerDismountOffset(), 0.00001);
    }

    @Test
    void flightConfigTracksTopLevelAndNestedMountingOverrides() {
        TwMountedFlightConfig parent = new TwMountedFlightConfig();
        parent.mounting.dismountHoldMs = 1_200.0;
        parent.mounting.requireGroundedDismount = false;
        parent.mounting.playerDismountOffset = 3.0;
        TwMountedFlightConfig child = new TwMountedFlightConfig();
        child.mounting.dismountHoldMs = 500.0;

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Mounting"),
                Map.of("Mounting", Set.of("DismountHoldMs"))
        );

        assertEquals(500L, child.getMounting().getDismountHoldMs());
        assertFalse(child.getMounting().isRequireGroundedDismount());
        assertEquals(3.0, child.getMounting().getPlayerDismountOffset(), 0.00001);
    }
}
