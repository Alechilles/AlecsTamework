package com.alechilles.alecstamework.avatarflight;

import com.alechilles.alecstamework.activity.ActivityRuntime;
import com.alechilles.alecstamework.api.ActivityIds;
import com.alechilles.alecstamework.api.CompanionXpSource;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.npc.progression.CompanionLevelingService;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.SavedMovementStates;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesSystems;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSystems;
import com.hypixel.hytale.server.core.modules.entity.system.ModelSystems;
import com.hypixel.hytale.server.core.modules.entity.system.TransformSystems;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.modules.physics.systems.IVelocityModifyingSystem;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;

/**
 * Applies avatar-flight controller velocity to transformed player entities.
 */
public final class AvatarFlightMovementSystem
        extends EntityTickingSystem<EntityStore>
        implements IVelocityModifyingSystem {
    private final ComponentType<EntityStore, AvatarFlightComponent> flightType;
    private final ComponentType<EntityStore, AvatarFlightInputComponent> inputType;
    private final ComponentType<EntityStore, AvatarFlightMountSessionComponent> mountSessionType;
    private final ComponentType<EntityStore, AvatarFlightSourceComponent> mountSourceType;
    private final ComponentType<EntityStore, UUIDComponent> uuidType;
    private final ComponentType<EntityStore, Velocity> velocityType;
    private final ComponentType<EntityStore, MovementStatesComponent> movementStatesType;
    private final ComponentType<EntityStore, HeadRotation> headRotationType;
    private final ComponentType<EntityStore, TransformComponent> transformType;
    private final Query<EntityStore> query;
    private final AvatarFlightDebugLogService debugLogService = new AvatarFlightDebugLogService();
    private final AvatarFlightAnimationService animationService = new AvatarFlightAnimationService();
    private final AvatarFlightBoostVfxService boostVfxService = new AvatarFlightBoostVfxService();
    private final AvatarFlightAbilityAudioService abilityAudioService = new AvatarFlightAbilityAudioService();
    private final AvatarFlightFlapAudioService flapAudioService = new AvatarFlightFlapAudioService();
    private final AvatarFlightLaunchVfxService launchVfxService = new AvatarFlightLaunchVfxService();
    private final AvatarFlightLaunchAudioService launchAudioService = new AvatarFlightLaunchAudioService();
    private final AvatarFlightTrailService trailService = new AvatarFlightTrailService();
    private final AvatarFlightGroundMovementService groundMovementService =
            new AvatarFlightGroundMovementService();
    private final AvatarFlightExperienceService experienceService = new AvatarFlightExperienceService();
    private final Set<Dependency<EntityStore>> dependencies = Set.of(
            new SystemDependency<>(Order.AFTER, PlayerSystems.ProcessPlayerInput.class),
            new SystemDependency<>(Order.AFTER, MovementStatesSystems.TickingSystem.class),
            new SystemDependency<>(Order.BEFORE, ModelSystems.AnimationEntityTrackerUpdate.class),
            new SystemDependency<>(Order.BEFORE, TransformSystems.EntityTrackerUpdate.class)
    );

    public AvatarFlightMovementSystem(
            @Nonnull ComponentType<EntityStore, AvatarFlightComponent> flightType,
            @Nonnull ComponentType<EntityStore, AvatarFlightInputComponent> inputType,
            @Nonnull ComponentType<EntityStore, AvatarFlightMountSessionComponent> mountSessionType,
            @Nonnull ComponentType<EntityStore, AvatarFlightSourceComponent> mountSourceType,
            @Nonnull ComponentType<EntityStore, UUIDComponent> uuidType,
            @Nullable ComponentType<EntityStore, Velocity> velocityType,
            @Nonnull ComponentType<EntityStore, MovementStatesComponent> movementStatesType,
            @Nonnull ComponentType<EntityStore, HeadRotation> headRotationType,
            @Nonnull ComponentType<EntityStore, TransformComponent> transformType) {
        this.flightType = flightType;
        this.inputType = inputType;
        this.mountSessionType = mountSessionType;
        this.mountSourceType = mountSourceType;
        this.uuidType = uuidType;
        this.velocityType = velocityType == null ? Velocity.getComponentType() : velocityType;
        this.movementStatesType = movementStatesType;
        this.headRotationType = headRotationType;
        this.transformType = transformType;
        this.query = Query.and(flightType, this.velocityType);
    }

    @Override
    public void tick(float dt,
                     int index,
                     @Nonnull ArchetypeChunk<EntityStore> archetypeChunk,
                     @Nonnull Store<EntityStore> store,
                     @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        Ref<EntityStore> ref = archetypeChunk.getReferenceTo(index);
        AvatarFlightComponent flight = archetypeChunk.getComponent(index, flightType);
        Velocity velocity = archetypeChunk.getComponent(index, velocityType);
        // Hybrid flight moves the source NPC instead; its own tick owns the controller.
        if (ref == null || flight == null || velocity == null || flight.isHybrid()) {
            return;
        }
        TwAvatarFlightConfig config = TwAvatarFlightConfig.resolve(flight.getConfigId());
        AvatarFlightInputComponent input = commandBuffer.getComponent(ref, inputType);
        MovementStates movementStates = resolveMovementStates(ref, commandBuffer);
        AvatarFlightController.Input rawControllerInput =
                toControllerInput(input, movementStates, flight, ref, commandBuffer, config);
        if (input != null) {
            commandBuffer.putComponent(ref, inputType, input);
        }
        long now = System.currentTimeMillis();
        AvatarFlightProgressionTuning tuning = resolveProgressionTuning(ref, store, commandBuffer);
        rechargeVigour(flight, config, tuning, rawControllerInput, now);
        AvatarFlightController.Input controllerInput = authorizeVigour(rawControllerInput, flight, config, tuning, now);
        AvatarFlightController.State state = AvatarFlightController.State.from(flight);
        AvatarFlightController.Output output = AvatarFlightController.update(
                state,
                controllerInput,
                config,
                tuning,
                Math.max(0.0, dt),
                now
        );
        if (hasAcceptedActionInterest(output)) {
            UUIDComponent identity = commandBuffer.getComponent(ref, uuidType);
            publishAcceptedActions(
                    output,
                    identity == null ? null : identity.getUuid(),
                    flight.getConfigId());
        }
        awardFlightXp(flight, output, config, ref, store, commandBuffer, now);
        groundMovementService.sync(
                ref,
                commandBuffer,
                flight,
                config.getMovement().getGroundedMoveSpeed(),
                output.mode() == AvatarFlightMode.GROUNDED
                        && controllerInput.onGround()
                        && !controllerInput.inFluid(),
                input != null && input.isLaunchCharging()
        );
        spendAppliedVigour(flight, config, tuning, output, now);
        TransformComponent transform = commandBuffer.getComponent(ref, transformType);
        boostVfxService.emitApplied(
                output,
                config,
                transform,
                controllerInput.yawRadians(),
                ref,
                commandBuffer
        );
        abilityAudioService.emitApplied(output, config, transform, commandBuffer);
        flapAudioService.tick(flight, output, config, transform, now, commandBuffer);
        launchVfxService.tick(
                flight,
                input,
                controllerInput,
                output,
                config,
                transform,
                now,
                ref,
                commandBuffer
        );
        launchAudioService.tick(
                flight,
                input,
                controllerInput,
                output,
                config,
                transform,
                now,
                commandBuffer
        );
        trailService.tick(flight, output, config, now, ref, commandBuffer);
        applyOutput(flight, output);
        boolean applyingVelocity = output.applyVelocity();
        boolean hasFlightVisualOverrides = flight.isClientFlyingSynced() || animationService.hasOverrides(flight);
        boolean suppressingOverlays =
                AvatarFlightAnimationService.shouldSuppressPlayerOverlayAnimations(
                        config, applyingVelocity, hasFlightVisualOverrides);
        boolean groundedMovementIntent = hasGroundedMovementIntent(controllerInput, config);
        syncOwnerClientFlyingState(ref, commandBuffer, flight, applyingVelocity && !config.isUnderwater());
        animationService.tick(
                ref, commandBuffer, flight, config, output, applyingVelocity, suppressingOverlays,
                groundedMovementIntent, controllerInput.inFluid(), now);
        if (applyingVelocity) {
            applyVisualPose(ref, commandBuffer, controllerInput, output);
            velocity.addInstruction(
                    new Vector3d(output.velocityX(), output.velocityY(), output.velocityZ()),
                    null,
                    ChangeVelocityType.Set
            );
            if (config.isUnderwater()) {
                releaseFlightMovementStateForSwimming(ref, commandBuffer);
            } else {
                applyFlightMovementState(ref, commandBuffer, output);
            }
        } else if (hasFlightVisualOverrides) {
            if (controllerInput.inFluid()) {
                releaseFlightMovementStateForSwimming(ref, commandBuffer);
            } else {
                clearFlightMovementState(ref, commandBuffer, controllerInput);
            }
            resetVisualPose(ref, commandBuffer);
        }
        commandBuffer.putComponent(ref, flightType, flight);
        debugLogService.maybeLogControllerTick(
                config,
                flight,
                ref,
                controllerInput,
                output,
                input,
                movementStates,
                applyingVelocity,
                hasFlightVisualOverrides,
                suppressingOverlays
        );
    }

    /**
     * Runs one controller step with the same Vigour recharge, authorisation and spend as the
     * avatar tick, then writes the result into {@code flight}. Hybrid flight uses this; it has no
     * player velocity, XP, VFX, audio or trails.
     */
    @Nonnull
    public static AvatarFlightController.Output simulate(@Nonnull AvatarFlightComponent flight,
                                                        @Nonnull TwAvatarFlightConfig config,
                                                        @Nonnull AvatarFlightProgressionTuning tuning,
                                                        @Nonnull AvatarFlightController.Input rawInput,
                                                        double dt,
                                                        long now) {
        rechargeVigour(flight, config, tuning, rawInput, now);
        AvatarFlightController.Input input = authorizeVigour(rawInput, flight, config, tuning, now);
        AvatarFlightController.Output output = AvatarFlightController.update(
                AvatarFlightController.State.from(flight), input, config, tuning, Math.max(0.0, dt), now);
        spendAppliedVigour(flight, config, tuning, output, now);
        applyOutput(flight, output);
        return output;
    }

    private static void applyOutput(@Nonnull AvatarFlightComponent flight,
                                    @Nonnull AvatarFlightController.Output output) {
        flight.setMode(output.mode());
        flight.setVelocity(output.velocityX(), output.velocityY(), output.velocityZ());
        flight.setNextJumpAtMs(output.nextJumpAtMs());
        flight.setNextBoostAtMs(output.nextBoostAtMs());
        flight.setNextLaunchAtMs(output.nextLaunchAtMs());
        flight.setDiveLoad(output.diveLoad());
        flight.setClimbLoad(output.climbLoad());
        flight.setHudPitchRadians(output.visualPitchRadians());
        flight.setHudTargetSpeedRatio(output.hudTargetSpeedRatio());
    }

    private void awardFlightXp(@Nonnull AvatarFlightComponent flight,
                               @Nonnull AvatarFlightController.Output output,
                               @Nonnull TwAvatarFlightConfig movementConfig,
                               @Nonnull Ref<EntityStore> playerRef,
                               @Nonnull Store<EntityStore> store,
                               @Nonnull CommandBuffer<EntityStore> commandBuffer,
                               long now) {
        AvatarFlightMountSessionComponent session = commandBuffer.getComponent(playerRef, mountSessionType);
        Ref<EntityStore> sourceRef = resolveFlightXpSource(store, session);
        AvatarFlightSourceComponent source = sourceRef == null ? null : store.getComponent(sourceRef, mountSourceType);
        UUIDComponent playerUuid = commandBuffer.getComponent(playerRef, uuidType);
        FlightXpSourceResolution sourceResolution = sourceRef == null || !sourceRef.isValid()
                ? null : resolveValidatedFlightXpSource(
                session,
                sourceRef,
                source,
                playerUuid == null || playerUuid.getUuid() == null ? null : playerUuid.getUuid().toString(),
                store.getExternalData().getWorld().getName()
        );
        boolean sourceValid = sourceResolution != null;
        String roleId = sourceValid ? sourceResolution.originalRoleId() : null;
        TwLevelingConfig config = roleId == null ? null : TwLevelingConfig.resolveForRole(roleId);
        AvatarFlightExperienceService.Result result = experienceService.tick(
                new AvatarFlightExperienceService.State(
                        flight.getFlightXpQualifiedSeconds(),
                        flight.getFlightXpWindowAwardedXp(),
                        flight.getFlightXpWindowStartedAtMs(),
                        flight.getFlightXpLastSampleAtMs()
                ),
                config == null ? null : config.getXpSources().getFlight(),
                !movementConfig.isUnderwater() && qualifiesForFlightXp(output, sourceValid),
                now
        );
        applyFlightXpState(flight, result.state());
        if (result.awardedXp() > 0.0d && sourceValid) {
            awardQualifiedFlightXp(sourceResolution.recipient(), roleId, result.awardedXp(),
                    (recipient, roleIdHint, sourceBucket, amount) -> CompanionLevelingService.awardXp(
                            recipient, store, commandBuffer, roleIdHint, sourceBucket, amount));
        }
    }

    @Nonnull
    private AvatarFlightProgressionTuning resolveProgressionTuning(
            @Nonnull Ref<EntityStore> playerRef,
            @Nonnull Store<EntityStore> store,
            @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        AvatarFlightMountSessionComponent session = commandBuffer.getComponent(playerRef, mountSessionType);
        Ref<EntityStore> sourceRef = resolveFlightXpSource(store, session);
        AvatarFlightSourceComponent source = sourceRef == null ? null : store.getComponent(sourceRef, mountSourceType);
        UUIDComponent playerUuid = commandBuffer.getComponent(playerRef, uuidType);
        FlightXpSourceResolution sourceResolution = sourceRef == null || !sourceRef.isValid()
                ? null : resolveValidatedFlightXpSource(
                session,
                sourceRef,
                source,
                playerUuid == null || playerUuid.getUuid() == null ? null : playerUuid.getUuid().toString(),
                store.getExternalData().getWorld().getName()
        );
        return sourceResolution == null
                ? AvatarFlightProgressionTuning.neutral()
                : AvatarFlightProgressionTuning.resolve(sourceResolution.recipient(), store);
    }

    static boolean qualifiesForFlightXp(@Nonnull AvatarFlightController.Output output, boolean sourceValid) {
        return output.applyVelocity() && output.fastFlight() && sourceValid;
    }

    static boolean hasValidFlightXpSource(@Nullable AvatarFlightMountSessionComponent session,
                                          @Nullable AvatarFlightSourceComponent source,
                                          @Nullable String playerUuid,
                                          @Nullable String activeWorld,
                                          boolean sourceRefValid) {
        return session != null
                && source != null
                && sourceRefValid
                && session.getPhase() == AvatarFlightMountPhase.ACTIVE
                && source.getPhase() == AvatarFlightMountPhase.ACTIVE
                && AvatarFlightRuntimeEpoch.isCurrent(session.getRuntimeEpoch())
                && AvatarFlightRuntimeEpoch.isCurrent(source.getRuntimeEpoch())
                && playerUuid != null
                && playerUuid.equals(source.getRiderUuid())
                && activeWorld != null
                && activeWorld.equals(session.getSourceWorld())
                && !session.getSourceNpcUuid().isBlank();
    }

    @Nullable
    static FlightXpSourceResolution resolveValidatedFlightXpSource(
            @Nullable AvatarFlightMountSessionComponent session,
            @Nonnull Ref<EntityStore> sourceRef,
            @Nullable AvatarFlightSourceComponent source,
            @Nullable String playerUuid,
            @Nullable String activeWorld) {
        if (!hasValidFlightXpSource(session, source, playerUuid, activeWorld, true)) {
            return null;
        }
        return new FlightXpSourceResolution(sourceRef, source.getOriginalRoleId());
    }

    @Nullable
    private static Ref<EntityStore> resolveFlightXpSource(@Nonnull Store<EntityStore> store,
                                                           @Nullable AvatarFlightMountSessionComponent session) {
        String activeWorld = store.getExternalData().getWorld().getName();
        if (session == null || activeWorld == null || !activeWorld.equals(session.getSourceWorld())
                || session.getSourceNpcUuid().isBlank()) {
            return null;
        }
        try {
            Ref<EntityStore> sourceRef = store.getExternalData().getWorld().getEntityRef(
                    UUID.fromString(session.getSourceNpcUuid()));
            return sourceRef != null && sourceRef.isValid() ? sourceRef : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    static void awardQualifiedFlightXp(@Nonnull Ref<EntityStore> sourceRef,
                                       @Nonnull String originalRoleId,
                                       double amount,
                                       @Nonnull FlightXpAwardSink awardSink) {
        if (amount > 0.0d && !originalRoleId.isBlank()) {
            awardSink.award(sourceRef, originalRoleId, CompanionXpSource.AVATAR_FLIGHT, amount);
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

    static void applyFlightXpState(@Nonnull AvatarFlightComponent flight,
                                   @Nonnull AvatarFlightExperienceService.State state) {
        flight.setFlightXpQualifiedSeconds(state.qualifiedSeconds());
        flight.setFlightXpWindowAwardedXp(state.windowAwardedXp());
        flight.setFlightXpWindowStartedAtMs(state.windowStartedAtMs());
        flight.setFlightXpLastSampleAtMs(state.lastSampleAtMs());
    }

    private static void rechargeVigour(@Nonnull AvatarFlightComponent flight,
                                       @Nonnull TwAvatarFlightConfig config,
                                       @Nonnull AvatarFlightProgressionTuning tuning,
                                       @Nonnull AvatarFlightController.Input input,
                                       long now) {
        double horizontalSpeed = AvatarFlightSpeedMetrics.movementSpeed(
                flight.getVelocityX(),
                flight.getVelocityY(),
                flight.getVelocityZ(), config
        );
        AvatarFlightVigourService.Result recharge = AvatarFlightVigourService.recharge(
                new AvatarFlightVigourService.State(
                        initialVigourCharges(flight, config, tuning),
                        flight.getLastVigourUpdateAtMs(),
                        flight.getVigourRechargeBlockedUntilMs()
                ),
                config,
                tuning,
                input.onGround() && !(config.isUnderwater() && input.inFluid()),
                horizontalSpeed,
                now
        );
        applyVigourState(flight, recharge.state());
        flight.setVigourRechargeMode(recharge.mode().name());
    }

    static boolean hasGroundedMovementIntent(@Nonnull AvatarFlightController.Input input,
                                               @Nonnull TwAvatarFlightConfig config) {
        return input.onGround()
                && (Math.abs(input.forwardAxis()) > config.getInput().getForwardDeadzone()
                || Math.abs(input.strafeAxis()) > config.getInput().getStrafeDeadzone());
    }

    @Nonnull
    private static AvatarFlightController.Input authorizeVigour(@Nonnull AvatarFlightController.Input input,
                                                               @Nonnull AvatarFlightComponent flight,
                                                               @Nonnull TwAvatarFlightConfig config,
                                                               long now) {
        return authorizeVigour(input, flight, config, AvatarFlightProgressionTuning.neutral(), now);
    }

    @Nonnull
    private static AvatarFlightController.Input authorizeVigour(@Nonnull AvatarFlightController.Input input,
                                                               @Nonnull AvatarFlightComponent flight,
                                                               @Nonnull TwAvatarFlightConfig config,
                                                               @Nonnull AvatarFlightProgressionTuning tuning,
                                                               long now) {
        if (!AvatarFlightVigourService.isEnabled(config)) {
            return withVigourAuthorization(input, true, true, true);
        }
        double flapCost = config.getVigour().getUpwardFlapCost();
        double boostCost = config.getVigour().getForwardBoostCost() * tuning.forwardBoostCostMultiplier();
        double launchCost = AvatarFlightLaunchCurve.cost(config.getLaunch(), input.launchHoldMs());
        AvatarFlightVigourService.State state = new AvatarFlightVigourService.State(
                flight.getVigourCharges(),
                flight.getLastVigourUpdateAtMs(),
                flight.getVigourRechargeBlockedUntilMs()
        );
        boolean flapAllowed = AvatarFlightVigourService.canSpend(
                state,
                config,
                tuning,
                flapCost
        );
        boolean boostAllowed = AvatarFlightVigourService.canSpend(
                state,
                config,
                tuning,
                boostCost
        );
        boolean launchAllowed = AvatarFlightVigourService.canSpend(
                state,
                config,
                tuning,
                launchCost
        );
        if (!config.isUnderwater() && flapAllowed
                && flapEligibleThisTick(input, flight, now)
                && boostEligibleThisTick(input, flight, now)
                && !AvatarFlightVigourService.canSpend(state, config, tuning, combinedCost(flapCost, boostCost))) {
            boostAllowed = false;
        }
        return withVigourAuthorization(input, flapAllowed, boostAllowed, launchAllowed);
    }

    private static void spendAppliedVigour(@Nonnull AvatarFlightComponent flight,
                                           @Nonnull TwAvatarFlightConfig config,
                                           @Nonnull AvatarFlightController.Output output,
                                           long now) {
        spendAppliedVigour(flight, config, AvatarFlightProgressionTuning.neutral(), output, now);
    }

    private static void spendAppliedVigour(@Nonnull AvatarFlightComponent flight,
                                           @Nonnull TwAvatarFlightConfig config,
                                           @Nonnull AvatarFlightProgressionTuning tuning,
                                           @Nonnull AvatarFlightController.Output output,
                                           long now) {
        if (!AvatarFlightVigourService.isEnabled(config)) {
            return;
        }
        AvatarFlightVigourService.State state = new AvatarFlightVigourService.State(
                flight.getVigourCharges(),
                flight.getLastVigourUpdateAtMs(),
                flight.getVigourRechargeBlockedUntilMs()
        );
        boolean spent = false;
        if (output.jumpApplied()) {
            state = AvatarFlightVigourService.spend(
                    state,
                    config,
                    tuning,
                    config.getVigour().getUpwardFlapCost(),
                    now
            );
            spent = true;
        }
        if (output.boostApplied()) {
            state = AvatarFlightVigourService.spend(
                    state,
                    config,
                    tuning,
                    config.getVigour().getForwardBoostCost() * tuning.forwardBoostCostMultiplier(),
                    now
            );
            spent = true;
        }
        if (output.launchApplied()) {
            state = AvatarFlightVigourService.spend(
                    state,
                    config,
                    tuning,
                    output.launchCost(),
                    now
            );
            spent = true;
        }
        if (!spent) {
            return;
        }
        applyVigourState(flight, state);
        flight.setVigourRechargeMode(AvatarFlightVigourService.RechargeMode.DELAYED.name());
    }

    private static boolean hasAcceptedActionInterest(
            @Nonnull AvatarFlightController.Output output
    ) {
        return (output.launchApplied()
                && ActivityRuntime.hasAvatarFlightInterest(
                        ActivityIds.FLIGHT_LAUNCH))
                || (output.jumpApplied()
                && ActivityRuntime.hasAvatarFlightInterest(
                        ActivityIds.FLIGHT_FLAP))
                || (output.boostApplied()
                && ActivityRuntime.hasAvatarFlightInterest(
                        ActivityIds.FLIGHT_BOOST))
                || (output.airbrakeApplied()
                && ActivityRuntime.hasAvatarFlightInterest(
                        ActivityIds.FLIGHT_AIRBRAKE));
    }

    static void publishAcceptedActions(
            @Nonnull AvatarFlightController.Output output,
            @Nullable UUID playerId,
            @Nullable String flightConfigId
    ) {
        if (output.launchApplied()) {
            ActivityRuntime.publishAvatarFlight(
                    ActivityIds.FLIGHT_LAUNCH,
                    playerId, flightConfigId, null, null);
        }
        if (output.jumpApplied()) {
            ActivityRuntime.publishAvatarFlight(
                    ActivityIds.FLIGHT_FLAP,
                    playerId, flightConfigId, null, null);
        }
        if (output.boostApplied()) {
            ActivityRuntime.publishAvatarFlight(
                    ActivityIds.FLIGHT_BOOST,
                    playerId, flightConfigId, null, null);
        }
        if (output.airbrakeApplied()) {
            ActivityRuntime.publishAvatarFlight(
                    ActivityIds.FLIGHT_AIRBRAKE,
                    playerId, flightConfigId, null, null);
        }
    }

    private static boolean flapEligibleThisTick(@Nonnull AvatarFlightController.Input input,
                                                @Nonnull AvatarFlightComponent flight,
                                                long now) {
        return (input.jump() || input.verticalAxis() > 0.0)
                && cooldownReady(flight.getNextJumpAtMs(), now);
    }

    private static boolean boostEligibleThisTick(@Nonnull AvatarFlightController.Input input,
                                                 @Nonnull AvatarFlightComponent flight,
                                                 long now) {
        return !input.airbrake()
                && input.sprint()
                && cooldownReady(flight.getNextBoostAtMs(), now);
    }

    private static boolean cooldownReady(long nextAtMs, long now) {
        return nextAtMs == 0L || now >= nextAtMs;
    }

    private static double combinedCost(double firstCost, double secondCost) {
        return paidCost(firstCost) + paidCost(secondCost);
    }

    private static double paidCost(double cost) {
        return Double.isNaN(cost) || cost <= 0.0 ? 0.0 : cost;
    }

    @Nonnull
    private static AvatarFlightController.Input withVigourAuthorization(@Nonnull AvatarFlightController.Input input,
                                                                       boolean flapAllowed,
                                                                       boolean boostAllowed,
                                                                       boolean launchAllowed) {
        return new AvatarFlightController.Input(
                input.forwardAxis(),
                input.strafeAxis(),
                input.verticalAxis(),
                input.jump(),
                input.crouch(),
                input.sprint(),
                input.airbrake(),
                input.onGround(),
                input.yawRadians(),
                input.pitchRadians(),
                flapAllowed,
                boostAllowed,
                launchAllowed,
                input.launchHoldMs(),
                input.airbrakeActivated(),
                input.inFluid()
        );
    }

    private static void applyVigourState(@Nonnull AvatarFlightComponent flight,
                                         @Nonnull AvatarFlightVigourService.State state) {
        flight.setVigourCharges(state.charges());
        flight.setLastVigourUpdateAtMs(state.lastUpdateAtMs());
        flight.setVigourRechargeBlockedUntilMs(state.rechargeBlockedUntilMs());
    }

    private static double initialVigourCharges(@Nonnull AvatarFlightComponent flight,
                                               @Nonnull TwAvatarFlightConfig config,
                                               @Nonnull AvatarFlightProgressionTuning tuning) {
        double maxCharges = maxVigourCharges(config, tuning);
        if (!AvatarFlightVigourService.isEnabled(config)) {
            return maxCharges;
        }
        double charges = flight.getVigourCharges();
        if (flight.getLastVigourUpdateAtMs() == 0L && charges <= 0.0) {
            return maxCharges;
        }
        return charges;
    }

    private static double maxVigourCharges(@Nonnull TwAvatarFlightConfig config,
                                           @Nonnull AvatarFlightProgressionTuning tuning) {
        double maxCharges = config.getVigour().getMaxCharges() * tuning.vigourCapacityMultiplier();
        return Double.isFinite(maxCharges) && maxCharges > 0.0 ? maxCharges : 0.0;
    }

    private void syncOwnerClientFlyingState(@Nonnull Ref<EntityStore> ref,
                                            @Nonnull CommandBuffer<EntityStore> commandBuffer,
                                            @Nonnull AvatarFlightComponent flight,
                                            boolean desiredFlying) {
        if (flight.isClientFlyingSynced() != desiredFlying) {
            MovementStatesComponent component = commandBuffer.getComponent(ref, movementStatesType);
            if (component == null || component.getMovementStates() == null) {
                return;
            }
            Player.applyMovementStates(
                    ref,
                    new SavedMovementStates(desiredFlying),
                    component.getMovementStates(),
                    commandBuffer
            );
            flight.setClientFlyingSynced(desiredFlying);
        }
    }

    private void applyFlightMovementState(@Nonnull Ref<EntityStore> ref,
                                          @Nonnull CommandBuffer<EntityStore> commandBuffer,
                                          @Nonnull AvatarFlightController.Output output) {
        MovementStatesComponent component = commandBuffer.getComponent(ref, movementStatesType);
        if (component == null) {
            return;
        }
        MovementStates states = component.getMovementStates();
        states = states == null ? new MovementStates() : new MovementStates(states);
        states.idle = output.horizontalIdle();
        states.horizontalIdle = output.horizontalIdle();
        states.flying = true;
        states.sprinting = false;
        states.walking = false;
        states.running = false;
        states.onGround = false;
        states.jumping = false;
        states.crouching = false;
        states.falling = false;
        states.fallingFar = false;
        component.setMovementStates(states);
        commandBuffer.putComponent(ref, movementStatesType, component);
    }

    private void clearFlightMovementState(@Nonnull Ref<EntityStore> ref,
                                          @Nonnull CommandBuffer<EntityStore> commandBuffer,
                                          @Nonnull AvatarFlightController.Input input) {
        MovementStatesComponent component = commandBuffer.getComponent(ref, movementStatesType);
        if (component == null) {
            return;
        }
        MovementStates states = component.getMovementStates();
        states = states == null ? new MovementStates() : new MovementStates(states);
        states.flying = false;
        states.sprinting = false;
        states.running = false;
        states.walking = false;
        states.jumping = false;
        states.crouching = false;
        states.falling = false;
        states.fallingFar = false;
        states.climbing = false;
        states.mantling = false;
        states.sliding = false;
        states.gliding = false;
        states.idle = true;
        states.horizontalIdle = true;
        states.onGround = input.onGround();
        component.setMovementStates(states);
        commandBuffer.putComponent(ref, movementStatesType, component);
    }

    private void releaseFlightMovementStateForSwimming(@Nonnull Ref<EntityStore> ref,
                                                        @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        MovementStatesComponent component = commandBuffer.getComponent(ref, movementStatesType);
        if (component == null || component.getMovementStates() == null) {
            return;
        }
        MovementStates states = new MovementStates(component.getMovementStates());
        states.flying = false;
        states.gliding = false;
        component.setMovementStates(states);
        commandBuffer.putComponent(ref, movementStatesType, component);
    }

    private void resetVisualPose(@Nonnull Ref<EntityStore> ref,
                                 @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        TransformComponent transform = commandBuffer.getComponent(ref, transformType);
        if (transform != null && transform.getRotation() != null) {
            transform.getRotation().setPitch(0.0f);
            transform.getRotation().setRoll(0.0f);
            commandBuffer.putComponent(ref, transformType, transform);
        }
        HeadRotation headRotation = commandBuffer.getComponent(ref, headRotationType);
        if (headRotation != null && headRotation.getRotation() != null) {
            headRotation.getRotation().setPitch(0.0f);
            headRotation.getRotation().setRoll(0.0f);
            commandBuffer.putComponent(ref, headRotationType, headRotation);
        }
    }

    private void applyVisualPose(@Nonnull Ref<EntityStore> ref,
                                 @Nonnull CommandBuffer<EntityStore> commandBuffer,
                                 @Nonnull AvatarFlightController.Input input,
                                 @Nonnull AvatarFlightController.Output output) {
        TransformComponent transform = commandBuffer.getComponent(ref, transformType);
        if (transform != null && transform.getRotation() != null) {
            transform.getRotation().setYaw((float) input.yawRadians());
            transform.getRotation().setPitch((float) output.visualPitchRadians());
            transform.getRotation().setRoll((float) output.visualRollRadians());
            commandBuffer.putComponent(ref, transformType, transform);
        }
        HeadRotation headRotation = commandBuffer.getComponent(ref, headRotationType);
        if (headRotation != null && headRotation.getRotation() != null) {
            headRotation.getRotation().setYaw((float) input.yawRadians());
            headRotation.getRotation().setPitch((float) output.visualPitchRadians());
            headRotation.getRotation().setRoll((float) output.visualRollRadians());
            commandBuffer.putComponent(ref, headRotationType, headRotation);
        }
    }

    @Nonnull
    private AvatarFlightController.Input toControllerInput(@Nullable AvatarFlightInputComponent input,
                                                           @Nullable MovementStates states,
                                                           @Nonnull AvatarFlightComponent flight,
                                                           @Nonnull Ref<EntityStore> ref,
                                                           @Nonnull CommandBuffer<EntityStore> commandBuffer,
                                                           @Nonnull TwAvatarFlightConfig config) {
        long now = System.currentTimeMillis();
        boolean stale = input == null || input.isStale(now, config.getInput().getIntentTimeoutMs());
        double yaw = stale ? resolveYaw(ref, commandBuffer) : input.getYawRadians();
        double pitch = stale ? resolvePitch(ref, commandBuffer) : input.getPitchRadians();
        boolean onGround = stale ? states == null || states.onGround : input.isOnGround();
        boolean inFluid = states != null && (states.inFluid || states.swimming);
        return buildControllerInput(input, flight, config, stale, yaw, pitch, onGround, inFluid, now);
    }

    /**
     * Builds controller input from the captured input component, consuming its queued intents.
     * {@code stale} means the component has no recent input, so axes and held keys count as idle.
     */
    @Nonnull
    public static AvatarFlightController.Input buildControllerInput(@Nullable AvatarFlightInputComponent input,
                                                                    @Nonnull AvatarFlightComponent flight,
                                                                    @Nonnull TwAvatarFlightConfig config,
                                                                    boolean stale,
                                                                    double yaw,
                                                                    double pitch,
                                                                    boolean onGround,
                                                                    boolean inFluid,
                                                                    long now) {
        stale = stale || input == null;
        if (input != null && config.isUnderwater()) {
            input.cancelLaunchCharge();
        }
        boolean reinsFlap = input != null && input.consumeReinsFlap(
                now,
                Math.round(config.getInput().getIntentTimeoutMs())
        );
        boolean reinsAirbrake = input != null && input.isReinsAirbrakeActive(now);
        boolean reinsAirbrakeActivated = input != null && input.consumeReinsAirbrakeActivation(
                now,
                Math.round(config.getInput().getIntentTimeoutMs())
        );
        boolean reinsBoost = input != null && input.consumeReinsBoost(
                now,
                Math.round(config.getInput().getIntentTimeoutMs())
        );
        boolean sprintBoost = input != null && input.consumeSprintBoost(
                now,
                Math.round(config.getInput().getIntentTimeoutMs())
        );
        boolean launchRelease = input != null && input.consumeLaunchRelease(
                now,
                Math.round(config.getInput().getIntentTimeoutMs())
        );
        long launchHoldMs = launchRelease && input != null ? input.getLaunchHoldMs() : 0L;
        boolean activeFlight = flight.getMode() != AvatarFlightMode.GROUNDED;
        boolean itemFlightStart = reinsFlap || reinsBoost;
        boolean jumpIntent = config.isUnderwater() ? !stale && input.isJumping() : activeFlight
                ? reinsFlap || (!stale && input.isJumping())
                : reinsFlap;
        boolean boostIntent = reinsBoost || ((activeFlight || config.isUnderwater()) && sprintBoost);
        AvatarFlightController.Input controllerInput = new AvatarFlightController.Input(
                stale ? 0.0 : input.getForwardAxis(),
                stale ? 0.0 : input.getStrafeAxis(),
                stale ? 0.0 : input.getVerticalAxis(),
                jumpIntent,
                !stale && input.isCrouching(),
                boostIntent,
                reinsAirbrake,
                onGround && !itemFlightStart,
                yaw,
                pitch,
                true,
                true,
                true,
                launchHoldMs,
                reinsAirbrakeActivated,
                inFluid
        );
        if (input != null && !config.isUnderwater()) {
            input.clearTransientVerticalIntent();
        }
        return controllerInput;
    }

    @Nullable
    private MovementStates resolveMovementStates(@Nonnull Ref<EntityStore> ref,
                                                 @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        MovementStatesComponent component = commandBuffer.getComponent(ref, movementStatesType);
        return component == null ? null : component.getMovementStates();
    }

    private double resolveYaw(@Nonnull Ref<EntityStore> ref, @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        Rotation3f rotation = resolveRotation(ref, commandBuffer);
        return rotation == null ? 0.0 : rotation.yaw();
    }

    private double resolvePitch(@Nonnull Ref<EntityStore> ref, @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        Rotation3f rotation = resolveRotation(ref, commandBuffer);
        return rotation == null ? 0.0 : rotation.pitch();
    }

    @Nullable
    private Rotation3f resolveRotation(@Nonnull Ref<EntityStore> ref,
                                       @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        HeadRotation headRotation = commandBuffer.getComponent(ref, headRotationType);
        if (headRotation != null && headRotation.getRotation() != null) {
            return headRotation.getRotation();
        }
        TransformComponent transform = commandBuffer.getComponent(ref, transformType);
        return transform == null ? null : transform.getRotation();
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }

    @Nonnull
    @Override
    public Set<Dependency<EntityStore>> getDependencies() {
        return dependencies;
    }
}
