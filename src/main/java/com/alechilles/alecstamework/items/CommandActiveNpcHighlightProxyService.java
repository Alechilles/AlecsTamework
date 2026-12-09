package com.alechilles.alecstamework.items;

import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.NonSerialized;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Collection;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Creates and removes non-persistent model-particle anchors mounted above active NPCs. */
final class CommandActiveNpcHighlightProxyService {
    static final String MODEL_ASSET_ID = "Tamework_Command_Active_Highlight_Anchor";
    private static final double MAX_TRACKING_DRIFT_SQUARED = 48.0 * 48.0;

    @Nullable
    UUID create(@Nonnull Store<EntityStore> store,
                @Nonnull Ref<EntityStore> parentNpcRef,
                @Nonnull Vector3f attachmentOffset) {
        if (store.getExternalData() == null) {
            return null;
        }
        TransformComponent parentTransform = store.getComponent(
                parentNpcRef, TransformComponent.getComponentType()
        );
        ModelAsset modelAsset = ModelAsset.getAssetMap().getAsset(MODEL_ASSET_ID);
        if (parentTransform == null || modelAsset == null
                || MountedComponent.getComponentType() == null) {
            return null;
        }

        UUID proxyUuid = UUID.randomUUID();
        Holder<EntityStore> holder = EntityStore.REGISTRY.newHolder();
        holder.addComponent(UUIDComponent.getComponentType(), new UUIDComponent(proxyUuid));
        holder.addComponent(
                NetworkId.getComponentType(),
                new NetworkId(store.getExternalData().takeNextNetworkId())
        );
        holder.addComponent(
                EntityStore.REGISTRY.getNonSerializedComponentType(), NonSerialized.get()
        );
        holder.addComponent(
                TransformComponent.getComponentType(),
                new TransformComponent(
                        new Vector3d(parentTransform.getPosition()),
                        new Rotation3f(parentTransform.getRotation())
                )
        );
        holder.addComponent(
                ModelComponent.getComponentType(),
                new ModelComponent(Model.createUnitScaleModel(modelAsset))
        );
        holder.ensureComponent(EntityTrackerSystems.Visible.getComponentType());
        Ref<EntityStore> proxyRef = spawnMountedProxy(
                store, holder, MountedComponent.getComponentType(),
                MountedComponent.forEntity(
                        parentNpcRef,
                        passengerSeatIndex(store, parentNpcRef),
                        null,
                        new Vector3f(attachmentOffset),
                        MovementControllerType.Minecart
                )
        );
        return proxyRef != null && proxyRef.isValid() ? proxyUuid : null;
    }

    /**
     * The first free non-driver seat on the target. Hytale 0.8 gives every passenger a seat and
     * drops a new passenger whose seat is taken; seat 0 drives the mount. Tamework attachments
     * never drive, so they take a passenger seat and never displace or block a rider.
     */
    static int passengerSeatIndex(@Nonnull Store<EntityStore> store,
                                  @Nonnull Ref<EntityStore> targetRef) {
        MountedByComponent mountedBy = store.getComponent(
                targetRef, MountedByComponent.getComponentType());
        int seat = MountedComponent.DRIVER_SEAT_INDEX + 1;
        while (mountedBy != null && mountedBy.getPassengerInSeat(seat, store) != null) {
            seat++;
        }
        return seat;
    }

    @Nullable
    static Ref<EntityStore> spawnMountedProxy(
            @Nonnull Store<EntityStore> store,
            @Nonnull Holder<EntityStore> holder,
            @Nonnull ComponentType<EntityStore, MountedComponent> mountedType,
            @Nonnull MountedComponent mounted) {
        Ref<EntityStore> proxyRef = store.addEntity(holder, AddReason.SPAWN);
        if (proxyRef == null || !proxyRef.isValid()) {
            return null;
        }
        try {
            // Adding the mount to a live entity runs TrackedMounted. A holder component
            // skips that hook, leaving parent removal unable to detach this passenger.
            store.putComponent(proxyRef, mountedType, mounted);
            return proxyRef;
        } catch (RuntimeException failure) {
            if (proxyRef.isValid()) {
                store.removeEntity(proxyRef, RemoveReason.REMOVE);
            }
            throw failure;
        }
    }

    void removeAll(@Nonnull Store<EntityStore> store,
                   @Nonnull World world,
                   @Nonnull Collection<UUID> proxyUuids) {
        for (UUID proxyUuid : proxyUuids) {
            Ref<EntityStore> proxyRef = world.getEntityRef(proxyUuid);
            if (proxyRef != null && proxyRef.isValid()) {
                store.removeEntity(proxyRef, RemoveReason.REMOVE);
            }
        }
    }

    boolean requiresRecreation(@Nonnull Store<EntityStore> store,
                               @Nonnull Ref<EntityStore> parentNpcRef,
                               @Nonnull Ref<EntityStore> proxyRef) {
        TransformComponent parent = store.getComponent(
                parentNpcRef, TransformComponent.getComponentType()
        );
        TransformComponent proxy = store.getComponent(
                proxyRef, TransformComponent.getComponentType()
        );
        return parent == null || proxy == null
                || parent.getPosition().distanceSquared(proxy.getPosition())
                > MAX_TRACKING_DRIFT_SQUARED;
    }

    void syncAll(@Nonnull Store<EntityStore> store,
                 @Nonnull World world,
                 @Nonnull Collection<SyncTarget> targets) {
        for (SyncTarget target : targets) {
            Ref<EntityStore> parentRef = world.getEntityRef(target.parentNpcUuid());
            Ref<EntityStore> proxyRef = world.getEntityRef(target.proxyUuid());
            if (parentRef == null || !parentRef.isValid()
                    || proxyRef == null || !proxyRef.isValid()) {
                continue;
            }
            TransformComponent parent = store.getComponent(
                    parentRef, TransformComponent.getComponentType()
            );
            TransformComponent proxy = store.getComponent(
                    proxyRef, TransformComponent.getComponentType()
            );
            if (parent != null && proxy != null) {
                proxy.getPosition().set(parent.getPosition());
                proxy.getRotation().set(parent.getRotation());
            }
        }
    }

    record SyncTarget(@Nonnull UUID proxyUuid, @Nonnull UUID parentNpcUuid) {
    }
}
