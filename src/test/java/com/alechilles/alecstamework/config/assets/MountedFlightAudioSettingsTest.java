package com.alechilles.alecstamework.config.assets;

import java.lang.reflect.Field;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MountedFlightAudioSettingsTest {
    @Test
    void flapCadencesAreDisabledByDefault() {
        MountedFlightAudioSettings settings = new MountedFlightAudioSettings();

        assertEquals(settings.getUpwardFlapSoundEvent(), settings.getAirbrakeSoundEvent());
        assertEquals("", settings.getIdleFlightFlapSoundEvent());
        assertEquals(0L, settings.getIdleFlightFlapIntervalMs());
        assertEquals("", settings.getFlightFlapSoundEvent());
        assertEquals(0L, settings.getFlightFlapIntervalMs());
    }

    @Test
    void explicitNestedValuesOverrideWhileMissingValuesInherit() throws Exception {
        MountedFlightAudioSettings parent = new MountedFlightAudioSettings();
        setField(parent, "idleFlightFlapSoundEvent", "SFX_Parent_Idle");
        setField(parent, "idleFlightFlapIntervalMs", 900.0);
        setField(parent, "flightFlapSoundEvent", "SFX_Parent_Flight");
        setField(parent, "flightFlapIntervalMs", 1_300.0);

        MountedFlightAudioSettings child = new MountedFlightAudioSettings();
        setField(child, "idleFlightFlapIntervalMs", 750.0);
        child.inheritMissingFrom(parent, Set.of("IdleFlightFlapIntervalMs"));

        assertEquals("SFX_Parent_Idle", child.getIdleFlightFlapSoundEvent());
        assertEquals(750L, child.getIdleFlightFlapIntervalMs());
        assertEquals("SFX_Parent_Flight", child.getFlightFlapSoundEvent());
        assertEquals(1_300L, child.getFlightFlapIntervalMs());
    }

    @Test
    void explicitZeroIntervalRemainsDisabled() throws Exception {
        MountedFlightAudioSettings parent = new MountedFlightAudioSettings();
        setField(parent, "flightFlapIntervalMs", 1_300.0);
        MountedFlightAudioSettings child = new MountedFlightAudioSettings();
        setField(child, "flightFlapIntervalMs", 0.0);

        child.inheritMissingFrom(parent, Set.of("FlightFlapIntervalMs"));

        assertEquals(0L, child.getFlightFlapIntervalMs());
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }
}
