package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.avatarflight.AvatarFlightComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightController;
import com.alechilles.alecstamework.avatarflight.AvatarFlightEquipmentAttachmentResolver;
import com.alechilles.alecstamework.avatarflight.AvatarFlightHybridRider;
import com.alechilles.alecstamework.avatarflight.AvatarFlightInputComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightMode;
import com.alechilles.alecstamework.avatarflight.AvatarFlightMountLifecycleService;
import com.alechilles.alecstamework.avatarflight.AvatarFlightMountPhase;
import com.alechilles.alecstamework.avatarflight.AvatarFlightMountSessionComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightMountSessionSystem;
import com.alechilles.alecstamework.avatarflight.AvatarFlightMovementSystem;
import com.alechilles.alecstamework.avatarflight.AvatarFlightProgressionTuning;
import com.alechilles.alecstamework.avatarflight.AvatarFlightRiderVisualService;
import com.alechilles.alecstamework.avatarflight.AvatarFlightRuntimeEpoch;
import com.alechilles.alecstamework.avatarflight.AvatarFlightSourceComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightTickEffects;
import com.alechilles.alecstamework.avatarflight.AvatarFlightViewAnchor;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import com.alechilles.alecstamework.npc.progression.CompanionModelAttachmentService;
import com.alechilles.alecstamework.npc.progression.CompanionModelScaleService;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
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
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesSystems;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent;
import com.hypixel.hytale.server.core.modules.entity.system.TransformSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Flies the source NPC of a hybrid avatar flight with its rider seated as a passenger.
 *
 * <p>Runs on the world thread, not in parallel, over NPCs that carry a hybrid source component.
 * While pending it waits for the parked role and a network id, then seats the rider and sends the
 * follow camera. While flying it steers the body toward the rider's look, runs the avatar-flight
 * controller with the rider's Vigour, and moves the NPC with server-side block collision. Every
 * end goes through the mount lifecycle. It runs before the tracker queues movement-state and
 * transform updates so each tick's pose goes out the same tick.</p>
 */
public final class HybridFlightSystem extends EntityTickingSystem<EntityStore> {
    /** About 3 seconds at 30 ticks per second. */
    static final int MAX_PENDING_TICKS = 90;
    /** Ticks the rider's seat may be missing or elsewhere before the flight ends. */
    static final int MOUNT_GRACE_TICKS = 5;
    private static final String EMPTY_ROLE_ID = "Empty_Role";
    /** The animation set the client plays for a grounded run. */
    private static final String RUN_ANIMATION = "Run";
    /** Blocks per second squared for a grounded walk that leaves an edge. */
    private static final double GRAVITY = 32.0;
    /** Small downward speed while grounded so the mover keeps finding the ground. */
    private static final double GROUND_STICK_SPEED = 1.0;
    /** How long a hop request waits for the next tick before it is dropped. */
    private static final long HOP_MAX_AGE_MS = 250L;
    /** Ticks a newly queued view anchor has to appear in the world before another is spawned. */
    private static final int VIEW_ANCHOR_GRACE_TICKS = 10;
    /** Ticks between looks at the rider's armour, about twice a second. */
    private static final int STAND_IN_CHECK_TICKS = 15;

    private final ComponentType<EntityStore, AvatarFlightSourceComponent> sourceType;
    private final ComponentType<EntityStore, AvatarFlightMountSessionComponent> sessionType;
    private final ComponentType<EntityStore, AvatarFlightComponent> flightType;
    private final ComponentType<EntityStore, AvatarFlightInputComponent> inputType;
    private final ComponentType<EntityStore, TransformComponent> transformType;
    private final Query<EntityStore> query;
    private final AvatarFlightMountLifecycleService lifecycle = new AvatarFlightMountLifecycleService();
    private final AvatarFlightTickEffects effects = new AvatarFlightTickEffects();
    private final Set<Dependency<EntityStore>> dependencies = Set.of(
            new SystemDependency<>(Order.AFTER, AvatarFlightMountSessionSystem.class),
            new SystemDependency<>(Order.BEFORE, MovementStatesSystems.TickingSystem.class),
            new SystemDependency<>(Order.BEFORE, TransformSystems.EntityTrackerUpdate.class)
    );

