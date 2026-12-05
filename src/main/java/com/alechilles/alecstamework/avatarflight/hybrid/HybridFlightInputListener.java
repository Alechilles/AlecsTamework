package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.avatarflight.AvatarFlightComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightInputComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightMountLifecycleService;
import com.alechilles.alecstamework.config.assets.AvatarFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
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
 * Receives the hybrid flight input actions. The engine fires these events on the player's world
 * thread, so the player's components are read and changed directly.
 */
public final class HybridFlightInputListener {
    private static final AvatarFlightMountLifecycleService LIFECYCLE = new AvatarFlightMountLifecycleService();

    private HybridFlightInputListener() {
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
        ComponentType<EntityStore, AvatarFlightComponent> flightType = AvatarFlightComponent.getComponentType();
        ComponentType<EntityStore, AvatarFlightInputComponent> inputType = AvatarFlightInputComponent.getComponentType();
        AvatarFlightComponent flight = flightType == null ? null : store.getComponent(ref, flightType);
        AvatarFlightInputComponent input = inputType == null ? null : store.getComponent(ref, inputType);
        if (flight == null || input == null || !flight.isHybrid()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (HybridFlightInput.isDismountRequest(event.getActionId(), event.getTrigger(),
                flight.getEnabledAtMs(), now)) {
            requestDismount(ref, store);
            return;
        }
        AvatarFlightCombatAbilitySlot ability =
                HybridFlightInput.abilityRequest(event.getActionId(), event.getTrigger());
        if (ability != null) {
            HybridFlightAbility.fire(store, ref, flight, ability, now);
            return;
        }
        HybridFlightInput.onAction(input, TwAvatarFlightConfig.resolve(flight.getConfigId()),
                event.getActionId(), event.getTrigger(), now);
    }

    /**
     * Ends the flight as a queued world task, the way the interact-key dismount of avatar mode
     * does, so the teardown never runs inside the packet dispatch that raised the event.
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
                    LIFECYCLE.end(store, ref, playerUuid, AvatarFlightMountLifecycleService.EndReason.NORMAL);
                }
            });
        } catch (RuntimeException ignored) {
            // The world is stopping and takes no more tasks; shutdown recovery ends the flight.
        }
    }
}
