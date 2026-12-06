package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.ApplyLookType;
import com.hypixel.hytale.protocol.AttachedToType;
import com.hypixel.hytale.protocol.ClientCameraView;
import com.hypixel.hytale.protocol.Direction;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.protocol.PositionDistanceOffsetType;
import com.hypixel.hytale.protocol.RotationType;
import com.hypixel.hytale.protocol.ServerCameraSettings;
import com.hypixel.hytale.protocol.packets.camera.SetServerCamera;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3f;

/**
 * Player-side pieces of mounted flight: the passenger seat on the source NPC and the follow
 * camera. Lives here so the lifecycle can undo them without depending on the flight tick.
 */
public final class MountedFlightRider {
    private static final float MAX_CAMERA_DISTANCE = 40.0f;
    private static final float MAX_RIDER_VIEW_FORWARD = 4.0f;

    private MountedFlightRider() {
    }

    /**
     * The passenger seat on the source NPC, driven by the server rather than the client. The
     * offset is from the NPC's origin and only shows when no stand-in rider hides the real one.
     */
    @Nonnull
    public static MountedComponent seat(@Nonnull Ref<EntityStore> npcRef,
                                        double offsetX,
                                        double offsetY,
                                        double offsetZ) {
        return MountedComponent.forEntity(npcRef, MountedComponent.DRIVER_SEAT_INDEX, null,
                new Vector3f((float) offsetX, (float) offsetY, (float) offsetZ),
                MovementControllerType.Passenger);
    }

    /**
     * True when the rider's mount points at {@code npcRef}. A mount whose target is no longer valid
     * also counts, because the source NPC's reference changes when its role change reloads it.
     */
    public static boolean isSeatedOn(@Nullable MountedComponent mounted, @Nonnull Ref<EntityStore> npcRef) {
        if (mounted == null) {
            return false;
        }
        Ref<EntityStore> target = mounted.getMountedToEntity();
        return target != null && (target.equals(npcRef) || !target.isValid());
    }

    /** Removes the rider's mount when it points at the source NPC. Leaves any other mount alone. */
    public static void dismount(@Nonnull ComponentAccessor<EntityStore> accessor,
                                @Nonnull Ref<EntityStore> riderRef,
                                @Nullable Ref<EntityStore> npcRef) {
        ComponentType<EntityStore, MountedComponent> mountedType = MountedComponent.getComponentType();
        if (mountedType == null || !riderRef.isValid()) {
            return;
        }
        MountedComponent mounted = accessor.getComponent(riderRef, mountedType);
        if (mounted == null || mounted.getMountedToEntity() == null) {
            return;
        }
        Ref<EntityStore> target = mounted.getMountedToEntity();
        boolean ours = npcRef == null ? !target.isValid() : isSeatedOn(mounted, npcRef);
        if (ours) {
            accessor.tryRemoveComponent(riderRef, mountedType);
        }
    }

    /**
     * Orbits the camera around the source NPC. The passenger controller adds the mount's turn to
     * the rider's look every frame, so the rider's own camera could never catch up with a turning
     * mount. This camera keeps its own rotation and mirrors it into the rider's look instead.
     */
    public static void sendFollowCamera(@Nonnull PlayerRef playerRef,
                                        int mountNetworkId,
                                        double distance,
                                        float yaw) {
        sendFollowCamera(playerRef, mountNetworkId, distance, yaw, 0.0f);
    }

    /**
     * Sends the follow camera looking along {@code yaw} and {@code pitch}. Sending it again
     * while it is active moves the camera back to that rotation, which freelook uses on release.
     */
    public static void sendFollowCamera(@Nonnull PlayerRef playerRef,
                                        int mountNetworkId,
                                        double distance,
                                        float yaw,
                                        float pitch) {
        ServerCameraSettings settings = mountCamera(mountNetworkId, yaw, pitch);
        settings.eyeOffset = true;
        settings.distance = (float) Math.min(Math.max(0.0, distance), MAX_CAMERA_DISTANCE);
        playerRef.getPacketHandler().writeNoCache(new SetServerCamera(ClientCameraView.Custom, true, settings));
    }

    /**
     * Sends the rider's-eye view: the same camera on {@code anchorNetworkId}, the invisible
     * entity seated at the rider's head (see {@link MountedFlightViewAnchor}), {@code forward}
     * blocks along the look. Turning about the head and looking from just outside it keeps the
     * stand-in rider's head out of the picture whichever way the rider looks, for a stand-in
     * that {@link MountedFlightRiderOwnModelSystem} cannot hide from the rider. The client hides
     * the rider's own model while its camera follows another entity.
     */
    public static void sendRiderCamera(@Nonnull PlayerRef playerRef,
                                       int anchorNetworkId,
                                       double forward,
                                       float yaw,
                                       float pitch) {
        ServerCameraSettings settings = mountCamera(anchorNetworkId, yaw, pitch);
        settings.eyeOffset = false;
        // A negative distance puts the camera ahead of its pivot. Only the plain offset takes
        // one: the raycast offset clamps its distance between zero and this value.
        settings.positionDistanceOffsetType = PositionDistanceOffsetType.DistanceOffset;
        settings.distance = (float) -Math.min(Math.max(0.0, forward), MAX_RIDER_VIEW_FORWARD);
        playerRef.getPacketHandler().writeNoCache(new SetServerCamera(ClientCameraView.Custom, true, settings));
    }

    /** What the follow camera and the rider's view share: attached to an entity, turned by the mouse. */
    @Nonnull
    private static ServerCameraSettings mountCamera(int entityNetworkId, float yaw, float pitch) {
        ServerCameraSettings settings = new ServerCameraSettings();
        settings.attachedToType = AttachedToType.EntityId;
        settings.attachedToEntityId = entityNetworkId;
        settings.followAttachedEntity = true;
        settings.isFirstPerson = false;
        settings.positionDistanceOffsetType = PositionDistanceOffsetType.DistanceOffsetRaycast;
        settings.rotationType = RotationType.Custom;
        settings.applyLookType = ApplyLookType.Rotation;
        settings.rotation = new Direction(Float.isFinite(yaw) ? yaw : 0.0f,
                Float.isFinite(pitch) ? pitch : 0.0f, 0.0f);
        return settings;
    }

    /** Gives the rider their own camera back. Does nothing once the connection is gone. */
    public static void resetCamera(@Nullable PlayerRef playerRef) {
        if (playerRef == null) {
            return;
        }
        try {
            playerRef.getPacketHandler().writeNoCache(new SetServerCamera(ClientCameraView.Custom, false, null));
        } catch (RuntimeException ignored) {
            // The connection is closing; the client drops its camera with it.
        }
    }
}
