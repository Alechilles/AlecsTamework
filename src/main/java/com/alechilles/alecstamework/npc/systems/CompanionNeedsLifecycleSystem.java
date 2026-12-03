package com.alechilles.alecstamework.npc.systems;

import com.alechilles.alecstamework.npc.components.TameworkTamedComponent;
import com.alechilles.alecstamework.npc.progression.CompanionNeedsRuntimeRegistry;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nonnull;

/** Observes tamed NPC lifecycle changes and updates the store-scoped needs registry. */
public final class CompanionNeedsLifecycleSystem extends RefSystem<EntityStore> {
    private final CompanionNeedsRuntimeRegistry registry;
    private final ComponentType<EntityStore, NPCComponent> npcType;
    private final ComponentType<EntityStore, TameworkTamedComponent> tamedType;
    private final Query<EntityStore> query;

    public CompanionNeedsLifecycleSystem(
            @Nonnull CompanionNeedsRuntimeRegistry registry,
            @Nonnull ComponentType<EntityStore, NPCComponent> npcType,
            @Nonnull ComponentType<EntityStore, TameworkTamedComponent> tamedType) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.npcType = Objects.requireNonNull(npcType, "npcType");
        this.tamedType = Objects.requireNonNull(tamedType, "tamedType");
        this.query = Query.and(npcType, tamedType);
    }

    @Override
    public void onEntityAdded(@Nonnull Ref<EntityStore> reference,
                              @Nonnull AddReason reason,
                              @Nonnull Store<EntityStore> store,
                              @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        NPCComponent npc = store.getComponent(reference, npcType);
        TameworkTamedComponent tamed = store.getComponent(reference, tamedType);
        if (npc == null || tamed == null || !tamed.isTamed()) {
            return;
        }
        UUID npcId = resolveNpcId(reference, store);
        if (npcId != null) {
            registry.register(store, npcId, System.currentTimeMillis());
        }
    }

    @Override
    public void onEntityRemove(@Nonnull Ref<EntityStore> reference,
                               @Nonnull RemoveReason reason,
                               @Nonnull Store<EntityStore> store,
                               @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        NPCComponent npc = store.getComponent(reference, npcType);
        UUID npcId = npc == null ? null : resolveNpcId(reference, store);
        if (npcId != null) {
            registry.remove(store, npcId);
        }
    }

    private static UUID resolveNpcId(@Nonnull Ref<EntityStore> reference, @Nonnull Store<EntityStore> store) {
        UUIDComponent uuidComponent = store.getComponent(reference, UUIDComponent.getComponentType());
        return uuidComponent == null ? null : uuidComponent.getUuid();
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }
}
