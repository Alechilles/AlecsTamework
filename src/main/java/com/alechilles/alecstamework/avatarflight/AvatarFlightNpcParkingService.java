package com.alechilles.alecstamework.avatarflight;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.npc.compat.NpcSupportAccess;
import com.alechilles.alecstamework.npc.progression.CompanionModelAttachmentService;
import com.alechilles.alecstamework.npc.progression.CompanionModelScaleService;
import com.hypixel.hytale.builtin.mounts.MountedByComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.MovementControllerType;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.entity.Frozen;
import com.hypixel.hytale.server.core.modules.entity.component.Intangible;
import com.hypixel.hytale.server.core.modules.entity.component.Interactable;
import com.hypixel.hytale.server.core.modules.entity.component.Invulnerable;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.movement.controllers.MotionController;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.role.support.StateSupport;
import com.hypixel.hytale.server.npc.systems.RoleChangeSystem;
import javax.annotation.Nonnull;
import java.util.Map;
import java.util.logging.Level;
import javax.annotation.Nullable;
import org.joml.Vector3f;

/** Captures, parks, and restores the same source NPC entity used by avatar flight. */
public final class AvatarFlightNpcParkingService {

    @Nullable
    public AvatarFlightSourceComponent capture(@Nonnull Store<EntityStore> store,
                                               @Nonnull Ref<EntityStore> npcRef,
                                               @Nonnull Role role,
                                               @Nonnull String riderUuid,
                                               int originalRoleIndex) {
        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        TransformComponent transform = store.getComponent(npcRef, TransformComponent.getComponentType());
        if (npc == null || transform == null || transform.getPosition() == null || transform.getRotation() == null) {
            return null;
        }
        AvatarFlightSourceComponent source = new AvatarFlightSourceComponent(
                riderUuid, role.getRoleName(), originalRoleIndex);
        StateSupport state = NpcSupportAccess.state(role, npcRef, store);
        source.setPreviousState(state == null ? "" : state.getStateName());
        source.setPreviousSubState(resolveSubState(state));
        MotionController controller = role.getActiveMotionController();
        source.setPreviousMotionController(controller == null ? "" : controller.getType());
        source.captureOrigin(
                transform.getPosition().x,
                transform.getPosition().y,
                transform.getPosition().z,
                transform.getRotation().yaw(),
                transform.getRotation().pitch(),
                transform.getRotation().roll()
        );
        source.setWasInteractable(store.getComponent(npcRef, Interactable.getComponentType()) != null);
        source.setWasVisible(store.getComponent(npcRef, EntityTrackerSystems.Visible.getComponentType()) != null);
        source.setWasFrozen(store.getComponent(npcRef, Frozen.getComponentType()) != null);
        source.setWasIntangible(store.getComponent(npcRef, Intangible.getComponentType()) != null);
        source.setWasInvulnerable(store.getComponent(npcRef, Invulnerable.getComponentType()) != null);
        return source;
    }

    public boolean park(@Nonnull Store<EntityStore> store,
                        @Nonnull Ref<EntityStore> npcRef,
                        @Nonnull Ref<EntityStore> riderRef,
                        @Nonnull Role role,
                        @Nonnull AvatarFlightSourceComponent source,
                        int emptyRoleIndex) {
        if (!npcRef.isValid() || !riderRef.isValid() || emptyRoleIndex < 0) {
            return false;
        }
        // Empty_Role has no persistent population ownership. Detach the parked
        // companion so the world-spawn despawner cannot remove it before the
        // avatar-flight teardown restores its original role.
        RoleChangeSystem.requestRoleChange(
                npcRef, role, emptyRoleIndex, false, null, null, true, store);
        ensure(store, npcRef, Frozen.getComponentType());
        ensure(store, npcRef, Intangible.getComponentType());
        ensure(store, npcRef, Invulnerable.getComponentType());
        removeIfPresent(store, npcRef, Interactable.getComponentType());
        // A hybrid source stays visible and free: the rider sits on it instead of the reverse.
        if (!source.isHybrid()) {
            removeIfPresent(store, npcRef, EntityTrackerSystems.Visible.getComponentType());
            store.putComponent(npcRef, MountedComponent.getComponentType(),
                    MountedComponent.forEntity(riderRef, passengerSeatIndex(store, riderRef), null,
                            new Vector3f(), MovementControllerType.Minecart));
        }
        source.setPhase(AvatarFlightMountPhase.ACTIVE);
        return true;
    }

    /**
     * The first free non-driver seat on the rider. Hytale 0.8 drops a new passenger whose seat
     * is taken, so the parked NPC takes a free passenger seat instead of the driver seat.
     */
    static int passengerSeatIndex(@Nonnull ComponentAccessor<EntityStore> store,
                                  @Nonnull Ref<EntityStore> riderRef) {
        MountedByComponent mountedBy = store.getComponent(
                riderRef, MountedByComponent.getComponentType());
        int seat = MountedComponent.DRIVER_SEAT_INDEX + 1;
        while (mountedBy != null && mountedBy.getPassengerInSeat(seat, store) != null) {
            seat++;
        }
        return seat;
    }

