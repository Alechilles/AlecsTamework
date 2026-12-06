package com.alechilles.alecstamework.config.assets;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Covers the Handling section's parent fallback. */
class MountedFlightHandlingTest {
    @Test
    void childInheritsMissingHandlingKeys() {
        TwMountedFlightConfig parent = new TwMountedFlightConfig();
        parent.handling.cameraDistance = 14.0;
        parent.handling.turnGain = 0.0;
        TwMountedFlightConfig child = new TwMountedFlightConfig();
        child.handling.cameraDistance = 6.0;

        child.inheritMissingTopLevelFrom(parent, Set.of("Handling"), Map.of("Handling", Set.of("CameraDistance")));

        assertEquals(6.0, child.getHandling().getCameraDistance(), 1.0e-9);
        assertEquals(0.0, child.getHandling().getTurnGain(), 1.0e-9);
        assertEquals(360.0, child.getHandling().getYawRateDegrees(), 1.0e-9);
    }
}
