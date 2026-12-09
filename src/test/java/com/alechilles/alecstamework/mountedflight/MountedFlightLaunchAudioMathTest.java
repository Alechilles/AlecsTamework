package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightAudioSettings;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MountedFlightLaunchAudioMathTest {
    private static final double EPSILON = 0.00001;

    @Test
    void chargePulseCadenceVolumeAndPitchInterpolateAndClamp() {
        MountedFlightAudioSettings audio = TwMountedFlightConfig.defaultConfig().getAudio();

        assertEquals(600L, MountedFlightLaunchAudioMath.pulseIntervalMs(audio, -1.0));
        assertEquals(390L, MountedFlightLaunchAudioMath.pulseIntervalMs(audio, 0.5));
        assertEquals(180L, MountedFlightLaunchAudioMath.pulseIntervalMs(audio, 2.0));
        assertEquals(0.32f, MountedFlightLaunchAudioMath.pulseVolume(audio, 0.0), EPSILON);
        assertEquals(0.61f, MountedFlightLaunchAudioMath.pulseVolume(audio, 0.5), EPSILON);
        assertEquals(0.90f, MountedFlightLaunchAudioMath.pulseVolume(audio, 1.0), EPSILON);
        assertEquals(0.85f, MountedFlightLaunchAudioMath.pulsePitch(audio, 0.0), EPSILON);
        assertEquals(1.12f, MountedFlightLaunchAudioMath.pulsePitch(audio, 1.0), EPSILON);
    }

    @Test
    void invalidOrderingIsNormalizedBySettingsGetters() throws Exception {
        MountedFlightAudioSettings audio = TwMountedFlightConfig.defaultConfig().getAudio();
        setField(audio, "launchChargeEarlyIntervalMs", 100.0);
        setField(audio, "launchChargeFullIntervalMs", 900.0);
        setField(audio, "launchChargeMinVolume", 1.5);
        setField(audio, "launchChargeMaxVolume", 0.5);
        setField(audio, "launchChargeMinPitch", 1.4);
        setField(audio, "launchChargeMaxPitch", 0.7);

        assertEquals(100L, MountedFlightLaunchAudioMath.pulseIntervalMs(audio, 1.0));
        assertEquals(1.5f, MountedFlightLaunchAudioMath.pulseVolume(audio, 1.0), EPSILON);
        assertEquals(1.4f, MountedFlightLaunchAudioMath.pulsePitch(audio, 1.0), EPSILON);
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
