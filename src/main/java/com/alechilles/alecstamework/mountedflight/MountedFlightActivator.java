package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Puts the flight state on a rider and takes it off again. The rider keeps their own model; the
 * flight system dresses and flies the source NPC.
 */
public final class MountedFlightActivator {
    private final MountedFlightInventoryGuardService inventoryGuard = new MountedFlightInventoryGuardService();
    private final MountedFlightExperienceService flightExperienceService = new MountedFlightExperienceService();

    @Nonnull
    public Result enable(@Nonnull Store<EntityStore> store,
                         @Nonnull Ref<EntityStore> ref,
                         @Nullable String configId) {
        TwMountedFlightConfig config = TwMountedFlightConfig.resolve(configId);
        if (!config.isEnabled()) {
            return Result.fail("Mounted flight config is disabled: " + safeConfigId(config));
        }
        ComponentType<EntityStore, MountedFlightComponent> flightType = MountedFlightComponent.getComponentType();
        ComponentType<EntityStore, MountedFlightInputComponent> inputType = MountedFlightInputComponent.getComponentType();
        if (flightType == null || inputType == null) {
            return Result.fail("Mounted flight component types are not registered.");
        }
        if (store.getComponent(ref, flightType) != null) {
            return Result.ok("Mounted flight is already active.");
        }
        if (!inventoryGuard.isTalismanSelected(store, ref)) {
            return Result.fail("Hold Flightmaster's Talisman before starting mounted flight.");
        }
        long enabledAtMs = System.currentTimeMillis();
        MountedFlightComponent flight = new MountedFlightComponent(config.getId(), enabledAtMs);
        flight.setVigourCharges(config.getVigour().getMaxCharges());
        flight.setLastVigourUpdateAtMs(enabledAtMs);
        flight.setVigourRechargeMode(MountedFlightVigourService.RechargeMode.NONE.name());
        store.putComponent(ref, flightType, flight);
        MountedFlightInputComponent input = store.getComponent(ref, inputType);
        if (input == null) {
            store.putComponent(ref, inputType, new MountedFlightInputComponent());
        }
        inventoryGuard.engage(store, ref, flight);
        return Result.ok("Mounted flight enabled with config=" + safeConfigId(config));
    }

    @Nonnull
    public Result disable(@Nonnull Store<EntityStore> store,
                          @Nonnull Ref<EntityStore> ref,
                          @Nonnull UUID playerUuid) {
        ComponentType<EntityStore, MountedFlightComponent> flightType = MountedFlightComponent.getComponentType();
        ComponentType<EntityStore, MountedFlightInputComponent> inputType = MountedFlightInputComponent.getComponentType();
        MountedFlightComponent flight = flightType == null ? null : store.getComponent(ref, flightType);
        Player player = store.getComponent(ref, Player.getComponentType());
        inventoryGuard.disengage(store, ref, flight);
        if (flightType != null) {
            if (flight != null) {
                MountedFlightTickEffects.applyFlightXpState(
                        flight, flightExperienceService.reset(System.currentTimeMillis()));
            }
            store.tryRemoveComponent(ref, flightType);
        }
        MountedFlightHudSystem.hideHud(playerUuid, player);
        if (inputType != null) {
            store.tryRemoveComponent(ref, inputType);
        }
        resetVisualPose(store, ref);
        clearForcedAnimations(store, ref);
        return Result.ok("Mounted flight disabled.");
    }

    private void resetVisualPose(@Nonnull Store<EntityStore> store,
                                 @Nonnull Ref<EntityStore> ref) {
        TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
        if (transform != null && transform.getRotation() != null) {
            transform.getRotation().setPitch(0.0f);
            transform.getRotation().setRoll(0.0f);
            store.putComponent(ref, TransformComponent.getComponentType(), transform);
        }
        HeadRotation headRotation = store.getComponent(ref, HeadRotation.getComponentType());
        if (headRotation != null && headRotation.getRotation() != null) {
            headRotation.getRotation().setPitch(0.0f);
            headRotation.getRotation().setRoll(0.0f);
            store.putComponent(ref, HeadRotation.getComponentType(), headRotation);
        }
    }

    private void clearForcedAnimations(@Nonnull Store<EntityStore> store,
                                       @Nonnull Ref<EntityStore> ref) {
        AnimationUtils.stopAnimation(ref, AnimationSlot.Movement, true, store);
        AnimationUtils.stopAnimation(ref, AnimationSlot.Action, true, store);
        AnimationUtils.stopAnimation(ref, AnimationSlot.Status, true, store);
        AnimationUtils.stopAnimation(ref, AnimationSlot.Emote, true, store);
    }

    void finishPlayerDisconnect(@Nonnull UUID playerUuid) {
        MountedFlightHudSystem.forgetHud(playerUuid);
    }

    @Nonnull
    public Status status(@Nonnull Store<EntityStore> store,
                         @Nonnull Ref<EntityStore> ref) {
        ComponentType<EntityStore, MountedFlightComponent> flightType = MountedFlightComponent.getComponentType();
        ComponentType<EntityStore, MountedFlightInputComponent> inputType = MountedFlightInputComponent.getComponentType();
        MountedFlightComponent flight = flightType == null ? null : store.getComponent(ref, flightType);
        MountedFlightInputComponent input = inputType == null ? null : store.getComponent(ref, inputType);
        return new Status(
                flight != null,
                flight == null ? "" : flight.getConfigId(),
                flight == null ? MountedFlightMode.GROUNDED : flight.getMode(),
                flight == null ? 0.0 : flight.getVelocityX(),
                flight == null ? 0.0 : flight.getVelocityY(),
                flight == null ? 0.0 : flight.getVelocityZ(),
                input == null ? 0L : input.getLastInputAtMs()
        );
    }

    private static String safeConfigId(@Nonnull TwMountedFlightConfig config) {
        return config.getId() == null || config.getId().isBlank() ? "<default>" : config.getId();
    }

    public record Result(boolean ok, @Nonnull String message) {
        @Nonnull
        public static Result ok(@Nonnull String message) {
            return new Result(true, message);
        }

        @Nonnull
        public static Result fail(@Nonnull String message) {
            return new Result(false, message);
        }
    }

    public record Status(boolean active,
                         @Nonnull String configId,
                         @Nonnull MountedFlightMode mode,
                         double velocityX,
                         double velocityY,
                         double velocityZ,
                         long lastInputAtMs) {
    }
}