    public void restore(@Nonnull Store<EntityStore> store,
                        @Nonnull Ref<EntityStore> npcRef,
                        @Nonnull AvatarFlightSourceComponent source,
                        double x,
                        double y,
                        double z,
                        float yaw) {
        if (!npcRef.isValid()) {
            return;
        }
        if (source.isHybrid()) {
            restoreHybridModel(store, npcRef, source);
        } else {
            removeIfPresent(store, npcRef, MountedComponent.getComponentType());
        }
        moveNpc(store, npcRef, x, y, z, yaw, 0.0f, 0.0f);
        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        if (npc != null && npc.getRole() != null && source.getOriginalRoleIndex() >= 0) {
            npc.playAnimation(npcRef, AnimationSlot.Movement, null, store);
            RoleChangeSystem.requestRoleChange(
                    npcRef,
                    npc.getRole(),
                    source.getOriginalRoleIndex(),
                    false,
                    source.getPreviousState().isBlank() ? "Idle" : source.getPreviousState(),
                    source.getPreviousSubState().isBlank() ? null : source.getPreviousSubState(),
                    store
            );
            Role restoredRole = npc.getRole();
            if (restoredRole != null && !source.getPreviousMotionController().isBlank()) {
                restoredRole.setActiveMotionController(
                        npcRef, npc, source.getPreviousMotionController(), store);
            }
        }
        if (source.wasInteractable()) {
            ensure(store, npcRef, Interactable.getComponentType());
        }
        restorePresence(store, npcRef, EntityTrackerSystems.Visible.getComponentType(), source.wasVisible());
        restorePresence(store, npcRef, Frozen.getComponentType(), source.wasFrozen());
        restorePresence(store, npcRef, Intangible.getComponentType(), source.wasIntangible());
        restorePresence(store, npcRef, Invulnerable.getComponentType(), source.wasInvulnerable());
    }

    /**
     * Puts back the model hybrid flight swapped in, keeping the companion's own attachments and
     * dropping the rider. Without a saved model it still strips rider attachments. Clears the saved
     * model so a second restore does nothing.
     */
    static void restoreHybridModel(@Nonnull Store<EntityStore> store,
                                   @Nonnull Ref<EntityStore> npcRef,
                                   @Nonnull AvatarFlightSourceComponent source) {
        ModelComponent component = store.getComponent(npcRef, ModelComponent.getComponentType());
        Model current = component == null ? null : component.getModel();
        if (current == null) {
            return;
        }
        String originalId = source.getOriginalModelId();
        Model restored = null;
        if (!originalId.isBlank()) {
            ModelAsset asset = ModelAsset.getAssetMap().getAsset(originalId);
            if (asset == null) {
                warn("original model asset missing: npcModel=" + originalId);
            } else {
                Map<String, String> attachments = CompanionModelAttachmentService.filterAttachmentSelections(
                        CompanionModelAttachmentService.sanitizeAttachmentSelections(current.getRandomAttachmentIds()),
                        CompanionModelAttachmentService.resolveAttachmentOptionIds(asset));
                float scale = source.getOriginalModelScale() > 0.0f
                        ? source.getOriginalModelScale() : current.getScale();
                restored = CompanionModelScaleService.createScaledModel(npcRef, store, asset, scale, attachments);
            }
        }
        if (restored == null) {
            restored = AvatarFlightRiderVisualService.modelWithoutRiderAttachments(current);
        }
        if (restored != current) {
            store.putComponent(npcRef, ModelComponent.getComponentType(), new ModelComponent(restored));
        }
        source.setOriginalModelId("");
        source.setOriginalModelScale(0.0f);
    }

    private static void warn(@Nonnull String message) {
        Tamework plugin = Tamework.getInstance();
        if (plugin != null && plugin.getLogger() != null) {
            plugin.getLogger().at(Level.WARNING).log("TameworkAvatarFlight hybrid restore: %s", message);
        }
    }

    private static void moveNpc(Store<EntityStore> store,
                                Ref<EntityStore> npcRef,
                                double x,
                                double y,
                                double z,
                                float yaw,
                                float pitch,
                                float roll) {
        TransformComponent transform = store.getComponent(npcRef, TransformComponent.getComponentType());
        if (transform == null || transform.getPosition() == null || transform.getRotation() == null) {
            return;
        }
        transform.getPosition().x = x;
        transform.getPosition().y = y;
        transform.getPosition().z = z;
        transform.getRotation().setYaw(yaw);
        transform.getRotation().setPitch(pitch);
        transform.getRotation().setRoll(roll);
        store.putComponent(npcRef, TransformComponent.getComponentType(), transform);
    }

    private static String resolveSubState(@Nullable StateSupport state) {
        if (state == null || state.getStateHelper() == null
                || state.getStateIndex() < 0 || state.getSubStateIndex() < 0) {
            return "";
        }
        String value = state.getStateHelper().getSubStateName(state.getStateIndex(), state.getSubStateIndex());
        return value == null ? "" : value;
    }

    private static <T extends com.hypixel.hytale.component.Component<EntityStore>> void removeIfPresent(
            Store<EntityStore> store, Ref<EntityStore> ref, ComponentType<EntityStore, T> type) {
        if (type != null && store.getComponent(ref, type) != null) store.tryRemoveComponent(ref, type);
    }

    private static <T extends com.hypixel.hytale.component.Component<EntityStore>> void ensure(
            Store<EntityStore> store, Ref<EntityStore> ref, ComponentType<EntityStore, T> type) {
        if (type != null && store.getComponent(ref, type) == null) store.ensureAndGetComponent(ref, type);
    }

    private static <T extends com.hypixel.hytale.component.Component<EntityStore>> void restorePresence(
            Store<EntityStore> store,
            Ref<EntityStore> ref,
            ComponentType<EntityStore, T> type,
            boolean present) {
        if (present) {
            ensure(store, ref, type);
        } else {
            removeIfPresent(store, ref, type);
        }
    }
}
