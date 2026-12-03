package com.alechilles.alecstamework.avatarflight;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityVisibilityFilter;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;

/**
 * Hides parked avatar-flight source NPCs from every entity viewer until their session ends.
 * Hybrid sources are not hidden: the rider sits on them.
 *
 * <p>Hytale 0.8 removed the find-visible-entities system group that this system used to join
 * after visibility collection. The entity tracker now asks registered
 * {@link EntityVisibilityFilter}s on the world thread each tick, so the source component alone
 * selects what is hidden and removing it shows the NPC again on the next tick.</p>
 */
public final class AvatarFlightSourceVisibilitySystem extends EntityVisibilityFilter {
    private final ComponentType<EntityStore, AvatarFlightSourceComponent> sourceType;

    /**
     * @param sourceType the avatar-flight source marker that hides an NPC
     * @param viewerType unused since Hytale 0.8; the tracker applies filters to every viewer
     */
    public AvatarFlightSourceVisibilitySystem(
            @Nonnull ComponentType<EntityStore, AvatarFlightSourceComponent> sourceType,
            @Nonnull ComponentType<EntityStore, EntityTrackerSystems.EntityViewer> viewerType) {
        this.sourceType = sourceType;
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return sourceType;
    }

    @Override
    public boolean appliesTo(@Nonnull ArchetypeChunk<EntityStore> viewerChunk,
                             int viewerIndex,
                             @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        return true;
    }

    @Override
    public boolean isHidden(@Nonnull ArchetypeChunk<EntityStore> viewerChunk,
                            int viewerIndex,
                            @Nonnull Ref<EntityStore> targetRef,
                            @Nonnull CommandBuffer<EntityStore> commandBuffer) {
        // A hybrid source is the mount everyone sees the rider on, so it stays visible.
        AvatarFlightSourceComponent source = commandBuffer.getComponent(targetRef, sourceType);
        return source == null || !source.isHybrid();
    }
}
