package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightAudioSettings;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountedFlightLaunchAudioServiceTest {
    private static final double EPSILON = 0.00001;

    @Test
    void groundedChargeEmitsDynamicPulseAndSchedulesCadence() {
        RecordingSink sink = new RecordingSink();
        MountedFlightLaunchAudioService service = new MountedFlightLaunchAudioService(sink);
        MountedFlightComponent flight = new MountedFlightComponent();
        MountedFlightInputComponent input = chargingInput(1000L, true);

        service.tick(flight, input, input(0L, true), output(false), TwMountedFlightConfig.defaultConfig(),
                transform(1.0, 2.0, 3.0), 1000L, null);
        service.tick(flight, input, input(0L, true), output(false), TwMountedFlightConfig.defaultConfig(),
                transform(1.0, 2.0, 3.0), 1500L, null);

        assertEquals(1, sink.playbacks.size());
        Playback playback = sink.playbacks.getFirst();
        assertEquals(MountedFlightAudioSettings.DEFAULT_CHARGE_SOUND, playback.soundEventId());
        assertEquals(0.32f, playback.volume(), EPSILON);
        assertEquals(0.85f, playback.pitch(), EPSILON);
        assertEquals(1600L, flight.getNextLaunchChargeAudioAtMs());
    }

    @Test
    void initialPulseEmitsWithNegativeWorldTimestamp() {
        RecordingSink sink = new RecordingSink();
        MountedFlightLaunchAudioService service = new MountedFlightLaunchAudioService(sink);
        MountedFlightComponent flight = new MountedFlightComponent();
        MountedFlightInputComponent input = chargingInput(-2000L, true);

        service.tick(flight, input, input(0L, true), output(false), TwMountedFlightConfig.defaultConfig(),
                transform(1.0, 2.0, 3.0), -2000L, null);

        assertEquals(1, sink.count(MountedFlightAudioSettings.DEFAULT_CHARGE_SOUND));
        assertEquals(-1400L, flight.getNextLaunchChargeAudioAtMs());
    }

    @Test
    void fullChargeCuePlaysOnceWhilePulsesContinue() {
        RecordingSink sink = new RecordingSink();
        MountedFlightLaunchAudioService service = new MountedFlightLaunchAudioService(sink);
        MountedFlightComponent flight = new MountedFlightComponent();
        MountedFlightInputComponent input = chargingInput(1000L, true);
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();

        service.tick(flight, input, input(0L, true), output(false), config,
                transform(1.0, 2.0, 3.0), 4000L, null);
        service.tick(flight, input, input(0L, true), output(false), config,
                transform(1.0, 2.0, 3.0), 4180L, null);

        assertEquals(1, sink.count(MountedFlightAudioSettings.DEFAULT_READY_SOUND));
        assertEquals(2, sink.count(MountedFlightAudioSettings.DEFAULT_CHARGE_SOUND));
        assertTrue(flight.isLaunchFullChargeAudioPlayed());
    }

    @Test
    void rejectedReleasePlaysCancelAndClearsAudioState() {
        RecordingSink sink = new RecordingSink();
        MountedFlightLaunchAudioService service = new MountedFlightLaunchAudioService(sink);
        MountedFlightComponent flight = primedFlight();

        service.tick(flight, new MountedFlightInputComponent(), input(200L, true), output(false),
                TwMountedFlightConfig.defaultConfig(), transform(7.0, 8.0, 9.0), 2000L, null);

        assertEquals(1, sink.count(MountedFlightAudioSettings.DEFAULT_CANCEL_SOUND));
        assertEquals(0L, flight.getNextLaunchChargeAudioAtMs());
        assertFalse(flight.isLaunchFullChargeAudioPlayed());
    }

    @Test
    void successfulReleaseSelectsConfiguredStrengthTier() throws Exception {
        RecordingSink sink = new RecordingSink();
        MountedFlightLaunchAudioService service = new MountedFlightLaunchAudioService(sink);
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        setField(config.getLaunch(), "minChargeMs", 0.0);
        setField(config.getLaunch(), "maxChargeMs", 1000.0);
        setField(config.getLaunch(), "chargeExponent", 1.0);

        service.tick(primedFlight(), new MountedFlightInputComponent(), input(800L, true), output(true),
                config, transform(4.0, 5.0, 6.0), 2000L, null);

        assertEquals(1, sink.playbacks.size());
        assertEquals(MountedFlightAudioSettings.DEFAULT_FULL_SOUND, sink.playbacks.getFirst().soundEventId());
    }

    @Test
    void disabledOrBlankAudioDoesNotEmit() throws Exception {
        RecordingSink sink = new RecordingSink();
        MountedFlightLaunchAudioService service = new MountedFlightLaunchAudioService(sink);
        TwMountedFlightConfig disabled = TwMountedFlightConfig.defaultConfig();
        setField(disabled.getAudio(), "enabled", false);

        service.tick(primedFlight(), chargingInput(1000L, true), input(0L, true), output(false),
                disabled, transform(1.0, 2.0, 3.0), 1000L, null);

        TwMountedFlightConfig blank = TwMountedFlightConfig.defaultConfig();
        setField(blank.getAudio(), "launchChargeSoundEvent", "");
        MountedFlightComponent flight = new MountedFlightComponent();
        service.tick(flight, chargingInput(1000L, true), input(0L, true), output(false),
                blank, transform(1.0, 2.0, 3.0), 1000L, null);

        assertTrue(sink.playbacks.isEmpty());
        assertEquals(1600L, flight.getNextLaunchChargeAudioAtMs());
    }

    private static MountedFlightComponent primedFlight() {
        MountedFlightComponent flight = new MountedFlightComponent();
        flight.setNextLaunchChargeAudioAtMs(1234L);
        flight.setLaunchFullChargeAudioPlayed(true);
        return flight;
    }

    private static MountedFlightInputComponent chargingInput(long startedAtMs, boolean onGround) {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        input.beginLaunchCharge(startedAtMs);
        input.setOnGround(onGround);
        return input;
    }

    private static MountedFlightController.Input input(long launchHoldMs, boolean onGround) {
        return new MountedFlightController.Input(
                0.0, 0.0, 0.0, false, false, false, false, onGround,
                0.25, 0.0, true, true, true, launchHoldMs
        );
    }

    private static MountedFlightController.Output output(boolean launchApplied) {
        return new MountedFlightController.Output(
                launchApplied ? MountedFlightMode.FORWARD_FLIGHT : MountedFlightMode.GROUNDED,
                0.0, 0.0, 0.0, 0L, 0L, 0L, 0.0, 0.0, launchApplied,
                false, false, launchApplied, launchApplied ? 1.0 : 0.0,
                false, false, 0.0, 0.0, 0.0
        );
    }

    private static TransformComponent transform(double x, double y, double z) {
        return new TransformComponent(new Vector3d(x, y, z), new Rotation3f());
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private record Playback(String soundEventId, double x, double y, double z, float volume, float pitch) {
    }

    private static final class RecordingSink implements MountedFlightLaunchAudioService.PlaybackSink {
        private final List<Playback> playbacks = new ArrayList<>();

        @Override
        public boolean play(String soundEventId, double x, double y, double z, float volume, float pitch,
                            com.hypixel.hytale.component.ComponentAccessor<
                                    com.hypixel.hytale.server.core.universe.world.storage.EntityStore> accessor) {
            playbacks.add(new Playback(soundEventId, x, y, z, volume, pitch));
            return true;
        }

        private long count(String soundEventId) {
            return playbacks.stream().filter(playback -> soundEventId.equals(playback.soundEventId())).count();
        }
    }
}
