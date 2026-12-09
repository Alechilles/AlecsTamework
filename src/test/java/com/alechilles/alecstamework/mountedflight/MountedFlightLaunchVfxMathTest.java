package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MountedFlightLaunchVfxMathTest {
    private static final double EPSILON = 0.00001;

    @Test
    void chargeProgressAndPulseTuningClampAtBoundaries() {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();

        assertEquals(0.0, MountedFlightLaunchVfxMath.chargeProgress(-10L, 1000L), EPSILON);
        assertEquals(0.5, MountedFlightLaunchVfxMath.chargeProgress(500L, 1000L), EPSILON);
        assertEquals(1.0, MountedFlightLaunchVfxMath.chargeProgress(2000L, 1000L), EPSILON);
        assertEquals(600L, MountedFlightLaunchVfxMath.pulseIntervalMs(config.getVfx(), 0.0));
        assertEquals(375L, MountedFlightLaunchVfxMath.pulseIntervalMs(config.getVfx(), 0.5));
        assertEquals(150L, MountedFlightLaunchVfxMath.pulseIntervalMs(config.getVfx(), 1.0));
        assertEquals(0.65, MountedFlightLaunchVfxMath.pulseScale(config.getVfx(), 0.0), EPSILON);
        assertEquals(1.15, MountedFlightLaunchVfxMath.pulseScale(config.getVfx(), 1.0), EPSILON);
    }

    @Test
    void releaseTierUsesLaunchCurveAndExactConfiguredBoundaries() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        setField(config.getLaunch(), "minChargeMs", 0.0);
        setField(config.getLaunch(), "maxChargeMs", 1000.0);
        setField(config.getLaunch(), "chargeExponent", 1.0);

        assertEquals(MountedFlightLaunchVfxMath.ReleaseTier.PARTIAL,
                MountedFlightLaunchVfxMath.releaseTier(config.getLaunch(), config.getVfx(), 449L));
        assertEquals(MountedFlightLaunchVfxMath.ReleaseTier.MID,
                MountedFlightLaunchVfxMath.releaseTier(config.getLaunch(), config.getVfx(), 450L));
        assertEquals(MountedFlightLaunchVfxMath.ReleaseTier.FULL,
                MountedFlightLaunchVfxMath.releaseTier(config.getLaunch(), config.getVfx(), 800L));
    }

    @Test
    void releaseTierRespectsConfiguredLaunchExponent() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        setField(config.getLaunch(), "minChargeMs", 0.0);
        setField(config.getLaunch(), "maxChargeMs", 1000.0);
        setField(config.getLaunch(), "chargeExponent", 2.0);

        assertEquals(MountedFlightLaunchVfxMath.ReleaseTier.PARTIAL,
                MountedFlightLaunchVfxMath.releaseTier(config.getLaunch(), config.getVfx(), 600L));
        assertEquals(MountedFlightLaunchVfxMath.ReleaseTier.MID,
                MountedFlightLaunchVfxMath.releaseTier(config.getLaunch(), config.getVfx(), 700L));
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