    public HybridFlightSystem(
            @Nonnull ComponentType<EntityStore, AvatarFlightSourceComponent> sourceType,
            @Nonnull ComponentType<EntityStore, AvatarFlightMountSessionComponent> sessionType,
            @Nonnull ComponentType<EntityStore, AvatarFlightComponent> flightType,
            @Nonnull ComponentType<EntityStore, AvatarFlightInputComponent> inputType,
            @Nonnull ComponentType<EntityStore, TransformComponent> transformType) {
        this.sourceType = sourceType;
        this.sessionType = sessionType;
        this.flightType = flightType;
        this.inputType = inputType;
        this.transformType = transformType;
        this.query = Query.and(sourceType, transformType);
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

    @Override
    public boolean isParallel(int archetypeChunkSize, int taskCount) {
        return false;
    }

    @Override
    public void tick(float dt,
                     int index,
                     @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store,
                     @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        Ref<EntityStore> npcRef = chunk.getReferenceTo(index);
        AvatarFlightSourceComponent source = chunk.getComponent(index, sourceType);
        TransformComponent transform = chunk.getComponent(index, transformType);
        if (npcRef == null || source == null || !source.isHybrid() || transform == null
                || transform.getPosition() == null || transform.getRotation() == null
                || source.getPhase() != AvatarFlightMountPhase.ACTIVE
                || !AvatarFlightRuntimeEpoch.isCurrent(source.getRuntimeEpoch())) {
            return;
        }
        UUID riderUuid = parse(source.getRiderUuid());
        World world = store.getExternalData() == null ? null : store.getExternalData().getWorld();
        Ref<EntityStore> riderRef = riderUuid == null || world == null ? null : world.getEntityRef(riderUuid);
        if (riderRef == null || !riderRef.isValid()) {
            return;
        }
        // Anything else (no session, restoring, or a stale pair) belongs to the session and
        // source recovery systems.
        AvatarFlightMountSessionComponent session = commandBuffer.getComponent(riderRef, sessionType);
        AvatarFlightComponent flight = commandBuffer.getComponent(riderRef, flightType);
        AvatarFlightInputComponent input = commandBuffer.getComponent(riderRef, inputType);
        if (session == null || !session.isHybrid() || session.getPhase() != AvatarFlightMountPhase.ACTIVE
                || flight == null || input == null) {
            return;
        }
        TwAvatarFlightConfig config = TwAvatarFlightConfig.resolve(flight.getConfigId());
        AvatarFlightSourceComponent.HybridBody body = source.getHybridBody();
        if (!body.initialized) {
            Rotation3f rotation = transform.getRotation();
            body.yaw = HybridFlightSteering.wrapPi(rotation.yaw());
            body.pitch = 0.0f;
            body.roll = 0.0f;
            body.onGround = true;
            body.initialized = true;
        }
        if (!body.mounted) {
            tickPending(npcRef, chunk, index, source, flight, body, config, riderRef, riderUuid, store,
                    commandBuffer);
            return;
        }
        tickFlying(npcRef, chunk, index, transform, source, session, flight, input, body, config, dt,
                world, riderRef, riderUuid, store, commandBuffer);
    }

    private void tickPending(@Nonnull Ref<EntityStore> npcRef,
                             @Nonnull ArchetypeChunk<EntityStore> chunk,
                             int index,
                             @Nonnull AvatarFlightSourceComponent source,
                             @Nonnull AvatarFlightComponent flight,
                             @Nonnull AvatarFlightSourceComponent.HybridBody body,
                             @Nonnull TwAvatarFlightConfig config,
                             @Nonnull Ref<EntityStore> riderRef,
                             @Nonnull UUID riderUuid,
                             @Nonnull Store<EntityStore> store,
                             @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        body.pendingTicks++;
        // The engine's mount systems do nothing for a mount without a network id, and the role
        // change reloads the NPC, so wait until both have landed.
        NetworkId networkId = chunk.getComponent(index, NetworkId.getComponentType());
        NPCComponent npc = chunk.getComponent(index, NPCComponent.getComponentType());
        boolean parked = npc != null && npc.getRole() != null
                && EMPTY_ROLE_ID.equals(npc.getRole().getRoleName());
        if (networkId == null || !parked) {
            if (body.pendingTicks > MAX_PENDING_TICKS) {
                warn("mount timed out waiting for the parked source: player=" + riderUuid);
                scheduleEnd(riderRef, riderUuid, commandBuffer);
            }
            return;
        }
        ComponentType<EntityStore, MountedComponent> mountedType = MountedComponent.getComponentType();
        MountedComponent existing = commandBuffer.getComponent(riderRef, mountedType);
        if (existing != null && !npcRef.equals(existing.getMountedToEntity())) {
            // The rider took another seat in the meantime.
            scheduleEnd(riderRef, riderUuid, commandBuffer);
            return;
        }
        if (config.getModel().isApplyModel() && config.getRiderVisual().isShowRider()
                && source.getOriginalModelId().isBlank()
                && dressMount(npcRef, chunk, index, source, config, riderRef, store, commandBuffer)) {
            // Only now is there a rider drawn on the mount for the filter to swap the real one for.
            flight.setHybridStandInShown(true);
            commandBuffer.putComponent(riderRef, flightType, flight);
        }
        commandBuffer.putComponent(riderRef, mountedType, AvatarFlightHybridRider.seat(npcRef,
                config.getRiderVisual().getSeatOffsetX(), config.getRiderVisual().getSeatOffsetY(),
                config.getRiderVisual().getSeatOffsetZ()));
        body.mounted = true;
        body.missingMountTicks = 0;
        PlayerRef playerRef = commandBuffer.getComponent(riderRef, PlayerRef.getComponentType());
        if (playerRef != null) {
            try {
                AvatarFlightHybridRider.sendFollowCamera(playerRef, networkId.getId(),
                        config.getHybrid().getCameraDistance(), body.yaw);
            } catch (RuntimeException exception) {
                warn("follow camera could not be sent: player=" + riderUuid);
            }
        }
    }

    /**
     * Swaps the NPC to the flight model with the rider drawn on it, keeping its scale and its own
     * attachments. Saves the original model so every restore path can put it back.
     *
     * @return true when the swapped model carries the stand-in rider
     */
    private static boolean dressMount(@Nonnull Ref<EntityStore> npcRef,
                                   @Nonnull ArchetypeChunk<EntityStore> chunk,
                                   int index,
                                   @Nonnull AvatarFlightSourceComponent source,
                                   @Nonnull TwAvatarFlightConfig config,
                                   @Nonnull Ref<EntityStore> riderRef,
                                   @Nonnull Store<EntityStore> store,
                                   @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        ModelComponent npcModel = chunk.getComponent(index, ModelComponent.getComponentType());
        ModelComponent playerModel = commandBuffer.getComponent(riderRef, ModelComponent.getComponentType());
        Model current = npcModel == null ? null : npcModel.getModel();
        ModelAsset flightAsset = ModelAsset.getAssetMap().getAsset(config.getModel().getModelId());
        if (current == null || playerModel == null || playerModel.getModel() == null || flightAsset == null) {
            warn("flight model not applied: model=" + config.getModel().getModelId());
            return false;
        }
        Map<String, String> attachments = CompanionModelAttachmentService.filterAttachmentSelections(
                CompanionModelAttachmentService.sanitizeAttachmentSelections(current.getRandomAttachmentIds()),
                CompanionModelAttachmentService.resolveAttachmentOptionIds(flightAsset));
        Model base = CompanionModelScaleService.createScaledModel(npcRef, store, flightAsset, current.getScale(),
                attachments);
        if (base == null) {
            warn("flight model not applied: model=" + config.getModel().getModelId());
            return false;
        }
        AvatarFlightEquipmentAttachmentResolver.EquipmentSnapshot equipment =
                AvatarFlightEquipmentAttachmentResolver.resolveSnapshot(riderRef, commandBuffer);
        Model dressed = AvatarFlightRiderVisualService.withRiderAttachments(
                base,
                playerModel.getModel(),
                commandBuffer.getComponent(riderRef, PlayerSkinComponent.getComponentType()),
                equipment,
                config.getRiderVisual().isIncludeAppearanceAttachments());
        source.getHybridBody().standInArmorSignature = equipment.armorSignature();
        source.setOriginalModelId(current.getModelAssetId());
        source.setOriginalModelScale(current.getScale());
        commandBuffer.putComponent(npcRef, ModelComponent.getComponentType(),
                new ModelComponent(dressed == null ? base : dressed));
        return dressed != null;
    }

    private void tickFlying(@Nonnull Ref<EntityStore> npcRef,
                            @Nonnull ArchetypeChunk<EntityStore> chunk,
                            int index,
                            @Nonnull TransformComponent transform,
                            @Nonnull AvatarFlightSourceComponent source,
                            @Nonnull AvatarFlightMountSessionComponent session,
                            @Nonnull AvatarFlightComponent flight,
                            @Nonnull AvatarFlightInputComponent input,
                            @Nonnull AvatarFlightSourceComponent.HybridBody body,
                            @Nonnull TwAvatarFlightConfig config,
                            float dt,
                            @Nonnull World world,
                            @Nonnull Ref<EntityStore> riderRef,
                            @Nonnull UUID riderUuid,
                            @Nonnull Store<EntityStore> store,
                            @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        // Covers the client's own dismount key, death and teleports.
        MountedComponent mounted = commandBuffer.getComponent(riderRef, MountedComponent.getComponentType());
        if (body.reseatCooldownTicks > 0) {
            body.reseatCooldownTicks--;
        }
        if (mounted == null || !npcRef.equals(mounted.getMountedToEntity())) {
            body.missingMountTicks++;
            switch (HybridSeatRecovery.decide(mounted != null,
                    distanceSquared(transform, commandBuffer.getComponent(riderRef,
                            TransformComponent.getComponentType())),
                    body.reseatCooldownTicks, body.missingMountTicks, MOUNT_GRACE_TICKS)) {
                case RESEAT -> {
                    commandBuffer.putComponent(riderRef, MountedComponent.getComponentType(),
                            AvatarFlightHybridRider.seat(npcRef,
                                    config.getRiderVisual().getSeatOffsetX(),
                                    config.getRiderVisual().getSeatOffsetY(),
                                    config.getRiderVisual().getSeatOffsetZ()));
                    body.reseatCooldownTicks = HybridSeatRecovery.RESEAT_COOLDOWN_TICKS;
                    body.missingMountTicks = 0;
                }
                case END -> scheduleEnd(riderRef, riderUuid, commandBuffer);
                case WAIT -> {
                }
            }
            return;
        }
        body.missingMountTicks = 0;
        if (!(dt > 0.0f) || !Float.isFinite(dt)) {
            return;
        }
        boolean wasFlying = flight.getMode() != AvatarFlightMode.GROUNDED;
        HeadRotation look = commandBuffer.getComponent(riderRef, HeadRotation.getComponentType());
        Rotation3f lookRotation = look == null ? null : look.getRotation();
        int heldKeys = input.getHybridHeldKeys();
        // While freelook is held the body steers by the look it had on the press, and the
        // camera is free to orbit.
        float rawYaw = lookRotation == null ? Float.NaN : lookRotation.yaw();
        float rawPitch = lookRotation == null ? Float.NaN : lookRotation.pitch();
        HybridFreelook.Look steer = body.freelook.step(HybridFlightInput.freelookHeld(heldKeys), rawYaw, rawPitch);
        // The rider's-eye camera follows an anchor seated at the rider's head. A new anchor
        // has a new network id, so the camera is sent again.
        boolean anchorReplaced = input.isHybridRiderView()
                && tendViewAnchor(npcRef, transform, flight, input, body, config, world, riderUuid, commandBuffer);
        boolean viewChanged = input.isHybridRiderView() != body.riderView;
        if (viewChanged || anchorReplaced || steer.recenter()) {
            // A sent camera takes the rotation it carries. A view switch keeps the look the
            // rider has; the end of a freelook goes back behind the held heading.
            body.riderView = input.isHybridRiderView();
            boolean keepLook = !steer.recenter() && Float.isFinite(rawYaw) && Float.isFinite(rawPitch);
            sendCamera(chunk, index, riderRef, config, body,
                    keepLook ? rawYaw : steer.recenter() ? steer.yaw() : body.yaw,
                    keepLook ? rawPitch : steer.recenter() ? steer.pitch() : 0.0f, commandBuffer);
        }
        float lookYaw = steer.yaw();
        // A grounded body stays level; only flight follows the look up and down.
        float lookPitch = wasFlying || Float.isNaN(steer.pitch()) ? steer.pitch() : 0.0f;
        // In flight the body follows the look. On the ground the walk follows the look and the
        // body turns to face the way it walks, so the camera stays put while strafing.
        float targetYaw = wasFlying ? lookYaw : lookYaw + HybridFlightSteering.groundFacingOffset(
                HybridFlightInput.forwardAxis(heldKeys), HybridFlightInput.strafeAxis(heldKeys));
        HybridFlightSteering.Angles angles = HybridFlightSteering.step(
                new HybridFlightSteering.Angles(body.yaw, body.pitch, body.roll),
                targetYaw, lookPitch, dt, HybridFlightSteering.Tuning.from(config.getHybrid()));
        body.yaw = angles.yaw();
        body.pitch = angles.pitch();
        body.roll = angles.roll();

        long now = System.currentTimeMillis();
        HybridFlightInput.applyHeld(input, config, body.onGround, now);
        boolean hopRequested = input.consumeHybridHop(now, HOP_MAX_AGE_MS);
        flight.setVelocityY(HybridFlightInput.verticalSpeedAfterDescent(
                flight.getMode() == AvatarFlightMode.DESCENDING, input.isCrouching(), flight.getVelocityY()));
        // Avatar mode reads forward intent from the player's own motion, so a glide carries on
        // without a key. The rider here does not move themselves, so read it from the flight.
        double forwardSpeed = -Math.sin(body.yaw) * flight.getVelocityX()
                - Math.cos(body.yaw) * flight.getVelocityZ();
        input.setForwardAxis(HybridFlightInput.flightForwardAxis(heldKeys, wasFlying, forwardSpeed));
        input.setOnGround(body.onGround, now);
        input.setYawRadians((double) body.yaw);
        input.setPitchRadians((double) body.pitch);
        // Building the controller input clears jump and crouch for avatar packet capture; the
        // dismount check reads them before the next tick, so keep what the held keys set.
        boolean jumping = input.isJumping();
        boolean crouching = input.isCrouching();
        // Held keys are re-applied every tick, so this input never goes stale between packets.
        AvatarFlightController.Input controllerInput = AvatarFlightMovementSystem.buildControllerInput(
                input, flight, config, false, body.yaw, body.pitch, body.onGround, body.inFluid, now);
        input.setJumping(jumping);
        input.setCrouching(crouching);
        AvatarFlightController.Output output = AvatarFlightMovementSystem.simulate(
                flight, config, AvatarFlightProgressionTuning.resolve(npcRef, store), controllerInput, dt, now);
        // Trails go on the swapped-in flight model only: the end of the flight rebuilds that
        // model, which drops them. An NPC flying in its own model would keep them.
        boolean modelQueued = effects.tick(flight, input, controllerInput, output, config, session, source,
                npcRef, transform, !source.getOriginalModelId().isBlank(), riderRef, riderUuid, store,
                commandBuffer, now);
        refreshStandIn(npcRef, chunk, index, flight, body, config, riderRef, modelQueued, commandBuffer);
        commandBuffer.putComponent(riderRef, flightType, flight);
        commandBuffer.putComponent(riderRef, inputType, input);

        boolean flying = output.applyVelocity();
        HybridFlightSteering.Heading walk = flying || HybridFlightInput.chargeLocksWalk(input, config, now)
                ? new HybridFlightSteering.Heading(0.0, 0.0)
                : HybridFlightSteering.groundHeading(Float.isFinite(lookYaw) ? lookYaw : body.yaw,
                        controllerInput.forwardAxis(), controllerInput.strafeAxis());
        HybridFlightInput.GroundGait gait = HybridFlightInput.groundGait(heldKeys,
                walk.isMoving() && controllerInput.forwardAxis() < 0.0, config.getHybrid());
        double dx;
        double dy;
        double dz;
        if (flying) {
            body.verticalSpeed = 0.0;
            dx = output.velocityX() * dt;
            dy = output.velocityY() * dt;
            dz = output.velocityZ() * dt;
        } else {
            double speed = config.getMovement().getGroundedMoveSpeed() * gait.speedMultiplier();
            dx = walk.x() * speed * dt;
            dz = walk.z() * speed * dt;
            double jumpSpeed = config.getHybrid().getGroundJumpSpeed();
            if (hopRequested && body.onGround && jumpSpeed > 0.0) {
                // A hop leaves the ground at the jump speed and gravity brings it back.
                body.verticalSpeed = jumpSpeed;
            } else {
                body.verticalSpeed = body.onGround
                        ? -GROUND_STICK_SPEED
                        : Math.max(-config.getMovement().getMaxFallSpeed(), body.verticalSpeed - GRAVITY * dt);
            }
            dy = body.verticalSpeed * dt;
        }
        Vector3d position = transform.getPosition();
        ModelComponent model = chunk.getComponent(index, ModelComponent.getComponentType());
        HybridWorldBlockProbe probe = HybridWorldBlockProbe.create(world,
                model == null || model.getModel() == null ? null : model.getModel().getBoundingBox());
        if (probe != null) {
            HybridFlightMover.Result moved = HybridFlightMover.move(probe, position.x, position.y, position.z,
                    dx, dy, dz, !flying && body.onGround, 0.0, ChunkUtil.HEIGHT_MINUS_1);
            position.set(moved.x(), moved.y(), moved.z());
            // A rising hop is off the ground even while the ground probe still reaches it.
            body.onGround = moved.onGround() && body.verticalSpeed <= 0.0;
            body.inFluid = moved.inFluid();
        }

        float bodyPitch = flying ? body.pitch : 0.0f;
        float bodyRoll = flying ? body.roll : 0.0f;
        transform.getRotation().set(bodyPitch, body.yaw, bodyRoll);
        HeadRotation head = chunk.getComponent(index, HeadRotation.getComponentType());
        if (head != null && head.getRotation() != null) {
            // An ability aims along the head. While one runs, the head follows the look the mount
            // steers by: the rider's camera, or in freelook the heading the mount holds, so a
            // rider looking around does not fire off to the side.
            if (body.aimTicks > 0 && Float.isFinite(steer.yaw()) && Float.isFinite(steer.pitch())) {
                head.getRotation().set(steer.pitch(), steer.yaw(), 0.0f);
            } else {
                head.getRotation().set(bodyPitch, body.yaw, bodyRoll);
            }
        }
        if (body.aimTicks > 0) {
            body.aimTicks--;
        }
        MovementStatesComponent states = chunk.getComponent(index, MovementStatesComponent.getComponentType());
        if (states != null) {
            states.setMovementStates(movementStates(states.getMovementStates(), flying, output.fastFlight(),
                    output.horizontalIdle(), body.onGround, walk.isMoving(),
                    walk.isMoving() && gait.run() && hasRunAnimation(model)));
        }
        if (!flying && body.onGround) {
            session.captureLastSafeGround(position.x, position.y, position.z, body.yaw);
        }
    }

    /**
     * Redraws the stand-in rider when the rider's armour has changed. It looks a couple of times
     * a second, and never on a tick that already queued a model for the NPC: both writes start
     * from the same model, so the later one would undo the earlier.
     */
    private static void refreshStandIn(@Nonnull Ref<EntityStore> npcRef,
                                       @Nonnull ArchetypeChunk<EntityStore> chunk,
                                       int index,
                                       @Nonnull AvatarFlightComponent flight,
                                       @Nonnull AvatarFlightSourceComponent.HybridBody body,
                                       @Nonnull TwAvatarFlightConfig config,
                                       @Nonnull Ref<EntityStore> riderRef,
                                       boolean modelQueued,
                                       @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        if (!flight.isHybridStandInShown()) {
            return;
        }
        if (body.standInCheckTicks > 0) {
            body.standInCheckTicks--;
            return;
        }
        if (modelQueued) {
            return;
        }
        body.standInCheckTicks = STAND_IN_CHECK_TICKS;
        AvatarFlightEquipmentAttachmentResolver.EquipmentSnapshot equipment =
                AvatarFlightEquipmentAttachmentResolver.resolveSnapshot(riderRef, commandBuffer);
        if (equipment.armorSignature().equals(body.standInArmorSignature)) {
            return;
        }
        ModelComponent npcModel = chunk.getComponent(index, ModelComponent.getComponentType());
        ModelComponent playerModel = commandBuffer.getComponent(riderRef, ModelComponent.getComponentType());
        if (npcModel == null || npcModel.getModel() == null
                || playerModel == null || playerModel.getModel() == null) {
            return;
        }
        Model dressed = AvatarFlightRiderVisualService.withRiderAttachments(
                npcModel.getModel(),
                playerModel.getModel(),
                commandBuffer.getComponent(riderRef, PlayerSkinComponent.getComponentType()),
                equipment,
                config.getRiderVisual().isIncludeAppearanceAttachments());
        if (dressed == null) {
            return;
        }
        body.standInArmorSignature = equipment.armorSignature();
        commandBuffer.putComponent(npcRef, ModelComponent.getComponentType(), new ModelComponent(dressed));
    }

    /**
     * Movement states for the NPC's animations, in the shape the engine's NPC motion controller
     * uses for flying, walking, standing and falling.
     */
    @Nonnull
    static MovementStates movementStates(@Nullable MovementStates previous,
                                         boolean flying,
                                         boolean fast,
                                         boolean horizontalIdle,
                                         boolean onGround,
                                         boolean walking,
                                         boolean running) {
        MovementStates states = previous == null ? new MovementStates() : new MovementStates(previous);
        states.flying = flying;
        states.swimming = false;
        states.jumping = false;
        states.crouching = false;
        states.sprinting = false;
        states.gliding = false;
        states.fallingFar = false;
        if (flying) {
            states.idle = horizontalIdle;
            states.horizontalIdle = horizontalIdle;
            states.walking = !horizontalIdle && !fast;
            states.running = !horizontalIdle && fast;
            states.falling = false;
            states.onGround = false;
        } else if (!onGround) {
            states.idle = false;
            states.horizontalIdle = !walking;
            states.walking = false;
            states.running = false;
            states.falling = true;
            states.onGround = false;
        } else {
            states.idle = !walking;
            states.horizontalIdle = !walking;
            states.walking = walking && !running;
            states.running = walking && running;
            states.falling = false;
            states.onGround = true;
        }
        return states;
    }

    /**
     * The client shows nothing for an animation set the model lacks, so a model with no Run
     * set keeps the walking state, and with it the Walk animation, at a run.
     */
    private static boolean hasRunAnimation(@Nullable ModelComponent model) {
        return model != null && model.getModel() != null && model.getModel().getAnimationSetMap() != null
                && model.getModel().getAnimationSetMap().containsKey(RUN_ANIMATION);
    }

    /**
     * Keeps the rider's-eye camera anchor alive while that view is on, and spawns one when
     * there is none: on the first switch, after the view was off long enough for the old one
     * to despawn, or when the NPC was reloaded under it. Returns true when it spawned one.
     * With a stand-in rider the anchor sits on its head; without one it sits over the seat.
     */
    private static boolean tendViewAnchor(@Nonnull Ref<EntityStore> npcRef,
                                          @Nonnull TransformComponent transform,
                                          @Nonnull AvatarFlightComponent flight,
                                          @Nonnull AvatarFlightInputComponent input,
                                          @Nonnull AvatarFlightSourceComponent.HybridBody body,
                                          @Nonnull TwAvatarFlightConfig config,
                                          @Nonnull World world,
                                          @Nonnull UUID riderUuid,
                                          @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        if (body.viewAnchorGraceTicks > 0) {
            body.viewAnchorGraceTicks--;
        }
        Ref<EntityStore> anchorRef = body.viewAnchorUuid == null ? null : world.getEntityRef(body.viewAnchorUuid);
        if (AvatarFlightViewAnchor.keep(commandBuffer, anchorRef, npcRef, transform)
                || body.viewAnchorGraceTicks > 0) {
            // A queued anchor is not in the world until this tick's commands have run.
            return false;
        }
        AvatarFlightViewAnchor.Spawned spawned = AvatarFlightViewAnchor.spawn(commandBuffer, npcRef, transform,
                flight.isHybridStandInShown() ? AvatarFlightViewAnchor.STAND_IN_HEAD_NODE : null,
                new Vector3f((float) config.getRiderVisual().getSeatOffsetX(),
                        (float) HybridFlightInput.riderViewHeight(config.getHybrid().getRiderViewHeight(),
                                config.getRiderVisual().getSeatOffsetY()),
                        (float) config.getRiderVisual().getSeatOffsetZ()));
        if (spawned == null) {
            input.setHybridRiderView(false);
            warn("rider's-eye view has no anchor to follow: player=" + riderUuid);
            return false;
        }
        body.viewAnchorUuid = spawned.uuid();
        body.viewAnchorNetworkId = spawned.networkId();
        body.viewAnchorGraceTicks = VIEW_ANCHOR_GRACE_TICKS;
        return true;
    }

    /** Sends the rider the camera of their current view, looking along {@code yaw} and {@code pitch}. */
    private static void sendCamera(@Nonnull ArchetypeChunk<EntityStore> chunk,
                                   int index,
                                   @Nonnull Ref<EntityStore> riderRef,
                                   @Nonnull TwAvatarFlightConfig config,
                                   @Nonnull AvatarFlightSourceComponent.HybridBody body,
                                   float yaw,
                                   float pitch,
                                   @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        NetworkId networkId = chunk.getComponent(index, NetworkId.getComponentType());
        PlayerRef playerRef = commandBuffer.getComponent(riderRef, PlayerRef.getComponentType());
        if (networkId == null || playerRef == null) {
            return;
        }
        try {
            if (body.riderView) {
                // The stand-in rider is part of the mount's model, so its head grows with it.
                ModelComponent model = chunk.getComponent(index, ModelComponent.getComponentType());
                float scale = model == null || model.getModel() == null ? 1.0f : model.getModel().getScale();
                AvatarFlightHybridRider.sendRiderCamera(playerRef, body.viewAnchorNetworkId,
                        HybridFlightInput.RIDER_VIEW_FORWARD * (Float.isFinite(scale) && scale > 0.0f ? scale : 1.0f),
                        yaw, pitch);
            } else {
                AvatarFlightHybridRider.sendFollowCamera(playerRef, networkId.getId(),
                        config.getHybrid().getCameraDistance(), yaw, pitch);
            }
        } catch (RuntimeException exception) {
            // The connection is closing; the flight ends with it.
        }
    }

    /** Squared distance between two entities, or NaN when either position is unknown. */
    private static double distanceSquared(@Nullable TransformComponent a, @Nullable TransformComponent b) {
        if (a == null || b == null || a.getPosition() == null || b.getPosition() == null) {
            return Double.NaN;
        }
        double dx = a.getPosition().x - b.getPosition().x;
        double dy = a.getPosition().y - b.getPosition().y;
        double dz = a.getPosition().z - b.getPosition().z;
        return dx * dx + dy * dy + dz * dz;
    }

    private void scheduleEnd(@Nonnull Ref<EntityStore> riderRef,
                             @Nonnull UUID riderUuid,
                             @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        commandBuffer.run(bufferStore -> {
            if (riderRef.isValid()) {
                lifecycle.end(bufferStore, riderRef, riderUuid, AvatarFlightMountLifecycleService.EndReason.NORMAL);
            }
        });
    }

    @Nullable
    private static UUID parse(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static void warn(@Nonnull String message) {
        Tamework plugin = Tamework.getInstance();
        if (plugin != null && plugin.getLogger() != null) {
            plugin.getLogger().at(Level.WARNING).log("TameworkAvatarFlight hybrid: %s", message);
        }
    }
}
