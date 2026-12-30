package com.alechilles.alecstamework.companion.leveling;

import com.alechilles.alecstamework.api.CompanionLevelingResult;
import com.alechilles.alecstamework.api.ProgressionMutationStatus;
import com.alechilles.alecstamework.companion.flow.CompanionBodies;
import com.alechilles.alecstamework.companion.leveling.CompanionLevelingUpdates.Change;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.npc.components.TameworkLevelingComponent;
import com.alechilles.alecstamework.npc.progression.CompanionLevelingService;
import com.alechilles.alecstamework.npc.progression.CompanionRoleIdResolver;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Changes the level of a loaded companion. The work is always queued on the body's world, also when the
 * caller is already on that thread: a caller inside a system callback may not write to the store, and the
 * queue runs outside any system.
 */
public final class HytaleLevelingBodies implements CompanionLevelingUpdates.LiveBody {
    private final Function<UUID, Ref<EntityStore>> loaded;

    /** @param loaded a profile's loaded body, or null; {@code LoadedBodies::get} */
    public HytaleLevelingBodies(@Nonnull Function<UUID, Ref<EntityStore>> loaded) {
        this.loaded = Objects.requireNonNull(loaded, "loaded");
    }

    @Override
    @Nullable
    public CompletableFuture<CompanionLevelingResult> change(@Nonnull UUID profileId, @Nonnull Change change) {
        Ref<EntityStore> body = loaded.apply(profileId);
        World world = body == null ? null : CompanionBodies.worldOf(body);
        if (world == null || !world.isAlive()) {
            return null;
        }
        CompletableFuture<CompanionLevelingResult> outcome = new CompletableFuture<>();
        try {
            world.execute(() -> {
                try {
                    outcome.complete(body.isValid() ? changeBody(body, change) : null);
                } catch (RuntimeException | LinkageError failure) {
                    outcome.completeExceptionally(failure);
                }
            });
        } catch (RuntimeException notAccepting) {
            // World#execute throws when the world no longer accepts tasks; the task was not queued.
            return null;
        }
        return outcome;
    }

    private static CompanionLevelingResult changeBody(Ref<EntityStore> body, Change change) {
        Store<EntityStore> store = body.getStore();
        String roleId = CompanionRoleIdResolver.resolveRoleId(body, store);
        TwLevelingConfig config = CompanionLevelingUpdates.enabledConfig(roleId);
        if (config == null) {
            return CompanionLevelingUpdates.unsupported(roleId);
        }
        CompanionLevelingService.LevelingSnapshot before = current(body, store, config);
        boolean applied;
        boolean talentsReset = false;
        switch (change) {
            case Change.AwardXp award -> applied = CompanionLevelingService.awardXp(body, store, roleId, award.xp()).applied();
            case Change.SetLevel set -> {
                CompanionLevelingService.SetLevelResult result = CompanionLevelingService.setLevel(body, store, set.level());
                applied = result.applied();
                talentsReset = result.talentsReset();
            }
        }
        return applied ? CompanionLevelingUpdates.applied(before, current(body, store, config), talentsReset)
                : CompanionLevelingResult.notApplied(ProgressionMutationStatus.UNSUPPORTED,
                        "This companion cannot level: it must be tamed or owned.");
    }

    private static CompanionLevelingService.LevelingSnapshot current(Ref<EntityStore> body, Store<EntityStore> store,
                                                                     TwLevelingConfig config) {
        TameworkLevelingComponent component =
                store.getComponent(body, TameworkLevelingComponent.getComponentType());
        return CompanionLevelingService.snapshotOf(component, config);
    }
}
