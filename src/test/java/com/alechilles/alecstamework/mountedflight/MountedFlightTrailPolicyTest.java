package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightTrailSettings;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers fast-glide trail boundary and hysteresis decisions. */
class MountedFlightTrailPolicyTest {

    @Test
    void startsAtConfiguredNearMaxGlideThreshold() throws Exception {
        MountedFlightTrailSettings settings = enabledSettings();

        assertFalse(MountedFlightTrailPolicy.shouldRunFastGlideTrail(false, 13.79, 15.0, settings));
        assertTrue(MountedFlightTrailPolicy.shouldRunFastGlideTrail(false, 13.8, 15.0, settings));
        assertTrue(MountedFlightTrailPolicy.shouldRunFastGlideTrail(false, 18.0, 15.0, settings));
    }

    @Test
    void runningTrailUsesLowerStopThresholdToAvoidFlicker() throws Exception {
        MountedFlightTrailSettings settings = enabledSettings();

        assertTrue(MountedFlightTrailPolicy.shouldRunFastGlideTrail(true, 12.9, 15.0, settings));
        assertFalse(MountedFlightTrailPolicy.shouldRunFastGlideTrail(true, 12.89, 15.0, settings));
    }

    @Test
    void missingRootOrInvalidCapNeverStartsTrail() throws Exception {
        MountedFlightTrailSettings blank = new MountedFlightTrailSettings();
        MountedFlightTrailSettings configured = enabledSettings();

        assertFalse(MountedFlightTrailPolicy.shouldRunFastGlideTrail(false, 20.0, 15.0, blank));
        assertFalse(MountedFlightTrailPolicy.shouldRunFastGlideTrail(false, 20.0, 0.0, configured));
        assertFalse(MountedFlightTrailPolicy.shouldRunFastGlideTrail(false, Double.NaN, 15.0, configured));
    }

    private static MountedFlightTrailSettings enabledSettings() throws Exception {
        MountedFlightTrailSettings settings = new MountedFlightTrailSettings();
        Field field = MountedFlightTrailSettings.class.getDeclaredField("fastGlideRootInteraction");
        field.setAccessible(true);
        field.set(settings, "Root_Test_Fast_Glide");
        return settings;
    }
}
