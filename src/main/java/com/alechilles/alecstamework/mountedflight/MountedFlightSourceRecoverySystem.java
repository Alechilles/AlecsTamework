package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.npc.components.TameworkOwnerComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Unparks source NPCs whose rider-side mounted-flight session no longer exists. */
public final class MountedFlightSourceRecoverySystem extends EntityTickingSystem<EntityStore> {
    private final ComponentType<EntityStore, MountedFlightSourceComponent> sourceType;
    private final ComponentType<EntityStore, MountedFlightMountSessionComponent> sessionType;
    private final ComponentType<EntityStore, UUIDComponent> uuidType;
    private final ComponentType<EntityStore, DeathComponent> deathType;
    private final MountedFlightNpcParkingService parking = new MountedFlightNpcParkingService();
    private final MountedFlightMountLifecycleService lifecycle = new MountedFlightMountLifecycleService();
    private final Query<EntityStore> query;

    public MountedFlightSourceRecoverySystem(
            @Nonnull ComponentType<EntityStore, MountedFlightSourceComponent> sourceType,
            @Nonnull ComponentType<EntityStore, MountedFlightMountSessionComponent> sessionType,
            @Nonnull ComponentType<EntityStore, UUIDComponent> uuidType,
            @Nonnull ComponentType<EntityStore, DeathComponent> deathType) {
        this.sourceType = sourceType;
        this.sessionType = sessionType;
        this.uuidType = uuidType;
        this.deathType = deathType;
        this.query = Query.and(sourceType, uuidType);
    }

    @Override
    public void tick(float dt,
                     int index,
                     @Nonnull ArchetypeChunk<EntityStore> chunk,
                     @Nonnull Store<EntityStore> store,
                     @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        Ref<EntityStore> sourceRef = chunk.getReferenceTo(index);
        MountedFlightSourceComponent source = chunk.getComponent(index, sourceType);
        UUIDComponent sourceUuid = chunk.getComponent(index, uuidType);
        if (sourceRef == null || source == null || sourceUuid == null || sourceUuid.getUuid() == null) return;
        Ref<EntityStore> riderRef = resolve(store, source.getRiderUuid());
        MountedFlightMountSessionComponent session = riderRef == null || !riderRef.isValid()
                ? null : store.getComponent(riderRef, sessionType);
        boolean sourceDead = store.getComponent(sourceRef, deathType) != null;
        boolean lifecycleOwned = MountedFlightSourceRecoveryPolicy.isLifecycleOwned(
                session, source, sourceUuid.getUuid().toString());
        boolean activePair = lifecycleOwned && session.getPhase() != MountedFlightMountPhase.RESTORING;
        if (sourceDead) {
            if (activePair && riderRef != null && riderRef.isValid()) {
                UUID riderUuid = parse(source.getRiderUuid());
                if (riderUuid != null) {
                    commandBuffer.run(bufferStore -> lifecycle.end(
                            bufferStore,
                            riderRef,
                            riderUuid,
                            MountedFlightMountLifecycleService.EndReason.SOURCE_MISSING
                    ));
                    return;
                }
            }
            commandBuffer.run(bufferStore -> {
                if (sourceRef.isValid()) bufferStore.tryRemoveComponent(sourceRef, sourceType);
            });
            return;
        }
        if (lifecycleOwned) return;
        recordStaleSourceOwner(store, sourceRef, source);
        commandBuffer.run(bufferStore -> {
            if (!sourceRef.isValid()) return;
            MountedFlightSourceComponent current = bufferStore.getComponent(sourceRef, sourceType);
            if (current == null) return;
            releaseOrphanedRider(bufferStore, sourceRef, current);
            parking.restore(bufferStore, sourceRef, current,
                    current.getOriginX(), current.getOriginY(), current.getOriginZ(), current.getOriginYaw());
            bufferStore.tryRemoveComponent(sourceRef, sourceType);
        });
    }

    /** A rider still seated on an orphaned flight source gets off and gets their camera back. */
    private static void releaseOrphanedRider(Store<EntityStore> store,
                                                   Ref<EntityStore> sourceRef,
                                                   MountedFlightSourceComponent source) {
        Ref<EntityStore> riderRef = resolve(store, source.getRiderUuid());
        if (riderRef == null || !riderRef.isValid()) return;
        ComponentType<EntityStore, MountedComponent> mountedType = MountedComponent.getComponentType();
        MountedComponent mounted = mountedType == null ? null : store.getComponent(riderRef, mountedType);
        if (mounted == null || !sourceRef.equals(mounted.getMountedToEntity())) return;
        MountedFlightRider.dismount(store, riderRef, sourceRef);
        MountedFlightRider.resetCamera(store.getComponent(riderRef, PlayerRef.getComponentType()));
    }

    private static void recordStaleSourceOwner(
            Store<EntityStore> store,
            Ref<EntityStore> sourceRef,
            MountedFlightSourceComponent source
    ) {
        if (MountedFlightRuntimeEpoch.isCurrent(source.getRuntimeEpoch())) {
            return;
        }
        var ownerType = TameworkOwnerComponent.getComponentType();
        TameworkOwnerComponent owner = ownerType == null
                ? null : store.getComponent(sourceRef, ownerType);
        if (owner != null) {
            MountedFlightStaleOwnerRecoveryRegistry.record(owner.getOwnerId());
        }
    }

    @Nullable
    private static Ref<EntityStore> resolve(Store<EntityStore> store, String uuid) {
        UUID parsed = parse(uuid);
        return parsed == null ? null : store.getExternalData().getWorld().getEntityRef(parsed);
    }

    @Nullable
    private static UUID parse(String uuid) {
        try {
            return UUID.fromString(uuid);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Nonnull @Override public Query<EntityStore> getQuery() { return query; }
}
