package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.modules.entity.tracker.EntityVisibilityFilter;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Hides a rider from everyone but themselves while the mount's model draws a stand-in
 * for them. Other players see that stand-in instead, and the rider still needs their own
 * entity. Without a stand-in the real rider stays visible on the passenger seat.
 */
public final class MountedFlightRiderVisibilityFilter extends EntityVisibilityFilter {
    private final ComponentType<EntityStore, MountedFlightComponent> flightType;

    public MountedFlightRiderVisibilityFilter(@Nonnull ComponentType<EntityStore, MountedFlightComponent> flightType) {
        this.flightType = flightType;
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return flightType;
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
        return hides(viewerChunk.getReferenceTo(viewerIndex), targetRef,
                commandBuffer.getComponent(targetRef, flightType));
    }

    static boolean hides(@Nullable Ref<EntityStore> viewerRef,
                         @Nonnull Ref<EntityStore> targetRef,
                         @Nullable MountedFlightComponent targetFlight) {
        return targetFlight != null && targetFlight.isStandInShown()
                && !targetRef.equals(viewerRef);
    }
}
