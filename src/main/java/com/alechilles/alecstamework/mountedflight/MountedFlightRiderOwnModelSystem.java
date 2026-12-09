package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.ModelUpdate;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.modules.entity.component.EntityScaleComponent;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Set;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Hides the stand-in rider from the rider's own client while the rider's-eye view is on.
 *
 * <p>The stand-in is part of the mount's model, and the rider's-eye view sits at its head, so
 * its body swings through the picture as the mount moves. The mount has one model on the
 * server, so the rider's client is sent its own copy instead: the same model with the stand-in
 * body swapped for one that has the same nodes and draws nothing. Everyone else keeps the
 * shared model.
 *
 * <p>The engine queues the shared model for every viewer when it changes and for each viewer
 * that starts to see the mount. This system runs right after that step and queues the rider's
 * copy behind it, so the rider's client ends the tick on its own copy. Leaving the rider's-eye
 * view queues the shared model once. The end of a flight puts the creature's own model back
 * for every viewer, which also replaces the rider's copy.
 *
 * <p>Scope and cost: one tick per mount in mounted flight, with an early return unless the
 * rider's-eye view hides a stand-in. A model is built and sent only when the view is switched,
 * the shared model or its scale changes, or the rider's client starts to see the mount again.
 */
public final class MountedFlightRiderOwnModelSystem extends EntityTickingSystem<EntityStore> {
    /** What the rider's client is sent this tick. */
    enum Send {
        NOTHING,
        /** The mount's model with the stand-in rider drawn as nothing. */
        OWN_COPY,
        /** The model every other viewer has. */
        SHARED_MODEL
    }

    private final ComponentType<EntityStore, MountedFlightSourceComponent> sourceType;
    private final ComponentType<EntityStore, EntityTrackerSystems.Visible> visibleType =
            EntityTrackerSystems.Visible.getComponentType();
    private final ComponentType<EntityStore, ModelComponent> modelType = ModelComponent.getComponentType();
    private final Query<EntityStore> query;
    private final Set<Dependency<EntityStore>> dependencies = Set.of(
            new SystemDependency<>(Order.AFTER, EntityTrackerSystems.EntityModel.class));

    public MountedFlightRiderOwnModelSystem(
            @Nonnull ComponentType<EntityStore, MountedFlightSourceComponent> sourceType) {
        this.sourceType = sourceType;
        this.query = Query.and(sourceType, visibleType, modelType);
    }

    @Nullable
    @Override
    public SystemGroup<EntityStore> getGroup() {
        return EntityTrackerSystems.QUEUE_UPDATE_GROUP;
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
        MountedFlightSourceComponent source = chunk.getComponent(index, sourceType);
        if (source == null) {
            return;
        }
        MountedFlightSourceComponent.FlightBody body = source.getFlightBody();
        Ref<EntityStore> hideFrom = source.getPhase() == MountedFlightMountPhase.ACTIVE
                ? body.standInHiddenFor : null;
        if (hideFrom == null && body.ownModelRider == null) {
            return;
        }
        Ref<EntityStore> npcRef = chunk.getReferenceTo(index);
        EntityTrackerSystems.Visible visible = chunk.getComponent(index, visibleType);
        ModelComponent modelComponent = chunk.getComponent(index, modelType);
        Model shared = modelComponent == null ? null : modelComponent.getModel();
        Ref<EntityStore> rider = hideFrom != null ? hideFrom : body.ownModelRider;
        EntityTrackerSystems.EntityViewer viewer = visible == null ? null : visible.visibleTo.get(rider);
        if (npcRef == null || shared == null || viewer == null || !viewer.visible.contains(npcRef)) {
            // The rider's client does not have the mount. The engine sends it the shared model
            // when it sees the mount again, and the copy is sent after that.
            forget(body);
            return;
        }
        EntityScaleComponent scaleComponent = chunk.getComponent(index, EntityScaleComponent.getComponentType());
        float scale = scaleComponent == null ? 0.0f : scaleComponent.getScale();
        boolean copyHeld = rider.equals(body.ownModelRider);
        // Each of these means the engine has just sent the rider the shared model again.
        // A changed model is always a new component, because a model component cannot be edited.
        boolean copyReplaced = body.ownModelSource != modelComponent || body.ownModelScale != scale
                || visible.newlyVisibleTo.containsKey(rider);
        switch (decide(hideFrom != null, copyHeld, copyReplaced)) {
            case OWN_COPY -> {
                Model own = MountedFlightRiderVisualService.modelWithHiddenRider(shared);
                if (own == null) {
                    // No stand-in on this model, so the shared model is already right.
                    forget(body);
                    return;
                }
                viewer.queueUpdate(npcRef, new ModelUpdate(own.toPacket(), scale));
                body.ownModelRider = rider;
                body.ownModelSource = modelComponent;
                body.ownModelScale = scale;
            }
            case SHARED_MODEL -> {
                viewer.queueUpdate(npcRef, new ModelUpdate(shared.toPacket(), scale));
                forget(body);
            }
            case NOTHING -> {
                if (hideFrom == null) {
                    forget(body);
                }
            }
        }
    }

    /**
     * Picks what to send the rider.
     *
     * @param hideWanted   the rider's-eye view is on and the mount draws a stand-in rider
     * @param copyHeld     the rider's client was sent its own copy earlier
     * @param copyReplaced the engine has sent the rider the shared model since that copy
     */
    @Nonnull
    static Send decide(boolean hideWanted, boolean copyHeld, boolean copyReplaced) {
        if (hideWanted) {
            return !copyHeld || copyReplaced ? Send.OWN_COPY : Send.NOTHING;
        }
        // A copy the engine has already replaced needs no second send.
        return copyHeld && !copyReplaced ? Send.SHARED_MODEL : Send.NOTHING;
    }

    private static void forget(@Nonnull MountedFlightSourceComponent.FlightBody body) {
        body.ownModelRider = null;
        body.ownModelSource = null;
        body.ownModelScale = 0.0f;
    }
}
