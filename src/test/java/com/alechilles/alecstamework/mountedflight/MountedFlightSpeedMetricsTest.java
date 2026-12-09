package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountedFlightSpeedMetricsTest {
    private static final double EPSILON = 0.00001;
    private static final TwMountedFlightConfig CONFIG = TwMountedFlightConfig.defaultConfig();

    @Test
    void defaultConfigUsesSustainableGlideCapForFastFlightThreshold() {
        assertEquals(15.0, MountedFlightSpeedMetrics.glideHorizontalCap(CONFIG), EPSILON);
        assertEquals(21.0, MountedFlightSpeedMetrics.boostedHorizontalCap(CONFIG), EPSILON);
        assertEquals(12.0, MountedFlightSpeedMetrics.fastFlightThreshold(CONFIG), EPSILON);
        assertEquals(2.0 / 3.0, MountedFlightSpeedMetrics.speedRatio(14.0, CONFIG), EPSILON);
        assertFalse(MountedFlightSpeedMetrics.isFastFlightSpeed(11.99, CONFIG));
        assertTrue(MountedFlightSpeedMetrics.isFastFlightSpeed(12.0, CONFIG));
        assertTrue(MountedFlightSpeedMetrics.isFastFlightSpeed(14.0, CONFIG));
    }

    @Test
    void horizontalSpeedIgnoresVerticalVelocityAndSanitizesHorizontalComponents() {
        assertEquals(5.0, MountedFlightSpeedMetrics.horizontalSpeed(3.0, 1000.0, 4.0), EPSILON);
        assertEquals(5.0, MountedFlightSpeedMetrics.horizontalSpeed(3.0, Double.POSITIVE_INFINITY, 4.0), EPSILON);
        assertEquals(4.0, MountedFlightSpeedMetrics.horizontalSpeed(Double.NaN, 1000.0, 4.0), EPSILON);
        assertEquals(3.0, MountedFlightSpeedMetrics.horizontalSpeed(3.0, 1000.0, Double.NEGATIVE_INFINITY), EPSILON);
        assertEquals(0.0, MountedFlightSpeedMetrics.horizontalSpeed(Double.NaN, 1000.0, Double.POSITIVE_INFINITY), EPSILON);
    }

    @Test
    void nullConfigHasNoRechargeSpeedCap() {
        assertEquals(0.0, MountedFlightSpeedMetrics.glideHorizontalCap(null), EPSILON);
        assertEquals(0.0, MountedFlightSpeedMetrics.boostedHorizontalCap(null), EPSILON);
        assertEquals(0.0, MountedFlightSpeedMetrics.speedRatio(14.0, null), EPSILON);
        assertEquals(0.0, MountedFlightSpeedMetrics.fastFlightThreshold(null), EPSILON);
        assertFalse(MountedFlightSpeedMetrics.isFastFlightSpeed(100.0, null));
    }
}
