package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightAudioSettings;
import javax.annotation.Nullable;

/**
 * Pure cadence, volume, and pitch interpolation for launch-charge audio.
 */
public final class MountedFlightLaunchAudioMath {
    private MountedFlightLaunchAudioMath() {
    }

    public static long pulseIntervalMs(@Nullable MountedFlightAudioSettings settings, double progress) {
        MountedFlightAudioSettings resolved = settings == null ? new MountedFlightAudioSettings() : settings;
        return Math.max(1L, Math.round(MountedFlightLaunchCurve.interpolate(
                resolved.getLaunchChargeEarlyIntervalMs(),
                resolved.getLaunchChargeFullIntervalMs(),
                progress
        )));
    }

    public static float pulseVolume(@Nullable MountedFlightAudioSettings settings, double progress) {
        MountedFlightAudioSettings resolved = settings == null ? new MountedFlightAudioSettings() : settings;
        return (float) MountedFlightLaunchCurve.interpolate(
                resolved.getLaunchChargeMinVolume(),
                resolved.getLaunchChargeMaxVolume(),
                progress
        );
    }

    public static float pulsePitch(@Nullable MountedFlightAudioSettings settings, double progress) {
        MountedFlightAudioSettings resolved = settings == null ? new MountedFlightAudioSettings() : settings;
        return (float) MountedFlightLaunchCurve.interpolate(
                resolved.getLaunchChargeMinPitch(),
                resolved.getLaunchChargeMaxPitch(),
                progress
        );
    }
}
