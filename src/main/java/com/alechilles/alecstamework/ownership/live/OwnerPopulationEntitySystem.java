package com.alechilles.alecstamework.ownership.live;

import com.alechilles.alecstamework.npc.components.TameworkOwnerComponent;
import com.alechilles.alecstamework.npc.progression.CompanionRoleIdResolver;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Adds and removes loaded NPCs from the non-persistent owner population index.
 */
public final class OwnerPopulationEntitySystem extends RefSystem<EntityStore> {
    private final OwnerPopulationLiveIndex index;
    private final ComponentType<EntityStore, NPCComponent> npcType;
    private final ComponentType<EntityStore, TameworkOwnerComponent> ownerType;
    private final Query<EntityStore> query;

    public OwnerPopulationEntitySystem(
            @Nonnull OwnerPopulationLiveIndex index,
            @Nonnull ComponentType<EntityStore, NPCComponent> npcType,
            @Nonnull ComponentType<EntityStore, TameworkOwnerComponent> ownerType
    ) {
        this.index = Objects.requireNonNull(index, "index");
        this.npcType = Objects.requireNonNull(npcType, "npcType");
        this.ownerType = Objects.requireNonNull(ownerType, "ownerType");
        this.query = Query.and(npcType, ownerType);
    }

    @Override
    public void onEntityAdded(@Nonnull Ref<EntityStore> reference,
                              @Nonnull AddReason reason,
                              @Nonnull Store<EntityStore> store,
                              @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        observe(reference, store);
    }

    @Override
    public void onEntityRemove(@Nonnull Ref<EntityStore> reference,
                               @Nonnull RemoveReason reason,
                               @Nonnull Store<EntityStore> store,
                               @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        index.remove(npcUuid(reference, store));
    }

    private void observe(Ref<EntityStore> reference, Store<EntityStore> store) {
        TameworkOwnerComponent owner = store.getComponent(reference, ownerType);
        index.observe(
                npcUuid(reference, store),
                owner == null ? null : owner.getOwnerId(),
                worldName(store),
                CompanionRoleIdResolver.resolveRoleId(reference, store)
        );
    }

    /** The NPC's UUID, or null when the entity has no NPC component or no UUID component. */
    @Nullable
    private UUID npcUuid(Ref<EntityStore> reference, Store<EntityStore> store) {
        if (store.getComponent(reference, npcType) == null) {
            return null;
        }
        UUIDComponent uuid = store.getComponent(reference, UUIDComponent.getComponentType());
        return uuid == null ? null : uuid.getUuid();
    }

    @Nullable
    private static String worldName(Store<EntityStore> store) {
        EntityStore entityStore = store.getExternalData();
        World world = entityStore == null ? null : entityStore.getWorld();
        return world == null ? null : world.getName();
    }

    @Override
    public Query<EntityStore> getQuery() {
        return query;
    }
}
