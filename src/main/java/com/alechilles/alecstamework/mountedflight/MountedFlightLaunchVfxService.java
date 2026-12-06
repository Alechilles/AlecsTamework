package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.assets.MountedFlightVfxSettings;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Locale;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;

/**
 * Converts launch charge/release state into bounded world-space particle emissions.
 */
public final class MountedFlightLaunchVfxService {

    @FunctionalInterface
    interface EmissionSink {
        boolean emit(String systemId, double x, double y, double z, float yaw, float scale,
                     float maxDurationSeconds, Ref<EntityStore> ownerRef,
                     ComponentAccessor<EntityStore> componentAccessor);
    }

    private final EmissionSink emissionSink;

    public MountedFlightLaunchVfxService() {
        this(new MountedFlightParticleEmitter()::emit);
    }

    MountedFlightLaunchVfxService(@Nonnull EmissionSink emissionSink) {
        this.emissionSink = emissionSink;
    }

    public void tick(@Nonnull MountedFlightComponent flight,
                     @Nullable MountedFlightInputComponent input,
                     @Nonnull MountedFlightController.Input controllerInput,
                     @Nonnull MountedFlightController.Output output,
                     @Nonnull TwMountedFlightConfig config,
                     @Nullable TransformComponent transform,
                     long nowMs,
                     @Nullable Ref<EntityStore> ownerRef,
                     @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        MountedFlightVfxSettings vfx = config.getVfx();
        if (!config.getLaunch().isEnabled() || !vfx.isEnabled()) {
            flight.clearLaunchVfxState();
            return;
        }

        long releasedHoldMs = controllerInput.launchHoldMs();
        if (releasedHoldMs > 0L) {
            emitRelease(flight, output, config, vfx, transform, controllerInput.yawRadians(),
                    releasedHoldMs, ownerRef, componentAccessor);
            flight.clearLaunchVfxState();
            return;
        }

        if (input == null || !input.isLaunchCharging()) {
            flight.clearLaunchVfxState();
            return;
        }
        if (!input.isOnGround() || transform == null || transform.getPosition() == null) {
            return;
        }

        Vector3d position = transform.getPosition();
        flight.captureLaunchVfxOrigin(
                position.x,
                position.y + vfx.getGroundOffsetY(),
                position.z,
                controllerInput.yawRadians()
        );
        if (!vfx.isLaunchChargeEnabled() || !isPulseDue(flight, nowMs)) return;

        long heldMs = Math.max(0L, nowMs - input.getLaunchChargeStartedAtMs());
        double progress = MountedFlightLaunchVfxMath.chargeProgress(heldMs, config.getLaunch().getMaxChargeMs());
        boolean emitted = emissionSink.emit(
                vfx.getLaunchChargeParticleSystem(),
                flight.getLaunchVfxOriginX(),
                flight.getLaunchVfxOriginY(),
                flight.getLaunchVfxOriginZ(),
                (float) flight.getLaunchVfxYawRadians(),
                (float) MountedFlightLaunchVfxMath.pulseScale(vfx, progress),
                vfx.getMaxDurationSeconds(),
                ownerRef,
                componentAccessor
        );
        logEmission(config, vfx.getLaunchChargeParticleSystem(), flight, emitted,
                MountedFlightLaunchVfxMath.pulseScale(vfx, progress));
        flight.setNextLaunchChargeVfxAtMs(
                nowMs + MountedFlightLaunchVfxMath.pulseIntervalMs(vfx, progress)
        );
    }

    private void emitRelease(@Nonnull MountedFlightComponent flight,
                             @Nonnull MountedFlightController.Output output,
                             @Nonnull TwMountedFlightConfig config,
                             @Nonnull MountedFlightVfxSettings vfx,
                             @Nullable TransformComponent transform,
                             double yawRadians,
                             long holdMs,
                             @Nullable Ref<EntityStore> ownerRef,
                             @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        if (!flight.isLaunchVfxOriginValid() && !captureFallbackOrigin(flight, transform, vfx, yawRadians)) return;
        if (!output.launchApplied()) {
            if (vfx.isLaunchCancelEnabled()) {
                emit(flight, config, vfx.getLaunchCancelParticleSystem(), vfx.getLaunchCancelScale(), vfx,
                        ownerRef, componentAccessor);
            }
            return;
        }
        if (!vfx.isLaunchReleaseEnabled()) return;
        MountedFlightLaunchVfxMath.ReleaseTier tier =
                MountedFlightLaunchVfxMath.releaseTier(config.getLaunch(), vfx, holdMs);
        switch (tier) {
            case PARTIAL -> emit(flight, config, vfx.getLaunchReleasePartialParticleSystem(),
                    vfx.getLaunchReleasePartialScale(), vfx, ownerRef, componentAccessor);
            case MID -> emit(flight, config, vfx.getLaunchReleaseMidParticleSystem(),
                    vfx.getLaunchReleaseMidScale(), vfx, ownerRef, componentAccessor);
            case FULL -> emit(flight, config, vfx.getLaunchReleaseFullParticleSystem(),
                    vfx.getLaunchReleaseFullScale(), vfx, ownerRef, componentAccessor);
        }
    }

    private static boolean captureFallbackOrigin(@Nonnull MountedFlightComponent flight,
                                                 @Nullable TransformComponent transform,
                                                 @Nonnull MountedFlightVfxSettings vfx,
                                                 double yawRadians) {
        if (transform == null || transform.getPosition() == null) return false;
        Vector3d position = transform.getPosition();
        flight.captureLaunchVfxOrigin(
                position.x,
                position.y + vfx.getGroundOffsetY(),
                position.z,
                yawRadians
        );
        return true;
    }

    private void emit(@Nonnull MountedFlightComponent flight,
                      @Nonnull TwMountedFlightConfig config,
                      @Nonnull String systemId,
                      double scale,
                      @Nonnull MountedFlightVfxSettings vfx,
                      @Nullable Ref<EntityStore> ownerRef,
                      @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        boolean emitted = emissionSink.emit(
                systemId,
                flight.getLaunchVfxOriginX(),
                flight.getLaunchVfxOriginY(),
                flight.getLaunchVfxOriginZ(),
                (float) flight.getLaunchVfxYawRadians(),
                (float) scale,
                vfx.getMaxDurationSeconds(),
                ownerRef,
                componentAccessor
        );
        logEmission(config, systemId, flight, emitted, scale);
    }

    private static void logEmission(@Nullable TwMountedFlightConfig config,
                                    @Nonnull String systemId,
                                    @Nonnull MountedFlightComponent flight,
                                    boolean emitted,
                                    double scale) {
        if (config == null || !config.getDebug().isLogControllerTicks()) return;
        Tamework plugin = Tamework.getInstance();
        if (plugin == null || !plugin.isDebugMountedFlightEnabled() || plugin.getLogger() == null) return;
        plugin.getLogger().at(Level.INFO).log(String.format(
                Locale.ROOT,
                "TameworkMountedFlight debug: launchVfx config=%s system=%s emitted=%s position=%.2f/%.2f/%.2f scale=%.2f",
                config.getId(),
                systemId,
                emitted,
                flight.getLaunchVfxOriginX(),
                flight.getLaunchVfxOriginY(),
                flight.getLaunchVfxOriginZ(),
                scale
        ));
    }

    private static boolean isPulseDue(@Nonnull MountedFlightComponent flight, long nowMs) {
        return flight.getNextLaunchChargeVfxAtMs() == 0L || nowMs >= flight.getNextLaunchChargeVfxAtMs();
    }
}
