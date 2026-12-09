package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.mountedflight.MountedFlightMountLifecycleService;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.role.Role;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Starts the mounted-flight mount mode after optimized interaction requirements pass. */
final class MountedFlightMountStarter {
    private final MountedFlightMountLifecycleService lifecycle = new MountedFlightMountLifecycleService();

    boolean start(@Nonnull Store<EntityStore> store,
                  @Nonnull Ref<EntityStore> npcRef,
                  @Nonnull Ref<EntityStore> playerRef,
                  @Nonnull Role role,
                  @Nullable String configId) {
        return lifecycle.start(store, npcRef, playerRef, role, configId).ok();
    }
}
