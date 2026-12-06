package com.alechilles.alecstamework.avatarflight;

import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.npc.progression.CompanionLevelingService;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import javax.annotation.Nonnull;

/**
 * What a flight does each tick besides moving, for a flight whose body is the source NPC:
 * particles, sounds, trails, flight XP and activity events.
 *
 * <p>Call it on the world thread after {@link AvatarFlightMovementSystem#simulate} and before
 * the flight component is written back, because the timers of these effects live on that
 * component.</p>
 */
public final class AvatarFlightTickEffects {
    private final AvatarFlightBoostVfxService boostVfx = new AvatarFlightBoostVfxService();
    private final AvatarFlightAbilityAudioService abilityAudio = new AvatarFlightAbilityAudioService();
    private final AvatarFlightFlapAudioService flapAudio = new AvatarFlightFlapAudioService();
    private final AvatarFlightLaunchVfxService launchVfx = new AvatarFlightLaunchVfxService();
    private final AvatarFlightLaunchAudioService launchAudio = new AvatarFlightLaunchAudioService();
    private final AvatarFlightTrailService trails = new AvatarFlightTrailService();
    private final AvatarFlightExperienceService experience = new AvatarFlightExperienceService();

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
    public boolean tick(@Nonnull AvatarFlightComponent flight,
                        @Nonnull AvatarFlightInputComponent input,
                        @Nonnull AvatarFlightController.Input controllerInput,
                        @Nonnull AvatarFlightController.Output output,
                        @Nonnull TwAvatarFlightConfig config,
                        @Nonnull AvatarFlightMountSessionComponent session,
                        @Nonnull AvatarFlightSourceComponent source,
                        @Nonnull Ref<EntityStore> bodyRef,
                        @Nonnull TransformComponent bodyTransform,
                        boolean drawTrails,
                        @Nonnull Ref<EntityStore> riderRef,
                        @Nonnull UUID riderUuid,
                        @Nonnull Store<EntityStore> store,
                        @Nonnull CommandBuffer<EntityStore> commandBuffer,
                        long now) {
        if (AvatarFlightMovementSystem.hasAcceptedActionInterest(output)) {
            AvatarFlightMovementSystem.publishAcceptedActions(output, riderUuid, flight.getConfigId());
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

    private void awardFlightXp(@Nonnull AvatarFlightComponent flight,
                               @Nonnull AvatarFlightController.Output output,
                               @Nonnull TwAvatarFlightConfig movementConfig,
                               @Nonnull AvatarFlightMountSessionComponent session,
                               @Nonnull AvatarFlightSourceComponent source,
                               @Nonnull Ref<EntityStore> bodyRef,
                               @Nonnull UUID riderUuid,
                               @Nonnull Store<EntityStore> store,
                               @Nonnull CommandBuffer<EntityStore> commandBuffer,
                               long now) {
        AvatarFlightMovementSystem.FlightXpSourceResolution resolution =
                AvatarFlightMovementSystem.resolveValidatedFlightXpSource(session, bodyRef, source,
                        riderUuid.toString(), store.getExternalData().getWorld().getName());
        boolean sourceValid = resolution != null;
        String roleId = sourceValid ? resolution.originalRoleId() : null;
        TwLevelingConfig leveling = roleId == null ? null : TwLevelingConfig.resolveForRole(roleId);
        AvatarFlightExperienceService.Result result = experience.tick(
                new AvatarFlightExperienceService.State(
                        flight.getFlightXpQualifiedSeconds(),
                        flight.getFlightXpWindowAwardedXp(),
                        flight.getFlightXpWindowStartedAtMs(),
                        flight.getFlightXpLastSampleAtMs()),
                leveling == null ? null : leveling.getXpSources().getFlight(),
                !movementConfig.isUnderwater()
                        && AvatarFlightMovementSystem.qualifiesForFlightXp(output, sourceValid),
                now);
        AvatarFlightMovementSystem.applyFlightXpState(flight, result.state());
        if (result.awardedXp() > 0.0d && sourceValid) {
            AvatarFlightMovementSystem.awardQualifiedFlightXp(resolution.recipient(), roleId,
                    result.awardedXp(),
                    (recipient, roleIdHint, bucket, amount) -> CompanionLevelingService.awardXp(
                            recipient, store, commandBuffer, roleIdHint, bucket, amount));
        }
    }
}
