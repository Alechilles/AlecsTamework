package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.activity.ActivityRuntime;
import com.alechilles.alecstamework.api.ActivityIds;
import com.alechilles.alecstamework.avatarflight.AvatarFlightCombatAbilityResolver;
import com.alechilles.alecstamework.avatarflight.AvatarFlightComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightMountSessionComponent;
import com.alechilles.alecstamework.avatarflight.AvatarFlightSourceComponent;
import com.alechilles.alecstamework.config.assets.AvatarFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.entity.InteractionContext;
import com.hypixel.hytale.server.core.entity.InteractionManager;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.interaction.InteractionModule;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import javax.annotation.Nonnull;

/**
 * Fires a hybrid flight's configured combat ability.
 *
 * <p>The ability runs on the source NPC, not on the rider. The client starts no interactions for
 * a passenger, and the NPC is the body the ability's animations, particles and launch point
 * belong to. It runs as a Primary chain, the way the NPC's own attacks do. The cooldown stays on
 * the rider's flight state, where the flight HUD reads it.</p>
 */
final class HybridFlightAbility {
    /** Ticks the mount's head follows the rider's camera after a press, so the ability aims there. */
    static final int AIM_TICKS = 90;

    private static final AvatarFlightCombatAbilityResolver RESOLVER = new AvatarFlightCombatAbilityResolver();

    private HybridFlightAbility() {
    }

    /** Must run on the world thread of {@code store}. Does nothing when the ability cannot start. */
    static void fire(@Nonnull Store<EntityStore> store,
                     @Nonnull Ref<EntityStore> riderRef,
                     @Nonnull AvatarFlightComponent flight,
                     @Nonnull AvatarFlightCombatAbilitySlot slot,
                     long now) {
        AvatarFlightCombatAbilityResolver.Resolution ability = RESOLVER.resolve(
                flight, TwAvatarFlightConfig.resolve(flight.getConfigId()), slot);
        if (!ability.isAvailable()) {
            return;
        }
        Ref<EntityStore> npcRef = sourceNpc(store, riderRef);
        ComponentType<EntityStore, AvatarFlightSourceComponent> sourceType =
                AvatarFlightSourceComponent.getComponentType();
        AvatarFlightSourceComponent source = npcRef == null || sourceType == null
                ? null : store.getComponent(npcRef, sourceType);
        if (source == null || !source.getHybridBody().mounted) {
            return;
        }
        InteractionManager manager = store.getComponent(npcRef,
                InteractionModule.get().getInteractionManagerComponent());
        RootInteraction root = RootInteraction.getAssetMap().getAsset(ability.rootInteractionId());
        if (manager == null || root == null) {
            return;
        }
        if (!flight.tryStartCombatAbilityCooldown(slot, now, ability.cooldownSeconds())) {
            return;
        }
        source.getHybridBody().aimTicks = AIM_TICKS;
        InteractionContext context = InteractionContext.forInteraction(manager, npcRef, InteractionType.Primary, store);
        manager.queueExecuteChain(manager.initChain(InteractionType.Primary, context, root, false));
        UUIDComponent identity = store.getComponent(riderRef, UUIDComponent.getComponentType());
        ActivityRuntime.publishAvatarFlight(ActivityIds.FLIGHT_COMBAT_ABILITY,
                identity == null ? null : identity.getUuid(), flight.getConfigId(), slot.getSerializedKey(),
                ability.rootInteractionId());
    }

    private static Ref<EntityStore> sourceNpc(@Nonnull Store<EntityStore> store, @Nonnull Ref<EntityStore> riderRef) {
        ComponentType<EntityStore, AvatarFlightMountSessionComponent> sessionType =
                AvatarFlightMountSessionComponent.getComponentType();
        AvatarFlightMountSessionComponent session = sessionType == null ? null : store.getComponent(riderRef, sessionType);
        if (session == null || session.getSourceNpcUuid().isBlank() || store.getExternalData() == null
                || store.getExternalData().getWorld() == null) {
            return null;
        }
        try {
            Ref<EntityStore> npcRef = store.getExternalData().getWorld()
                    .getEntityRef(UUID.fromString(session.getSourceNpcUuid()));
            return npcRef != null && npcRef.isValid() ? npcRef : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
