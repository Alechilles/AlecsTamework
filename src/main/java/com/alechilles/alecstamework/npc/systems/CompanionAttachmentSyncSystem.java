package com.alechilles.alecstamework.npc.systems;

import com.alechilles.alecstamework.npc.components.TameworkAttachmentsComponent;
import com.alechilles.alecstamework.npc.progression.CompanionAttachmentStateService;
import com.alechilles.alecstamework.util.StoreScopedState;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.server.core.asset.type.model.config.Model;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Periodically reapplies persisted companion attachments after model/role changes.
 */
public final class CompanionAttachmentSyncSystem extends TickingSystem<EntityStore> {
    private static final long SWEEP_INTERVAL_MS = 750L;

    private final StoreScopedState<TickState> statesByStore = new StoreScopedState<>(TickState::new);

    @Override
    public void tick(float dt, int systemIndex, @Nonnull Store<EntityStore> store) {
        TickState tickState = statesByStore.get(store);
        long nowMs = System.currentTimeMillis();
        if (nowMs < tickState.nextSweepAtMs) {
            return;
        }
        tickState.nextSweepAtMs = nowMs + SWEEP_INTERVAL_MS;

        ComponentType<EntityStore, NPCComponent> npcType = NPCComponent.getComponentType();
        ComponentType<EntityStore, TameworkAttachmentsComponent> attachmentsType =
                TameworkAttachmentsComponent.getComponentType();
        if (npcType == null || attachmentsType == null) {
            return;
        }

        List<Ref<EntityStore>> candidates = tickState.candidates;
        HashSet<UUID> activeNpcIds = tickState.activeNpcIds;
        candidates.clear();
        activeNpcIds.clear();
        store.forEachChunk(
                Query.and(npcType, attachmentsType),
                (ArchetypeChunk<EntityStore> chunk, CommandBuffer<EntityStore> commandBuffer) -> {
                    int size = chunk.size();
                    for (int i = 0; i < size; i++) {
                        Ref<EntityStore> ref = chunk.getReferenceTo(i);
                        NPCComponent npc = chunk.getComponent(i, npcType);
                        TameworkAttachmentsComponent attachments = chunk.getComponent(i, attachmentsType);
                        if (ref == null || !ref.isValid() || attachments == null || attachments.getAttachmentIds().isEmpty()) {
                            continue;
                        }
                        UUIDComponent uuidComponent = npc != null
                                ? chunk.getComponent(i, UUIDComponent.getComponentType())
                                : null;
                        if (uuidComponent != null && uuidComponent.getUuid() != null) {
                            activeNpcIds.add(uuidComponent.getUuid());
                        }
                        candidates.add(ref);
                    }
                }
        );
        pruneInactiveKeys(tickState.lastSyncedFingerprintByNpc, activeNpcIds);
        for (Ref<EntityStore> ref : candidates) {
            if (ref == null || !ref.isValid()) {
                continue;
            }
            NPCComponent npc = store.getComponent(ref, npcType);
            boolean harvestCooldownActive =
                    CompanionAttachmentSyncGuards.shouldDeferForHarvestCooldown(ref, npc, store);
            TameworkAttachmentsComponent attachments = store.getComponent(ref, attachmentsType);
            AttachmentSyncFingerprint beforeSync =
                    buildFingerprint(ref, store, npc, attachments, harvestCooldownActive);
            if (beforeSync != null && beforeSync.equals(tickState.lastSyncedFingerprintByNpc.get(beforeSync.npcUuid()))) {
                continue;
            }
            if (harvestCooldownActive) {
                CompanionAttachmentStateService.syncLinkedAttachmentsDuringHarvestCooldown(ref, store);
            } else {
                CompanionAttachmentStateService.syncStoredAttachments(ref, store);
            }
            AttachmentSyncFingerprint afterSync = buildFingerprint(
                    ref,
                    store,
                    store.getComponent(ref, npcType),
                    store.getComponent(ref, attachmentsType),
                    harvestCooldownActive
            );
            if (afterSync != null) {
                tickState.lastSyncedFingerprintByNpc.put(afterSync.npcUuid(), afterSync);
            }
        }
    }

    @Nullable
    private static AttachmentSyncFingerprint buildFingerprint(@Nonnull Ref<EntityStore> ref,
                                                             @Nonnull Store<EntityStore> store,
                                                             @Nullable NPCComponent npc,
                                                             @Nullable TameworkAttachmentsComponent attachments,
                                                             boolean harvestCooldownActive) {
        UUIDComponent uuidComponent = npc != null
                ? store.getComponent(ref, UUIDComponent.getComponentType())
                : null;
        UUID npcUuid = uuidComponent != null ? uuidComponent.getUuid() : null;
        if (npcUuid == null || attachments == null || attachments.getAttachmentIds().isEmpty()) {
            return null;
        }
        ModelComponent modelComponent = store.getComponent(ref, ModelComponent.getComponentType());
        Model model = modelComponent != null ? modelComponent.getModel() : null;
        String modelAssetId = model != null ? model.getModelAssetId() : null;
        Map<String, String> currentAttachmentIds = model != null ? model.getRandomAttachmentIds() : null;
        return new AttachmentSyncFingerprint(
                npcUuid,
                normalize(modelAssetId),
                normalize(attachments.getConfigId()),
                stableMapHash(attachments.getAttachmentIds()),
                attachments.getAttachmentIds().size(),
                stableMapHash(currentAttachmentIds),
                currentAttachmentIds != null ? currentAttachmentIds.size() : 0,
                harvestCooldownActive
        );
    }

    private static int stableMapHash(@Nullable Map<?, ?> values) {
        return values == null || values.isEmpty() ? 0 : values.hashCode();
    }

    static <T> void pruneInactiveKeys(@Nonnull Map<UUID, T> valuesByNpc,
                                      @Nonnull HashSet<UUID> activeNpcIds) {
        if (valuesByNpc.isEmpty()) {
            return;
        }
        if (activeNpcIds.isEmpty()) {
            valuesByNpc.clear();
            return;
        }
        for (UUID npcUuid : new ArrayList<>(valuesByNpc.keySet())) {
            if (npcUuid == null || activeNpcIds.contains(npcUuid)) {
                continue;
            }
            valuesByNpc.remove(npcUuid);
        }
    }

    @Nullable
    private static String normalize(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    private record AttachmentSyncFingerprint(@Nonnull UUID npcUuid,
                                             @Nullable String modelAssetId,
                                             @Nullable String configId,
                                             int persistedAttachmentsHash,
                                             int persistedAttachmentCount,
                                             int currentAttachmentsHash,
                                             int currentAttachmentCount,
                                             boolean harvestCooldownActive) {
    }

    private static final class TickState {
        private long nextSweepAtMs;
        private final List<Ref<EntityStore>> candidates = new ArrayList<>();
        private final HashSet<UUID> activeNpcIds = new HashSet<>();
        private final Map<UUID, AttachmentSyncFingerprint> lastSyncedFingerprintByNpc = new HashMap<>();
    }
}
