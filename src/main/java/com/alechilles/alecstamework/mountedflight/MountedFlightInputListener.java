package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Receives the mounted flight input actions. The engine fires these events on the player's world
 * thread, so the player's components are read and changed directly.
 */
public final class MountedFlightInputListener {
    private static final MountedFlightMountLifecycleService LIFECYCLE = new MountedFlightMountLifecycleService();

    private MountedFlightInputListener() {
    }

    public static void onInputAction(@Nullable PlayerInputActionEvent event) {
        Ref<EntityStore> ref = event == null ? null : event.getPlayerRef();
        if (ref == null || !ref.isValid()) {
            return;
        }
        Store<EntityStore> store = ref.getStore();
        if (store == null || !store.isInThread()) {
            return;
        }
        ComponentType<EntityStore, MountedFlightComponent> flightType = MountedFlightComponent.getComponentType();
        ComponentType<EntityStore, MountedFlightInputComponent> inputType = MountedFlightInputComponent.getComponentType();
        MountedFlightComponent flight = flightType == null ? null : store.getComponent(ref, flightType);
        MountedFlightInputComponent input = inputType == null ? null : store.getComponent(ref, inputType);
        if (flight == null || input == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (MountedFlightInput.isDismountRequest(event.getActionId(), event.getTrigger(),
                flight.getEnabledAtMs(), now)) {
            requestDismount(ref, store);
            return;
        }
        MountedFlightCombatAbilitySlot ability =
                MountedFlightInput.abilityRequest(event.getActionId(), event.getTrigger());
        if (ability != null) {
            MountedFlightAbility.fire(store, ref, flight, ability, now);
            return;
        }
        MountedFlightInput.onAction(input, TwMountedFlightConfig.resolve(flight.getConfigId()),
                event.getActionId(), event.getTrigger(), now);
    }

    /**
     * Ends the flight as a queued world task, so the teardown never runs inside the packet
     * dispatch that raised the event.
     */
    private static void requestDismount(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store) {
        World world = store.getExternalData() == null ? null : store.getExternalData().getWorld();
        if (world == null) {
            return;
        }
        try {
            world.execute(() -> {
                if (!store.isInThread() || !ref.isValid()) {
                    return;
                }
                UUIDComponent identity = store.getComponent(ref, UUIDComponent.getComponentType());
                UUID playerUuid = identity == null ? null : identity.getUuid();
                if (playerUuid != null) {
                    LIFECYCLE.end(store, ref, playerUuid, MountedFlightMountLifecycleService.EndReason.NORMAL);
                }
            });
        } catch (RuntimeException ignored) {
            // The world is stopping and takes no more tasks; shutdown recovery ends the flight.
        }
    }
}
