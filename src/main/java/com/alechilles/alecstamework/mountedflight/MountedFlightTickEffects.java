package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.activity.ActivityRuntime;
import com.alechilles.alecstamework.api.ActivityIds;
import com.alechilles.alecstamework.api.CompanionXpSource;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.npc.progression.CompanionLevelingService;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * What a flight does each tick besides moving, for a flight whose body is the source NPC:
 * particles, sounds, trails, flight XP and activity events.
 *
 * <p>Call it on the world thread after {@link MountedFlightSimulation#simulate} and before
 * the flight component is written back, because the timers of these effects live on that
 * component.</p>
 */
public final class MountedFlightTickEffects {
    private final MountedFlightBoostVfxService boostVfx = new MountedFlightBoostVfxService();
    private final MountedFlightAbilityAudioService abilityAudio = new MountedFlightAbilityAudioService();
    private final MountedFlightFlapAudioService flapAudio = new MountedFlightFlapAudioService();
    private final MountedFlightLaunchVfxService launchVfx = new MountedFlightLaunchVfxService();
    private final MountedFlightLaunchAudioService launchAudio = new MountedFlightLaunchAudioService();
    private final MountedFlightTrailService trails = new MountedFlightTrailService();
    private final MountedFlightExperienceService experience = new MountedFlightExperienceService();

    /**
     * Runs one tick of effects.
     *
     * @param bodyRef       the flying NPC: particles and sounds come from its position, trails
     *                      are drawn on its model, and it earns the flight XP
     * @param bodyTransform the body's transform
     * @param drawTrails    false to leave the body's model alone. Trails rewrite the model, so
     *                      pass true only for a model the end of the flight rebuilds.
     * @param riderRef      the player flying the body, who always receives the particles
     * @return true when this tick queued a new model for the body
     */
    public boolean tick(@Nonnull MountedFlightComponent flight,
                        @Nonnull MountedFlightInputComponent input,
                        @Nonnull MountedFlightController.Input controllerInput,
                        @Nonnull MountedFlightController.Output output,
                        @Nonnull TwMountedFlightConfig config,
                        @Nonnull MountedFlightMountSessionComponent session,
                        @Nonnull MountedFlightSourceComponent source,
                        @Nonnull Ref<EntityStore> bodyRef,
                        @Nonnull TransformComponent bodyTransform,
                        boolean drawTrails,
                        @Nonnull Ref<EntityStore> riderRef,
                        @Nonnull UUID riderUuid,
                        @Nonnull Store<EntityStore> store,
                        @Nonnull CommandBuffer<EntityStore> commandBuffer,
                        long now) {
        if (hasAcceptedActionInterest(output)) {
            publishAcceptedActions(output, riderUuid, flight.getConfigId());
        }
        awardFlightXp(flight, output, config, session, source, bodyRef, riderUuid, store, commandBuffer, now);
        boostVfx.emitApplied(output, config, bodyTransform, controllerInput.yawRadians(), riderRef, commandBuffer);
        abilityAudio.emitApplied(output, config, bodyTransform, commandBuffer);
        flapAudio.tick(flight, output, config, bodyTransform, now, commandBuffer);
        launchVfx.tick(flight, input, controllerInput, output, config, bodyTransform, now, riderRef,
                commandBuffer);
        launchAudio.tick(flight, input, controllerInput, output, config, bodyTransform, now, commandBuffer);
        if (!drawTrails) {
            return false;
        }
        String trailBefore = flight.getActiveTrailRootInteraction();
        trails.tick(flight, output, config, now, bodyRef, commandBuffer);
        return !trailBefore.equals(flight.getActiveTrailRootInteraction());
    }

    private void awardFlightXp(@Nonnull MountedFlightComponent flight,
                               @Nonnull MountedFlightController.Output output,
                               @Nonnull TwMountedFlightConfig movementConfig,
                               @Nonnull MountedFlightMountSessionComponent session,
                               @Nonnull MountedFlightSourceComponent source,
                               @Nonnull Ref<EntityStore> bodyRef,
                               @Nonnull UUID riderUuid,
                               @Nonnull Store<EntityStore> store,
                               @Nonnull CommandBuffer<EntityStore> commandBuffer,
                               long now) {
        FlightXpSourceResolution resolution =
                resolveValidatedFlightXpSource(session, bodyRef, source,
                        riderUuid.toString(), store.getExternalData().getWorld().getName());
        boolean sourceValid = resolution != null;
        String roleId = sourceValid ? resolution.originalRoleId() : null;
        TwLevelingConfig leveling = roleId == null ? null : TwLevelingConfig.resolveForRole(roleId);
        MountedFlightExperienceService.Result result = experience.tick(
                new MountedFlightExperienceService.State(
                        flight.getFlightXpQualifiedSeconds(),
                        flight.getFlightXpWindowAwardedXp(),
                        flight.getFlightXpWindowStartedAtMs(),
                        flight.getFlightXpLastSampleAtMs()),
                leveling == null ? null : leveling.getXpSources().getFlight(),
                qualifiesForFlightXp(output, sourceValid),
                now);
        applyFlightXpState(flight, result.state());
        if (result.awardedXp() > 0.0d && sourceValid) {
            awardQualifiedFlightXp(resolution.recipient(), roleId,
                    result.awardedXp(),
                    (recipient, roleIdHint, bucket, amount) -> CompanionLevelingService.awardXp(
                            recipient, store, commandBuffer, roleIdHint, bucket, amount));
        }
    }

    static boolean hasAcceptedActionInterest(
            @Nonnull MountedFlightController.Output output
    ) {
        return (output.launchApplied()
                && ActivityRuntime.hasMountedFlightInterest(
                        ActivityIds.FLIGHT_LAUNCH))
                || (output.jumpApplied()
                && ActivityRuntime.hasMountedFlightInterest(
                        ActivityIds.FLIGHT_FLAP))
                || (output.boostApplied()
                && ActivityRuntime.hasMountedFlightInterest(
                        ActivityIds.FLIGHT_BOOST))
                || (output.airbrakeApplied()
                && ActivityRuntime.hasMountedFlightInterest(
                        ActivityIds.FLIGHT_AIRBRAKE));
    }

    static void publishAcceptedActions(
            @Nonnull MountedFlightController.Output output,
            @Nullable UUID playerId,
            @Nullable String flightConfigId
    ) {
        if (output.launchApplied()) {
            ActivityRuntime.publishMountedFlight(
                    ActivityIds.FLIGHT_LAUNCH,
                    playerId, flightConfigId, null, null);
        }
        if (output.jumpApplied()) {
            ActivityRuntime.publishMountedFlight(
                    ActivityIds.FLIGHT_FLAP,
                    playerId, flightConfigId, null, null);
        }
        if (output.boostApplied()) {
            ActivityRuntime.publishMountedFlight(
                    ActivityIds.FLIGHT_BOOST,
                    playerId, flightConfigId, null, null);
        }
        if (output.airbrakeApplied()) {
            ActivityRuntime.publishMountedFlight(
                    ActivityIds.FLIGHT_AIRBRAKE,
                    playerId, flightConfigId, null, null);
        }
    }

    static boolean qualifiesForFlightXp(@Nonnull MountedFlightController.Output output, boolean sourceValid) {
        return output.applyVelocity() && output.fastFlight() && sourceValid;
    }

    static boolean hasValidFlightXpSource(@Nullable MountedFlightMountSessionComponent session,
                                          @Nullable MountedFlightSourceComponent source,
                                          @Nullable String playerUuid,
                                          @Nullable String activeWorld,
                                          boolean sourceRefValid) {
        return session != null
                && source != null
                && sourceRefValid
                && session.getPhase() == MountedFlightMountPhase.ACTIVE
                && source.getPhase() == MountedFlightMountPhase.ACTIVE
                && MountedFlightRuntimeEpoch.isCurrent(session.getRuntimeEpoch())
                && MountedFlightRuntimeEpoch.isCurrent(source.getRuntimeEpoch())
                && playerUuid != null
                && playerUuid.equals(source.getRiderUuid())
                && activeWorld != null
                && activeWorld.equals(session.getSourceWorld())
                && !session.getSourceNpcUuid().isBlank();
    }

    @Nullable
    static FlightXpSourceResolution resolveValidatedFlightXpSource(
            @Nullable MountedFlightMountSessionComponent session,
            @Nonnull Ref<EntityStore> sourceRef,
            @Nullable MountedFlightSourceComponent source,
            @Nullable String playerUuid,
            @Nullable String activeWorld) {
        if (!hasValidFlightXpSource(session, source, playerUuid, activeWorld, true)) {
            return null;
        }
        return new FlightXpSourceResolution(sourceRef, source.getOriginalRoleId());
    }

    static void awardQualifiedFlightXp(@Nonnull Ref<EntityStore> sourceRef,
                                       @Nonnull String originalRoleId,
                                       double amount,
                                       @Nonnull FlightXpAwardSink awardSink) {
        if (amount > 0.0d && !originalRoleId.isBlank()) {
            awardSink.award(sourceRef, originalRoleId, CompanionXpSource.MOUNTED_FLIGHT, amount);
        }
    }

    @FunctionalInterface
    interface FlightXpAwardSink {
        void award(@Nonnull Ref<EntityStore> recipient,
                   @Nonnull String roleIdHint,
                   @Nonnull CompanionXpSource source,
                   double amount);
    }

    record FlightXpSourceResolution(@Nonnull Ref<EntityStore> recipient,
                                    @Nonnull String originalRoleId) {
    }

    static void applyFlightXpState(@Nonnull MountedFlightComponent flight,
                                   @Nonnull MountedFlightExperienceService.State state) {
        flight.setFlightXpQualifiedSeconds(state.qualifiedSeconds());
        flight.setFlightXpWindowAwardedXp(state.windowAwardedXp());
        flight.setFlightXpWindowStartedAtMs(state.windowStartedAtMs());
        flight.setFlightXpLastSampleAtMs(state.lastSampleAtMs());
    }
}
