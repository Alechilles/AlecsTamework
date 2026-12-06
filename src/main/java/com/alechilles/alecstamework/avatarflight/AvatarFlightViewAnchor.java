package com.alechilles.alecstamework.avatarflight;

import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentAccessor;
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
import com.hypixel.hytale.server.core.modules.entity.DespawnComponent;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.modules.time.TimeResource;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.ArrayList;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * The invisible entity the rider's-eye camera follows in hybrid flight.
 *
 * <p>A camera's offset is in world space, so it cannot stay on a point of a mount that turns,
 * pitches and banks. A passenger's seat can: the client places every passenger at its seat,
 * turned by the mount's whole body rotation. So this entity takes a spare passenger seat at
 * the rider's head, and the camera attaches to it instead of to the mount.
 *
 * <p>Owner and cleanup: the hybrid tick spawns it on a switch to the rider's view and pushes
 * its despawn time while that view is on. Left alone it removes itself within
 * {@link #LIFETIME_SECONDS}, which covers every way a flight can end, and a normal flight end
 * removes it at once. It is never saved.
 */
public final class AvatarFlightViewAnchor {
    public static final String MODEL_ASSET_ID = "Tamework_Flight_View_Anchor";
    /**
     * The head of the stand-in rider drawn on the flight model. Flight models prefix the names
     * of their own nodes, so on them this name is the stand-in's alone.
     */
    public static final String STAND_IN_HEAD_NODE = "Head";
    private static final float LIFETIME_SECONDS = 3.0f;

    private AvatarFlightViewAnchor() {
    }

    /** A spawned anchor: how to find it again, and the id the camera attaches to. */
    public record Spawned(@Nonnull UUID uuid, int networkId) {
    }

    /**
     * Queues an anchor seated on {@code npcRef}. The client puts it at the rest position of
     * {@code anchorNode} on the mount's model, or at {@code fallbackOffset} from the mount's
     * origin when the node is null or the model has none of that name. Returns null when the
     * anchor cannot be made.
     */
    @Nullable
    public static Spawned spawn(@Nonnull CommandBuffer<EntityStore> commandBuffer,
                                @Nonnull Ref<EntityStore> npcRef,
                                @Nonnull TransformComponent npcTransform,
                                @Nullable String anchorNode,
                                @Nonnull Vector3f fallbackOffset) {
        ComponentType<EntityStore, MountedComponent> mountedType = MountedComponent.getComponentType();
        ModelAsset modelAsset = ModelAsset.getAssetMap().getAsset(MODEL_ASSET_ID);
        EntityStore entityStore = commandBuffer.getExternalData();
        if (mountedType == null || modelAsset == null || entityStore == null) {
            return null;
        }
        UUID uuid = UUID.randomUUID();
        int networkId = entityStore.takeNextNetworkId();
        Holder<EntityStore> holder = EntityStore.REGISTRY.newHolder();
        holder.addComponent(UUIDComponent.getComponentType(), new UUIDComponent(uuid));
        holder.addComponent(NetworkId.getComponentType(), new NetworkId(networkId));
        holder.addComponent(EntityStore.REGISTRY.getNonSerializedComponentType(), NonSerialized.get());
        holder.addComponent(TransformComponent.getComponentType(), new TransformComponent(
                new Vector3d(npcTransform.getPosition()), new Rotation3f(npcTransform.getRotation())));
        holder.addComponent(ModelComponent.getComponentType(),
                new ModelComponent(Model.createUnitScaleModel(modelAsset)));
        holder.addComponent(DespawnComponent.getComponentType(), DespawnComponent.despawnInSeconds(
                commandBuffer.getResource(TimeResource.getResourceType()), LIFETIME_SECONDS));
        holder.ensureComponent(EntityTrackerSystems.Visible.getComponentType());
        Ref<EntityStore> anchorRef = commandBuffer.addEntity(holder, AddReason.SPAWN);
        // The mount goes on the live entity. A mount already in the holder skips the hook that
        // lets the NPC's removal detach this passenger.
        commandBuffer.putComponent(anchorRef, mountedType, MountedComponent.forEntity(npcRef,
                AvatarFlightNpcParkingService.passengerSeatIndex(commandBuffer, npcRef), anchorNode,
                new Vector3f(fallbackOffset), MovementControllerType.Minecart));
        return new Spawned(uuid, networkId);
    }

    /**
     * Keeps a live anchor that is still seated on {@code npcRef}: pushes its despawn time and
     * moves it to the mount, because the server does not move a seated helper and its own
     * position decides who is sent it. Returns false when there is no such anchor.
     */
    public static boolean keep(@Nonnull ComponentAccessor<EntityStore> accessor,
                               @Nullable Ref<EntityStore> anchorRef,
                               @Nonnull Ref<EntityStore> npcRef,
                               @Nonnull TransformComponent npcTransform) {
        ComponentType<EntityStore, MountedComponent> mountedType = MountedComponent.getComponentType();
        if (anchorRef == null || !anchorRef.isValid() || mountedType == null) {
            return false;
        }
        MountedComponent mounted = accessor.getComponent(anchorRef, mountedType);
        DespawnComponent despawn = accessor.getComponent(anchorRef, DespawnComponent.getComponentType());
        TransformComponent transform = accessor.getComponent(anchorRef, TransformComponent.getComponentType());
        if (mounted == null || despawn == null || transform == null
                || !npcRef.equals(mounted.getMountedToEntity())) {
            return false;
        }
        despawn.setDespawnTo(accessor.getResource(TimeResource.getResourceType()).getNow(), LIFETIME_SECONDS);
        transform.getPosition().set(npcTransform.getPosition());
        transform.getRotation().set(npcTransform.getRotation());
        return true;
    }

    /** Removes every view anchor seated on {@code npcRef}. */
    public static void removeFrom(@Nonnull Store<EntityStore> store, @Nullable Ref<EntityStore> npcRef) {
        ComponentType<EntityStore, MountedByComponent> mountedByType = MountedByComponent.getComponentType();
        if (npcRef == null || !npcRef.isValid() || mountedByType == null) {
            return;
        }
        MountedByComponent mountedBy = store.getComponent(npcRef, mountedByType);
        if (mountedBy == null) {
            return;
        }
        for (Ref<EntityStore> passenger : new ArrayList<>(mountedBy.getPassengers())) {
            if (passenger == null || !passenger.isValid()) {
                continue;
            }
            ModelComponent model = store.getComponent(passenger, ModelComponent.getComponentType());
            if (model != null && model.getModel() != null
                    && MODEL_ASSET_ID.equals(model.getModel().getModelAssetId())) {
                store.removeEntity(passenger, RemoveReason.REMOVE);
            }
        }
    }
}
