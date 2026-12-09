package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightLaunchSettings;
import com.alechilles.alecstamework.config.assets.MountedFlightVfxSettings;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Pure cadence, scale, and release-tier math for launch particle presentation.
 */
public final class MountedFlightLaunchVfxMath {

    public enum ReleaseTier {
        PARTIAL,
        MID,
        FULL
    }

    private MountedFlightLaunchVfxMath() {
    }

    public static double chargeProgress(long heldMs, long maxChargeMs) {
        if (maxChargeMs <= 0L) return heldMs > 0L ? 1.0 : 0.0;
        return MountedFlightLaunchCurve.clamp01((double) Math.max(0L, heldMs) / maxChargeMs);
    }

    public static long pulseIntervalMs(@Nullable MountedFlightVfxSettings settings, double progress) {
        MountedFlightVfxSettings resolved = settings == null ? new MountedFlightVfxSettings() : settings;
        double interval = MountedFlightLaunchCurve.interpolate(
                resolved.getLaunchChargeEarlyIntervalMs(),
                resolved.getLaunchChargeFullIntervalMs(),
                progress
        );
        return Math.max(1L, Math.round(interval));
    }

    public static double pulseScale(@Nullable MountedFlightVfxSettings settings, double progress) {
        MountedFlightVfxSettings resolved = settings == null ? new MountedFlightVfxSettings() : settings;
        return MountedFlightLaunchCurve.interpolate(
                resolved.getLaunchChargeMinScale(),
                resolved.getLaunchChargeMaxScale(),
                progress
        );
    }

    @Nonnull
    public static ReleaseTier releaseTier(@Nullable MountedFlightLaunchSettings launch,
                                          @Nullable MountedFlightVfxSettings vfx,
                                          long holdMs) {
        MountedFlightVfxSettings resolved = vfx == null ? new MountedFlightVfxSettings() : vfx;
        double charge = MountedFlightLaunchCurve.charge(launch, holdMs);
        if (charge >= resolved.getLaunchReleaseFullThreshold()) return ReleaseTier.FULL;
        if (charge >= resolved.getLaunchReleaseMidThreshold()) return ReleaseTier.MID;
        return ReleaseTier.PARTIAL;
    }
}
