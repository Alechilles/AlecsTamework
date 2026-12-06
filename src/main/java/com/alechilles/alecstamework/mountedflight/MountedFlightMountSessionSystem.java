package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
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
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.system.UpdateLocationSystems;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Tracks safe restoration positions, voluntary dismount input, and broken rider-side sessions. */
public final class MountedFlightMountSessionSystem extends EntityTickingSystem<EntityStore> {
    private final ComponentType<EntityStore, MountedFlightMountSessionComponent> sessionType;
    private final ComponentType<EntityStore, MountedFlightSourceComponent> sourceType;
    private final ComponentType<EntityStore, MountedFlightInputComponent> inputType;
    private final ComponentType<EntityStore, UUIDComponent> uuidType;
    private final ComponentType<EntityStore, TransformComponent> transformType;
    private final ComponentType<EntityStore, DeathComponent> deathType;
    private final MountedFlightMountLifecycleService lifecycle = new MountedFlightMountLifecycleService();
    private final Query<EntityStore> query;
    private final Set<Dependency<EntityStore>> dependencies = Set.of(
            new SystemDependency<>(Order.BEFORE, UpdateLocationSystems.TickingSystem.class)
    );

    public MountedFlightMountSessionSystem(
            @Nonnull ComponentType<EntityStore, MountedFlightMountSessionComponent> sessionType,
            @Nonnull ComponentType<EntityStore, MountedFlightSourceComponent> sourceType,
            @Nonnull ComponentType<EntityStore, MountedFlightInputComponent> inputType,
            @Nonnull ComponentType<EntityStore, UUIDComponent> uuidType,
            @Nonnull ComponentType<EntityStore, TransformComponent> transformType,
            @Nonnull ComponentType<EntityStore, DeathComponent> deathType) {
        this.sessionType = sessionType;
        this.sourceType = sourceType;
        this.inputType = inputType;
        this.uuidType = uuidType;
        this.transformType = transformType;
        this.deathType = deathType;
        this.query = Query.and(sessionType, uuidType, transformType);
    }

    @Override
    public void tick(float dt,
                     int index,
                     @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store,
                     @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        Ref<EntityStore> playerRef = chunk.getReferenceTo(index);
        MountedFlightMountSessionComponent session = chunk.getComponent(index, sessionType);
        MountedFlightInputComponent input = chunk.getComponent(index, inputType);
        UUIDComponent playerUuid = chunk.getComponent(index, uuidType);
        TransformComponent transform = chunk.getComponent(index, transformType);
        if (playerRef == null || session == null || playerUuid == null
                || playerUuid.getUuid() == null || transform == null) {
            return;
        }
        if (input == null) {
            scheduleEnd(playerRef, playerUuid.getUuid(), session,
                    MountedFlightMountLifecycleService.EndReason.ORPHAN_RECOVERY, commandBuffer);
            return;
        }
        MountedFlightMountLifecycleService.EndReason forced = forcedEndReason(
                store, playerRef, session, playerUuid.getUuid());
        if (forced != null) {
            scheduleEnd(playerRef, playerUuid.getUuid(), session, forced, commandBuffer);
            return;
        }
        // The source NPC carries the rider, so the flight system moves it and records its safe
        // ground; the rider's own transform follows the mount.
        TwMountedFlightConfig config = TwMountedFlightConfig.resolve(session.getConfigId());
        MountedFlightDismountPolicy.Decision decision = MountedFlightDismountPolicy.evaluate(
                System.currentTimeMillis(),
                session.getDismountHoldStartedAtMs(),
                input.isOnGround(),
                input.isCrouching(),
                input.getForwardAxis(),
                config.getInput().getForwardDeadzone(),
                config.getMounting()
        );
        session.setDismountHoldStartedAtMs(decision.holdStartedAtMs());
        if (decision.suppressLaunch()) {
            suppressLaunch(input);
        }
        if (decision.complete()) {
            scheduleEnd(playerRef, playerUuid.getUuid(), session,
                    MountedFlightMountLifecycleService.EndReason.NORMAL, commandBuffer);
        }
    }

    @Nullable
    private MountedFlightMountLifecycleService.EndReason forcedEndReason(
            Store<EntityStore> store,
            Ref<EntityStore> playerRef,
            MountedFlightMountSessionComponent session,
            UUID playerUuid) {
        if (!MountedFlightRuntimeEpoch.isCurrent(session.getRuntimeEpoch())) {
            return MountedFlightMountLifecycleService.EndReason.SERVER_RESTART;
        }
        if (MountedFlightMountLifecycleService.isRestorationInProgress(session)) return null;
        if (store.getComponent(playerRef, deathType) != null) {
            return MountedFlightMountLifecycleService.EndReason.PLAYER_DEAD;
        }
        if (!store.getExternalData().getWorld().getName().equals(session.getSourceWorld())) {
            return MountedFlightMountLifecycleService.EndReason.WORLD_TRANSFER;
        }
        TwMountedFlightConfig config = TwMountedFlightConfig.resolve(session.getConfigId());
        if (config == null || !config.isEnabled()) {
            return MountedFlightMountLifecycleService.EndReason.CONFIG_UNAVAILABLE;
        }
        Ref<EntityStore> sourceRef = resolve(store, session.getSourceNpcUuid());
        if (sourceRef == null || !sourceRef.isValid()) {
            return MountedFlightMountLifecycleService.EndReason.SOURCE_MISSING;
        }
        MountedFlightSourceComponent source = store.getComponent(sourceRef, sourceType);
        if (source == null || !playerUuid.toString().equals(source.getRiderUuid())) {
            return MountedFlightMountLifecycleService.EndReason.SOURCE_MISSING;
        }
        if (!MountedFlightRuntimeEpoch.isCurrent(source.getRuntimeEpoch())) {
            return MountedFlightMountLifecycleService.EndReason.SERVER_RESTART;
        }
        return null;
    }

    private void scheduleEnd(Ref<EntityStore> playerRef,
                             UUID playerUuid,
                             MountedFlightMountSessionComponent session,
                             MountedFlightMountLifecycleService.EndReason reason,
                             CommandBuffer<EntityStore> commandBuffer) {
        if (session.getPhase() == MountedFlightMountPhase.RESTORING) return;
        commandBuffer.run(bufferStore -> lifecycle.end(bufferStore, playerRef, playerUuid, reason));
    }

    private static void suppressLaunch(MountedFlightInputComponent input) {
        input.setLaunchChargeStartedAtMs(0L);
        input.setLaunchReleasedAtMs(0L);
        input.setLaunchHoldMs(0L);
    }

    @Nullable
    private static Ref<EntityStore> resolve(Store<EntityStore> store, String uuid) {
        try {
            return store.getExternalData().getWorld().getEntityRef(UUID.fromString(uuid));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Nonnull @Override public Query<EntityStore> getQuery() { return query; }
    @Nonnull @Override public Set<Dependency<EntityStore>> getDependencies() { return dependencies; }
}
