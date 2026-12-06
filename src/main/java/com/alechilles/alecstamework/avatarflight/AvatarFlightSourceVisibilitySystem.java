package com.alechilles.alecstamework.avatarflight;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityVisibilityFilter;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;

/** Hides parked avatar-flight source NPCs from every entity viewer until their session ends. */
public final class AvatarFlightSourceVisibilitySystem extends EntityVisibilityFilter {
    private final ComponentType<EntityStore, AvatarFlightSourceComponent> sourceType;
    private final ComponentType<EntityStore, EntityTrackerSystems.EntityViewer> viewerType;
    public AvatarFlightSourceVisibilitySystem(
            @Nonnull ComponentType<EntityStore, AvatarFlightSourceComponent> sourceType,
            @Nonnull ComponentType<EntityStore, EntityTrackerSystems.EntityViewer> viewerType) {
        this.sourceType = sourceType;
        this.viewerType = viewerType;
    }

    @Override
    public boolean appliesTo(@Nonnull ArchetypeChunk<EntityStore> viewerChunk,
                             int viewerIndex,
                             @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        return viewerChunk.getComponent(viewerIndex, viewerType) != null;
    }

    @Override
    public boolean isHidden(@Nonnull ArchetypeChunk<EntityStore> viewerChunk,
                            int viewerIndex,
                            @Nonnull Ref<EntityStore> targetRef,
                            @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        return true;
    }

    @Nonnull @Override public Query<EntityStore> getQuery() { return sourceType; }
}
