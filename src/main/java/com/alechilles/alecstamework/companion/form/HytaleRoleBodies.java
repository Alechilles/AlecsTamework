package com.alechilles.alecstamework.companion.form;

import com.alechilles.alecstamework.api.CompanionRoleChangeResult;
import com.alechilles.alecstamework.api.CompanionRoleChangeStatus;
import com.alechilles.alecstamework.companion.flow.CompanionBodies;
import com.alechilles.alecstamework.companion.form.CompanionRoleUpdates.Form;
import com.alechilles.alecstamework.companion.identity.CanonicalCompanionRolePolicy;
import com.alechilles.alecstamework.companion.live.CompanionSaves;
import com.alechilles.alecstamework.mountedflight.MountedFlightSourceComponent;
import com.alechilles.alecstamework.npc.components.TameworkAttachmentsComponent;
import com.alechilles.alecstamework.npc.components.TameworkLevelingComponent;
import com.alechilles.alecstamework.npc.components.TameworkLifeStageComponent;
import com.alechilles.alecstamework.npc.components.TameworkMountedGlideComponent;
import com.alechilles.alecstamework.npc.components.TameworkRideMountComponent;
import com.alechilles.alecstamework.npc.components.TameworkTalentsComponent;
import com.alechilles.alecstamework.npc.progression.CompanionFormService;
import com.alechilles.alecstamework.npc.progression.CompanionHealthStateService;
import com.alechilles.alecstamework.npc.progression.CompanionLifeStageService;
import com.alechilles.alecstamework.npc.progression.CompanionTalentService;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import com.hypixel.hytale.builtin.mounts.NPCMountComponent;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.systems.RoleChangeSystem;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Changes the role of a loaded companion through the engine's {@link RoleChangeSystem}, which takes the NPC out of
 * the store, swaps its role and model and adds it back at the end of a tick. Work is always queued on the body's
 * world, as in {@code HytaleLevelingBodies}. The engine does not say when it is done, so the body is looked for every
 * {@link #CHECK_MS} until it has the new role, at most {@link #CHECKS} times.
 */
public final class HytaleRoleBodies implements CompanionRoleUpdates.LiveBody {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    private static final long CHECK_MS = 50L;
    private static final int CHECKS = 100;

    private final Function<UUID, Ref<EntityStore>> loaded;

    /** @param loaded a profile's loaded body, or null; {@code LoadedBodies::get} */
    public HytaleRoleBodies(@Nonnull Function<UUID, Ref<EntityStore>> loaded) {
        this.loaded = Objects.requireNonNull(loaded, "loaded");
    }

    /** What the companion had before the change, which its new body is finished with. */
    private record Before(@Nullable TameworkAttachmentsComponent attachments, @Nullable Double healthPercent,
                          boolean talentsSpent) {
    }

    @Override
    @Nullable
    public CompletableFuture<CompanionRoleChangeResult> change(@Nonnull UUID profileId, @Nonnull Form form,
                                                               @Nonnull Supplier<CompanionRoleChangeResult> commit) {
        Ref<EntityStore> body = loaded.apply(profileId);
        World world = body == null ? null : CompanionBodies.worldOf(body);
        if (world == null || !world.isAlive()) {
            return null;
        }
        CompletableFuture<CompanionRoleChangeResult> outcome = new CompletableFuture<>();
        return queue(world, outcome, () -> request(world, profileId, body, form, commit, outcome)) ? outcome : null;
    }

    /** False when the world no longer accepts tasks; the task was not queued then. */
    private static boolean queue(World world, CompletableFuture<?> outcome, Runnable task) {
        try {
            world.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException | LinkageError failure) {
                    outcome.completeExceptionally(failure);
                }
            });
            return true;
        } catch (RuntimeException notAccepting) {
            return false;
        }
    }

    private void request(World world, UUID profileId, Ref<EntityStore> body, Form form,
                         Supplier<CompanionRoleChangeResult> commit,
                         CompletableFuture<CompanionRoleChangeResult> outcome) {
        if (!body.isValid()) {
            outcome.complete(null);
            return;
        }
        Store<EntityStore> store = body.getStore();
        NPCComponent npc = store.getComponent(body, NPCComponent.getComponentType());
        TameworkLifeStageComponent lifeStage = get(store, body, TameworkLifeStageComponent.getComponentType());
        CompanionRoleChangeResult refusal = refusal(store, body, npc, lifeStage);
        if (refusal != null) {
            outcome.complete(refusal);
            return;
        }
        CompanionRoleChangeResult committed = commit.get();
        if (committed == null || !committed.applied()) {
            outcome.complete(committed);
            return;
        }
        TameworkTalentsComponent talents = get(store, body, TameworkTalentsComponent.getComponentType());
        Before before = new Before(
                CompanionFormService.savedAttachments(get(store, body, TameworkAttachmentsComponent.getComponentType())),
                CompanionHealthStateService.captureHealthPercent(body, store),
                talents != null && talents.getSpentPoints() > 0);
        if (lifeStage != null) {
            store.putComponent(body, TameworkLifeStageComponent.getComponentType(),
                    CompanionLifeStageService.settledInRole(lifeStage, form.roleId()));
        }
        RoleChangeSystem.requestRoleChange(body, npc.getRole(), NPCPlugin.get().getIndex(form.roleId()), true, store);
        check(world, profileId, form, before, committed, outcome, CHECKS);
    }

    @Nullable
    private static CompanionRoleChangeResult refusal(Store<EntityStore> store, Ref<EntityStore> body,
                                                     @Nullable NPCComponent npc,
                                                     @Nullable TameworkLifeStageComponent lifeStage) {
        if (npc == null || npc.getRole() == null || npc.getRole().isRoleChangeRequested()) {
            return CompanionRoleUpdates.refused(CompanionRoleChangeStatus.ERROR,
                    "The companion is already changing its role. Nothing was applied.");
        }
        if (get(store, body, DeathComponent.getComponentType()) != null) {
            return CompanionRoleUpdates.refused(CompanionRoleChangeStatus.UNSUPPORTED, "The companion is dying.");
        }
        if (CanonicalCompanionRolePolicy.isTemporaryParkingRole(npc.getRoleName())
                || get(store, body, NPCMountComponent.getComponentType()) != null
                || get(store, body, MountedComponent.getComponentType()) != null
                || get(store, body, TameworkRideMountComponent.getComponentType()) != null
                || get(store, body, TameworkMountedGlideComponent.getComponentType()) != null
                || get(store, body, MountedFlightSourceComponent.getComponentType()) != null) {
            return CompanionRoleUpdates.refused(CompanionRoleChangeStatus.UNSUPPORTED,
                    "The companion is ridden or carried. Its role can be changed after that.");
        }
        return CompanionLifeStageService.isGrowing(lifeStage) ? CompanionRoleUpdates.growing() : null;
    }

    private void check(World world, UUID profileId, Form form, Before before, CompanionRoleChangeResult committed,
                       CompletableFuture<CompanionRoleChangeResult> outcome, int checksLeft) {
        CompletableFuture.delayedExecutor(CHECK_MS, TimeUnit.MILLISECONDS).execute(() -> {
            boolean queued = queue(world, outcome, () -> {
                Ref<EntityStore> body = loaded.apply(profileId);
                if (body != null && body.isValid() && CompanionBodies.worldOf(body) == world
                        && hasRole(body, form.roleId())) {
                    outcome.complete(finish(profileId, body, form, before, committed.roleBefore()));
                } else if (checksLeft > 1) {
                    check(world, profileId, form, before, committed, outcome, checksLeft - 1);
                } else {
                    outcome.complete(unconfirmed(profileId));
                }
            });
            if (!queued) {
                outcome.complete(unconfirmed(profileId));
            }
        });
    }

    private static boolean hasRole(Ref<EntityStore> body, String roleId) {
        NPCComponent npc = body.getStore().getComponent(body, NPCComponent.getComponentType());
        return npc != null && roleId.equals(npc.getRoleName());
    }

    /** The body unloaded while it changed. The record takes the role the body has when it loads again. */
    private static CompanionRoleChangeResult unconfirmed(UUID profileId) {
        return CompanionRoleUpdates.refused(CompanionRoleChangeStatus.ERROR,
                "Profile '" + profileId + "' did not come back with its new role in time. Read its role before trying again.");
    }

    private static CompanionRoleChangeResult finish(UUID profileId, Ref<EntityStore> body, Form form, Before before,
                                                    String roleBefore) {
        Store<EntityStore> store = body.getStore();
        try {
            TameworkLevelingComponent leveling = get(store, body, TameworkLevelingComponent.getComponentType());
            if (leveling != null) {
                CompanionTalentService.resetTalentsAboveLevel(body, store, form.roleId(), leveling.getLevel(),
                        leveling.getConfigId());
            }
            CompanionFormService.settle(body, store, before.attachments(), before.healthPercent());
            CompanionSaves.markChanged(store, body);
        } catch (RuntimeException | LinkageError failure) {
            // The companion has its new role; only its look, talents or health may be off.
            LOGGER.at(Level.WARNING).withCause(failure).log("Could not finish the new form of companion %s", profileId);
        }
        TameworkTalentsComponent talents = get(store, body, TameworkTalentsComponent.getComponentType());
        return CompanionRoleChangeResult.applied(roleBefore, form.roleId(),
                before.talentsSpent() && (talents == null || talents.getSpentPoints() == 0));
    }

    @Nullable
    private static <T extends Component<EntityStore>> T get(Store<EntityStore> store, Ref<EntityStore> ref,
                                                            @Nullable ComponentType<EntityStore, T> type) {
        return type == null ? null : store.getComponent(ref, type);
    }
}
