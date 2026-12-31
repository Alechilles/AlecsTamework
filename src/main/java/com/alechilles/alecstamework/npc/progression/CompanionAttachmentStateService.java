package com.alechilles.alecstamework.npc.progression;

import com.alechilles.alecstamework.config.assets.TwAttachmentMigrationConfig;
import com.alechilles.alecstamework.npc.components.TameworkAttachmentsComponent;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Keeps persisted attachment selections applied to runtime NPC models across role/model changes.
 */
public final class CompanionAttachmentStateService {
    private CompanionAttachmentStateService() {
    }

    public static void seedStoredAttachments(@Nullable Ref<EntityStore> npcRef,
                                             @Nullable Store<EntityStore> store) {
        seedStoredAttachments(npcRef, store, false, false);
    }

    /**
     * @param harvestCooldownActive keeps harvested slots (for example a sheared fleece) empty; the sync system
     *                              fills them again once the cooldown ends
     */
    public static void seedStoredAttachmentsOnLoad(@Nullable Ref<EntityStore> npcRef,
                                                   @Nullable Store<EntityStore> store,
                                                   boolean harvestCooldownActive) {
        seedStoredAttachments(npcRef, store, true, harvestCooldownActive);
    }

    private static void seedStoredAttachments(@Nullable Ref<EntityStore> npcRef,
                                              @Nullable Store<EntityStore> store,
                                              boolean forceApplyPersistedSelections,
                                              boolean harvestCooldownActive) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return;
        }
        ComponentType<EntityStore, TameworkAttachmentsComponent> type = TameworkAttachmentsComponent.getComponentType();
        if (type == null) {
            return;
        }
        TameworkAttachmentsComponent persisted = store.getComponent(npcRef, type);
        if (forceApplyPersistedSelections) {
            Map<String, String> current = CompanionModelAttachmentService.resolveCurrentAttachments(npcRef, store);
            ModelAsset modelAsset = CompanionModelAttachmentService.resolveModelAsset(npcRef, store);
            Map<String, String> expected = resolveLoadSelections(modelAsset,
                    persisted != null ? persisted.getAttachmentIds() : null, current,
                    TwAttachmentMigrationConfig.resolveForRole(CompanionRoleIdResolver.resolveRoleId(npcRef, store)));
            if (expected.isEmpty()) {
                return;
            }
            if (persisted == null || !expected.equals(persisted.getAttachmentIds())) {
                persistAttachments(npcRef, store, type, persisted != null ? persisted.getConfigId() : null, expected);
            }
            // A loaded model can have matching IDs but stale rendered attachments.
            applyResolvedSelections(npcRef, store, harvestCooldownActive
                    ? withoutHarvestedSlots(expected, persisted != null ? persisted.getAttachmentIds() : null, current)
                    : expected);
            return;
        }
        if (persisted != null && !persisted.getAttachmentIds().isEmpty()) {
            Map<String, String> expected = resolveSupportedSelections(npcRef, store, persisted.getAttachmentIds());
            if (expected.isEmpty()) {
                return;
            }
            boolean persistedChanged = !expected.equals(persisted.getAttachmentIds());
            if (persistedChanged) {
                persistAttachments(npcRef, store, type, persisted.getConfigId(), expected);
            }
            Map<String, String> current = CompanionModelAttachmentService.resolveCurrentAttachments(npcRef, store);
            if (shouldApplyResolvedSelections(persistedChanged, expected, current)) {
                applyResolvedSelections(npcRef, store, expected);
            }
            return;
        }

        Map<String, String> rawCurrent = CompanionModelAttachmentService.resolveCurrentAttachments(npcRef, store);
        Map<String, String> current = resolveCurrentSupportedSelections(npcRef, store);
        if (current.isEmpty()) {
            return;
        }
        persistAttachments(npcRef, store, type, persisted != null ? persisted.getConfigId() : null, current);
        if (!current.equals(rawCurrent)) {
            applyResolvedSelections(npcRef, store, current);
        }
    }

    /**
     * Resolves a loaded appearance: saved choices win, then migrations, then normal model weights. Linked
     * migration rules run last so their target slots always follow the final source selection.
     */
    @Nonnull
    static Map<String, String> resolveLoadSelections(@Nullable ModelAsset modelAsset,
                                                    @Nullable Map<String, String> stored,
                                                    @Nullable Map<String, String> current,
                                                    @Nullable TwAttachmentMigrationConfig migrationConfig) {
        Map<String, Set<String>> options = CompanionModelAttachmentService.resolveAttachmentOptionIds(modelAsset);
        HashMap<String, String> selections = new HashMap<>(
                CompanionModelAttachmentService.filterAttachmentSelections(current, options));
        selections.putAll(CompanionModelAttachmentService.filterAttachmentSelections(stored, options));
        selections.putAll(CompanionAttachmentMigrationService.applyConfiguredMigrations(
                migrationConfig, selections, options));
        if (modelAsset != null && !selections.keySet().containsAll(options.keySet())) {
            Map<String, String> rolled = CompanionModelAttachmentService.filterAttachmentSelections(
                    modelAsset.generateRandomAttachmentIds(), options);
            rolled.forEach(selections::putIfAbsent);
            if (migrationConfig != null && migrationConfig.hasLinkedRules()) {
                // A freshly rolled source slot must still drive its linked target slot.
                selections.putAll(CompanionAttachmentMigrationService.applyConfiguredMigrations(
                        migrationConfig, selections, options));
            }
        }
        return Map.copyOf(selections);
    }

    /**
     * Leaves out slots that harvesting emptied: stored before, but missing from the saved model. Slots still shown
     * and slots a pack added since get the resolved choice. With nothing stored, a missing slot could be either, so
     * it stays empty until the cooldown ends.
     */
    @Nonnull
    static Map<String, String> withoutHarvestedSlots(@Nonnull Map<String, String> expected,
                                                     @Nullable Map<String, String> stored,
                                                     @Nonnull Map<String, String> current) {
        boolean nothingStored = stored == null || stored.isEmpty();
        HashMap<String, String> shown = new HashMap<>(expected);
        shown.keySet().removeIf(slot -> !current.containsKey(slot) && (nothingStored || stored.containsKey(slot)));
        return Map.copyOf(shown);
    }

    public static void replaceStoredAttachmentsWithCurrent(@Nullable Ref<EntityStore> npcRef,
                                                           @Nullable Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return;
        }
        ComponentType<EntityStore, TameworkAttachmentsComponent> type = TameworkAttachmentsComponent.getComponentType();
        if (type == null) {
            return;
        }

        Map<String, String> current = resolveCurrentSupportedSelections(npcRef, store);
        if (current.isEmpty()) {
            return;
        }
        TameworkAttachmentsComponent persisted = store.getComponent(npcRef, type);
        if (persisted != null && current.equals(persisted.getAttachmentIds())) {
            return;
        }
        persistAttachments(npcRef, store, type, persisted != null ? persisted.getConfigId() : null, current);
        applyResolvedSelections(npcRef, store, current);
    }

    public static void syncStoredAttachments(@Nullable Ref<EntityStore> npcRef,
                                             @Nullable Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return;
        }
        ComponentType<EntityStore, TameworkAttachmentsComponent> type = TameworkAttachmentsComponent.getComponentType();
        if (type == null) {
            return;
        }
        TameworkAttachmentsComponent persisted = store.getComponent(npcRef, type);
        if (persisted == null || persisted.getAttachmentIds().isEmpty()) {
            return;
        }

        Map<String, String> expected = resolveSupportedSelections(npcRef, store, persisted.getAttachmentIds());
        if (expected.isEmpty()) {
            return;
        }
        boolean persistedChanged = !expected.equals(persisted.getAttachmentIds());
        if (persistedChanged) {
            persistAttachments(npcRef, store, type, persisted.getConfigId(), expected);
        }
        Map<String, String> current = CompanionModelAttachmentService.resolveCurrentAttachments(npcRef, store);
        if (!shouldApplyResolvedSelections(persistedChanged, expected, current)) {
            return;
        }
        applyResolvedSelections(npcRef, store, expected);
    }

    /**
     * Keeps shown linked slots matched while a harvest cooldown runs, without filling the harvested ones. The role
     * regrows its own default (such as white wool) on its own timer, and the other harvest timer can still be running.
     */
    public static void syncLinkedAttachmentsDuringHarvestCooldown(@Nullable Ref<EntityStore> npcRef,
                                                                  @Nullable Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return;
        }
        TwAttachmentMigrationConfig migrationConfig =
                TwAttachmentMigrationConfig.resolveForRole(CompanionRoleIdResolver.resolveRoleId(npcRef, store));
        if (migrationConfig == null || !migrationConfig.hasLinkedRules()) {
            return;
        }
        Map<String, String> current = CompanionModelAttachmentService.resolveCurrentAttachments(npcRef, store);
        Map<String, String> linked = withLinkedShownSlots(migrationConfig, current,
                CompanionModelAttachmentService.resolveAttachmentOptionIds(
                        CompanionModelAttachmentService.resolveModelAsset(npcRef, store)));
        if (!linked.equals(current)) {
            applyResolvedSelections(npcRef, store, linked);
        }
    }

    /** Applies linked rules to the slots a model shows and leaves its empty slots empty. */
    @Nonnull
    static Map<String, String> withLinkedShownSlots(@Nonnull TwAttachmentMigrationConfig migrationConfig,
                                                    @Nonnull Map<String, String> current,
                                                    @Nonnull Map<String, Set<String>> options) {
        HashMap<String, String> linked = new HashMap<>(
                CompanionAttachmentMigrationService.applyConfiguredMigrations(migrationConfig, current, options));
        linked.keySet().retainAll(current.keySet());
        return Map.copyOf(linked);
    }

    static boolean shouldApplyResolvedSelections(boolean persistedChanged,
                                                 @Nullable Map<String, String> expected,
                                                 @Nullable Map<String, String> current) {
        if (expected == null || expected.isEmpty()) {
            return false;
        }
        return persistedChanged || current == null || !expected.equals(current);
    }

    @Nonnull
    private static Map<String, String> resolveCurrentSupportedSelections(@Nullable Ref<EntityStore> npcRef,
                                                                         @Nullable Store<EntityStore> store) {
        return resolveSupportedSelections(
                npcRef,
                store,
                CompanionModelAttachmentService.resolveCurrentAttachments(npcRef, store)
        );
    }

    @Nonnull
    private static Map<String, String> resolveSupportedSelections(@Nullable Ref<EntityStore> npcRef,
                                                                  @Nullable Store<EntityStore> store,
                                                                  @Nullable Map<String, String> selections) {
        Map<String, Set<String>> attachmentOptions = CompanionModelAttachmentService.resolveAttachmentOptionIds(
                CompanionModelAttachmentService.resolveModelAsset(npcRef, store)
        );
        if (attachmentOptions.isEmpty()) {
            return Map.of();
        }
        Map<String, String> filtered = CompanionModelAttachmentService.filterAttachmentSelections(selections, attachmentOptions);
        String roleId = CompanionRoleIdResolver.resolveRoleId(npcRef, store);
        TwAttachmentMigrationConfig migrationConfig = TwAttachmentMigrationConfig.resolveForRole(roleId);
        Map<String, String> migrated = CompanionAttachmentMigrationService.applyConfiguredMigrations(
                migrationConfig,
                filtered,
                attachmentOptions
        );
        return CompanionModelAttachmentService.filterAttachmentSelections(migrated, attachmentOptions);
    }

    private static void persistAttachments(@Nonnull Ref<EntityStore> npcRef,
                                           @Nonnull Store<EntityStore> store,
                                           @Nonnull ComponentType<EntityStore, TameworkAttachmentsComponent> type,
                                           @Nullable String configId,
                                           @Nonnull Map<String, String> attachments) {
        store.putComponent(npcRef, type, new TameworkAttachmentsComponent(configId, attachments));
    }

    private static void applyResolvedSelections(@Nonnull Ref<EntityStore> npcRef,
                                                @Nonnull Store<EntityStore> store,
                                                @Nonnull Map<String, String> attachments) {
        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        CompanionModelAttachmentService.applyAttachments(npcRef, npc, store, attachments);
    }
}
