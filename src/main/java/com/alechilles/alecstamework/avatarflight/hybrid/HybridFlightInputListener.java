package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.avatarflight.AvatarFlightComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightInputComponent;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.event.events.player.PlayerInputActionEvent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nullable;

/**
 * Receives the hybrid flight input actions. The engine fires these events on the player's world
 * thread, so the player's components are read and changed directly.
 */
public final class HybridFlightInputListener {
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
        HybridFlightInput.onAction(input, TwAvatarFlightConfig.resolve(flight.getConfigId()),
                event.getActionId(), event.getTrigger(), System.currentTimeMillis());
    }
}
