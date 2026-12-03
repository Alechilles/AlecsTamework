package com.alechilles.alecstamework.config.assets;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers the avatar-flight Mode value and the Hybrid section's parent fallback. */
class AvatarFlightHybridModeTest {
    @Test
    void modeParsesCaseInsensitivelyAndDefaultsToAvatar() {
        assertEquals(AvatarFlightProfileMode.HYBRID, AvatarFlightProfileMode.parse("hYbRiD"));
        assertEquals(AvatarFlightProfileMode.AVATAR, AvatarFlightProfileMode.parse(" Avatar "));
        assertEquals(AvatarFlightProfileMode.AVATAR, AvatarFlightProfileMode.parse(null));
        assertEquals(AvatarFlightProfileMode.AVATAR, AvatarFlightProfileMode.parse(""));
        assertNull(AvatarFlightProfileMode.parse("Glider"));
    }

    @Test
    void unknownModeFallsBackToAvatar() {
        TwAvatarFlightConfig config = new TwAvatarFlightConfig();
        config.mode = "Glider";

        assertEquals(AvatarFlightProfileMode.AVATAR, config.getMode());
        assertFalse(config.isHybrid());
    }

    @Test
    void childInheritsModeAndMissingHybridKeys() {
        TwAvatarFlightConfig parent = new TwAvatarFlightConfig();
        parent.mode = "Hybrid";
        parent.hybrid.cameraDistance = 14.0;
        parent.hybrid.turnGain = 0.0;
        TwAvatarFlightConfig child = new TwAvatarFlightConfig();
        child.hybrid.cameraDistance = 6.0;

        child.inheritMissingTopLevelFrom(parent, Set.of("Hybrid"), Map.of("Hybrid", Set.of("CameraDistance")));

        assertTrue(child.isHybrid());
        assertEquals(6.0, child.getHybrid().getCameraDistance(), 1.0e-9);
        assertEquals(0.0, child.getHybrid().getTurnGain(), 1.0e-9);
        assertEquals(360.0, child.getHybrid().getYawRateDegrees(), 1.0e-9);
    }
}
