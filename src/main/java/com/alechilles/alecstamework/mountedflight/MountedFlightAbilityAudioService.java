package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightAudioSettings;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;

/** Emits one-shot positional audio after accepted mounted-flight maneuvers. */
final class MountedFlightAbilityAudioService {
    private final PlaybackSink playbackSink;

    MountedFlightAbilityAudioService() {
        this(new MountedFlightLaunchAudioEmitter()::play);
    }

    MountedFlightAbilityAudioService(@Nonnull PlaybackSink playbackSink) {
        this.playbackSink = playbackSink;
    }

    void emitApplied(@Nonnull MountedFlightController.Output output,
                     @Nonnull TwMountedFlightConfig config,
                     @Nullable TransformComponent transform,
                     @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        MountedFlightAudioSettings audio = config.getAudio();
        if (!audio.isEnabled() || transform == null || transform.getPosition() == null) return;

        Vector3d position = transform.getPosition();
        if (output.jumpApplied()) {
            play(audio.getUpwardFlapSoundEvent(), position, componentAccessor);
        }
        if (output.boostApplied()) {
            play(audio.getForwardBoostSoundEvent(), position, componentAccessor);
        }
        if (output.airbrakeApplied()) {
            play(audio.getAirbrakeSoundEvent(), position, componentAccessor);
        }
    }

    private void play(@Nonnull String soundEventId,
                      @Nonnull Vector3d position,
                      @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        MountedFlightAudioPlayback.play(
                playbackSink,
                soundEventId,
                position,
                1.0F,
                1.0F,
                componentAccessor
        );
    }

    @FunctionalInterface
    interface PlaybackSink extends MountedFlightAudioPlayback.PlaybackSink {
    }
}
