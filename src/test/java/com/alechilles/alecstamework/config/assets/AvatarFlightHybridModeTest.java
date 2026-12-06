package com.alechilles.alecstamework.config.assets;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Covers the Hybrid section's parent fallback. */
class AvatarFlightHybridModeTest {
    @Test
    void childInheritsMissingHybridKeys() {
        TwAvatarFlightConfig parent = new TwAvatarFlightConfig();
        parent.hybrid.cameraDistance = 14.0;
        parent.hybrid.turnGain = 0.0;
        TwAvatarFlightConfig child = new TwAvatarFlightConfig();
        child.hybrid.cameraDistance = 6.0;

        child.inheritMissingTopLevelFrom(parent, Set.of("Hybrid"), Map.of("Hybrid", Set.of("CameraDistance")));

        assertEquals(6.0, child.getHybrid().getCameraDistance(), 1.0e-9);
        assertEquals(0.0, child.getHybrid().getTurnGain(), 1.0e-9);
        assertEquals(360.0, child.getHybrid().getYawRateDegrees(), 1.0e-9);
    }
}
