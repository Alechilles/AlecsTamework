package com.alechilles.alecstamework.npc.progression;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.assets.TwAttachmentEffectConfig;
import com.hypixel.hytale.assetstore.map.IndexedLookupTableAssetMap;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect;
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.RemovalBehavior;
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import javax.annotation.Nonnull;

/** Keeps the entity effects granted by equipped attachments active on a companion. World thread only. */
public final class CompanionAttachmentEffectService {
    private static final int UNKNOWN_EFFECT = Integer.MIN_VALUE;
    private static final Set<String> MISSING_EFFECT_WARNINGS = ConcurrentHashMap.newKeySet();

    private CompanionAttachmentEffectService() {
    }

    /** Returns whether the companion's active effects differ from the ones its attachments grant. */
    public static boolean needsSync(@Nonnull Ref<EntityStore> npcRef, @Nonnull Store<EntityStore> store) {
        return !resolveChanges(npcRef, store).isEmpty();
    }

    /** Adds missing attachment effects and removes managed effects whose attachment is no longer selected. */
    public static void sync(@Nonnull Ref<EntityStore> npcRef, @Nonnull Store<EntityStore> store) {
        Changes changes = resolveChanges(npcRef, store);
        if (changes.isEmpty()) {
            return;
        }
        EffectControllerComponent controller =
                store.getComponent(npcRef, EffectControllerComponent.getComponentType());
        IndexedLookupTableAssetMap<String, EntityEffect> effects = EntityEffect.getAssetMap();
        for (String effectId : changes.toRemove()) {
            controller.removeEffect(npcRef, effects.getIndex(effectId), RemovalBehavior.COMPLETE, store);
        }
        for (String effectId : changes.toAdd()) {
            int effectIndex = effects.getIndex(effectId);
            // Equipment lasts until it is taken off, whatever duration the effect asset declares.
            controller.addInfiniteEffect(npcRef, effectIndex, effects.getAsset(effectIndex), store);
        }
        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        if (npc != null) {
            npc.invalidateCachedHorizontalSpeedMultiplier();
        }
    }

    @Nonnull
    private static Changes resolveChanges(@Nonnull Ref<EntityStore> npcRef, @Nonnull Store<EntityStore> store) {
        TwAttachmentEffectConfig.EffectIndex index = TwAttachmentEffectConfig.getIndex();
        if (index.managedEffectIds().isEmpty() || !npcRef.isValid()) {
            return Changes.NONE;
        }
        EffectControllerComponent controller =
                store.getComponent(npcRef, EffectControllerComponent.getComponentType());
        IndexedLookupTableAssetMap<String, EntityEffect> effects = EntityEffect.getAssetMap();
        if (controller == null || effects == null) {
            return Changes.NONE;
        }
        Map<String, String> attachments = CompanionModelAttachmentService.resolveCurrentAttachments(npcRef, store);
        Set<String> granted = index.resolve(attachments);
        Set<String> available = new HashSet<>();
        Set<String> active = new HashSet<>();
        for (String effectId : index.managedEffectIds()) {
            int effectIndex = effects.getIndex(effectId);
            if (effectIndex == UNKNOWN_EFFECT || effects.getAsset(effectIndex) == null) {
                if (granted.contains(effectId)) {
                    warnMissingEffect(effectId);
                }
                continue;
            }
            available.add(effectId);
            if (controller.getActiveEffects().containsKey(effectIndex)) {
                active.add(effectId);
            }
        }
        return planChanges(granted, available, active);
    }

    /**
     * Plans the effect changes for one companion.
     *
     * @param granted effects the current attachments grant
     * @param available managed effects whose asset is loaded
     * @param active managed effects currently on the companion
     */
    @Nonnull
    static Changes planChanges(@Nonnull Set<String> granted,
                               @Nonnull Set<String> available,
                               @Nonnull Set<String> active) {
        Set<String> toAdd = new HashSet<>(granted);
        toAdd.retainAll(available);
        toAdd.removeAll(active);
        Set<String> toRemove = new HashSet<>(active);
        toRemove.removeAll(granted);
        return toAdd.isEmpty() && toRemove.isEmpty() ? Changes.NONE : new Changes(toAdd, toRemove);
    }

    private static void warnMissingEffect(@Nonnull String effectId) {
        if (!MISSING_EFFECT_WARNINGS.add(effectId)) {
            return;
        }
        Tamework instance = Tamework.getInstance();
        if (instance != null && instance.getLogger() != null) {
            instance.getLogger().at(Level.WARNING).log(
                    "TwAttachmentEffectConfig names an entity effect that is not loaded: " + effectId);
        }
    }

    record Changes(@Nonnull Set<String> toAdd, @Nonnull Set<String> toRemove) {
        private static final Changes NONE = new Changes(Set.of(), Set.of());

        boolean isEmpty() {
            return toAdd.isEmpty() && toRemove.isEmpty();
        }
    }
}
