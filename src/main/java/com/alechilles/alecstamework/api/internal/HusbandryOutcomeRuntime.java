package com.alechilles.alecstamework.api.internal;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.activity.ActivityRuntime;
import com.alechilles.alecstamework.api.AnimalAgeStage;
import com.alechilles.alecstamework.api.HusbandryOutcomeApi;
import com.alechilles.alecstamework.api.HusbandryOutcomeContext;
import com.alechilles.alecstamework.api.HusbandryOutcomeKind;
import com.alechilles.alecstamework.api.HusbandryOutcomeModifiers;
import com.alechilles.alecstamework.api.HusbandryRewardTable;
import com.alechilles.alecstamework.api.HusbandryRewardTableApi;
import com.alechilles.alecstamework.api.HusbandryToolContext;
import com.alechilles.alecstamework.companion.runtime.ThrottledWarnings;
import com.alechilles.alecstamework.config.managed.ManagedActivityConfigRegistry;
import com.alechilles.alecstamework.npc.progression.AnimalProgressionService;
import com.alechilles.alecstamework.npc.progression.CompanionHappinessService;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.Role;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Resolves the live husbandry provider and builds authoritative action context. */
public final class HusbandryOutcomeRuntime {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    private static final ThrottledWarnings STATE_READ_WARNINGS =
            new ThrottledWarnings(System::currentTimeMillis, 60_000L);
    private static final HusbandryOutcomeApi UNAVAILABLE = HusbandryOutcomeApi.unavailable();
    private static final AtomicReference<HusbandryOutcomeApi> CURRENT =
            new AtomicReference<>(UNAVAILABLE);
    private static final HusbandryRewardTableApi UNAVAILABLE_TABLES =
            HusbandryRewardTableApi.unavailable();
    private static final AtomicReference<HusbandryRewardTableApi> CURRENT_TABLES =
            new AtomicReference<>(UNAVAILABLE_TABLES);

    private HusbandryOutcomeRuntime() {
    }

    /** Installs one live API facade for authoritative Tamework actions. */
    static void install(@Nonnull HusbandryOutcomeApi api) {
        CURRENT.set(api);
    }

    /** Clears the live facade only when it is still the supplied API instance. */
    static void clear(@Nullable HusbandryOutcomeApi expected) {
        if (expected != null) {
            CURRENT.compareAndSet(expected, UNAVAILABLE);
        }
    }

    /** Installs one live reward-table facade for authoritative Tamework actions. */
    static void installRewardTables(@Nonnull HusbandryRewardTableApi api) {
        CURRENT_TABLES.set(api);
    }

    /** Clears the live reward-table facade only when it is still the supplied instance. */
    static void clearRewardTables(@Nullable HusbandryRewardTableApi expected) {
        if (expected != null) {
            CURRENT_TABLES.compareAndSet(expected, UNAVAILABLE_TABLES);
        }
    }

    /**
     * Resolves the provider's base reward table for one world-thread action, or
     * {@code null} to keep the configured drop list (no provider, null answer or failure).
     */
    @Nullable
    public static HusbandryRewardTable resolveRewardTable(
            @Nonnull HusbandryOutcomeKind kind,
            @Nullable Ref<EntityStore> npcRef,
            @Nullable Store<EntityStore> store,
            @Nullable String roleId,
            @Nullable HusbandryToolContext tool,
            @Nullable UUID actorId
    ) {
        HusbandryRewardTableApi tables = CURRENT_TABLES.get();
        if (!tables.available()) {
            return null;
        }
        try {
            return tables.resolve(buildContext(kind, npcRef, store, roleId, null, tool, actorId));
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Resolves one already-built context with fail-closed provider handling. */
    @Nonnull
    public static HusbandryOutcomeModifiers resolve(
            @Nullable HusbandryOutcomeContext context
    ) {
        if (context == null) {
            return HusbandryOutcomeModifiers.identity();
        }
        try {
            HusbandryOutcomeModifiers result = CURRENT.get().resolve(context);
            return result == null ? HusbandryOutcomeModifiers.identity() : result;
        } catch (Throwable ignored) {
            return HusbandryOutcomeModifiers.identity();
        }
    }

    /** Resolves modifiers for one role-backed world-thread action. */
    @Nonnull
    public static HusbandryOutcomeModifiers resolve(
            @Nonnull HusbandryOutcomeKind kind,
            @Nullable Ref<EntityStore> npcRef,
            @Nullable Store<EntityStore> store,
            @Nullable Role role,
            @Nullable String productId
    ) {
        return resolve(kind, npcRef, store,
                role == null ? null : role.getRoleName(), productId, null, null);
    }

    /** Resolves modifiers for one role-id-backed world-thread action. */
    @Nonnull
    public static HusbandryOutcomeModifiers resolve(
            @Nonnull HusbandryOutcomeKind kind,
            @Nullable Ref<EntityStore> npcRef,
            @Nullable Store<EntityStore> store,
            @Nullable String roleId,
            @Nullable String productId
    ) {
        return resolve(kind, npcRef, store, roleId, productId, null, null);
    }

    /** Resolves one action with the tool identity captured at its interaction boundary. */
    @Nonnull
    public static HusbandryOutcomeModifiers resolve(
            @Nonnull HusbandryOutcomeKind kind,
            @Nullable Ref<EntityStore> npcRef,
            @Nullable Store<EntityStore> store,
            @Nullable String roleId,
            @Nullable String productId,
            @Nullable HusbandryToolContext tool
    ) {
        return resolve(kind, npcRef, store, roleId, productId, tool, null);
    }

    /** Resolves one action with its captured tool and authoritative acting player. */
    @Nonnull
    public static HusbandryOutcomeModifiers resolve(
            @Nonnull HusbandryOutcomeKind kind,
            @Nullable Ref<EntityStore> npcRef,
            @Nullable Store<EntityStore> store,
            @Nullable String roleId,
            @Nullable String productId,
            @Nullable HusbandryToolContext tool,
            @Nullable UUID actorId
    ) {
        try {
            return resolve(buildContext(kind, npcRef, store, roleId, productId, tool, actorId));
        } catch (Throwable ignored) {
            return HusbandryOutcomeModifiers.identity();
        }
    }

    @Nonnull
    private static HusbandryOutcomeContext buildContext(
            @Nonnull HusbandryOutcomeKind kind,
            @Nullable Ref<EntityStore> npcRef,
            @Nullable Store<EntityStore> store,
            @Nullable String fallbackRoleId,
            @Nullable String productId,
            @Nullable HusbandryToolContext tool,
            @Nullable UUID actorId
    ) {
        String roleId = resolveRoleId(npcRef, store, fallbackRoleId);
        ManagedActivityConfigRegistry.RoleResolution managed = resolveManagedRole(roleId);
        String profileId = managed == null ? null : managed.profile().profileId();
        Set<String> groupIds = managed == null || managed.family() == null
                ? Set.of()
                : Set.of(managed.family().groupId());
        boolean animalState = carriesAnimalState(kind);
        return new HusbandryOutcomeContext(
                kind,
                ActivityRuntime.resolveOwnerId(npcRef, store),
                actorId,
                ActivityRuntime.resolveCompanionId(npcRef, store),
                roleId,
                profileId,
                groupIds,
                productId,
                tool != null && tool.present() ? tool : null,
                animalState ? resolveHappiness(npcRef, store, roleId) : null,
                animalState ? resolveAgeStage(npcRef, store, roleId) : null
        );
    }

    /**
     * Whether a kind's context carries the animal's happiness and age. Only the player and breeding actions do:
     * the needs and happiness kinds resolve on every update of every loaded animal, where these reads would
     * add a settled-age copy per animal per update for state no provider of those kinds needs.
     */
    private static boolean carriesAnimalState(@Nonnull HusbandryOutcomeKind kind) {
        return switch (kind) {
            case HARVEST_YIELD, CULL_YIELD, BREEDING_COOLDOWN, BREEDING_GENETICS -> true;
            case NEEDS_DECAY, HAPPINESS_DISPOSITION, HAPPINESS_CARE -> false;
        };
    }

    /**
     * The happiness the inspector shows, read without recomputing care modifiers, so it cannot recurse into a
     * {@code HAPPINESS_CARE} resolution. Null without a live animal or with happiness off for the role.
     */
    @Nullable
    static Double resolveHappiness(@Nullable Ref<EntityStore> npcRef,
                                   @Nullable Store<EntityStore> store,
                                   @Nullable String roleId) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        try {
            double value = CompanionHappinessService.resolveDisplayedValue(npcRef, store);
            return Double.isFinite(value) ? value : null;
        } catch (Throwable failure) {
            warnStateReadFailed("happiness", roleId, failure);
            return null;
        }
    }

    /** The animal's age as cull rewards read it, or null without a live animal or with no aging for the role. */
    @Nullable
    static AnimalAgeStage resolveAgeStage(
            @Nullable Ref<EntityStore> npcRef,
            @Nullable Store<EntityStore> store,
            @Nullable String roleId
    ) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        try {
            return AnimalProgressionService.ageStage(npcRef, store, roleId);
        } catch (Throwable failure) {
            warnStateReadFailed("age stage", roleId, failure);
            return null;
        }
    }

    /**
     * A failed read is reported to providers as unknown state, so the action itself goes ahead. The WARN is
     * throttled per state because harvests and culls can repeat the same failure many times a minute.
     */
    private static void warnStateReadFailed(@Nonnull String state, @Nullable String roleId,
                                            @Nonnull Throwable failure) {
        if (STATE_READ_WARNINGS.shouldLog(state)) {
            LOGGER.at(Level.WARNING).withCause(failure).log(
                    "Could not read the animal's %s for a husbandry outcome (role %s); providers see it as unknown",
                    state, roleId);
        }
    }

    @Nullable
    private static ManagedActivityConfigRegistry.RoleResolution resolveManagedRole(
            @Nullable String roleId
    ) {
        Tamework plugin = Tamework.getInstance();
        if (plugin == null || roleId == null || roleId.isBlank()) {
            return null;
        }
        ManagedActivityConfigRegistry registry = plugin.getManagedActivityConfigRegistry();
        return registry == null ? null : registry.resolveRole(roleId).orElse(null);
    }

    @Nullable
    private static String resolveRoleId(
            @Nullable Ref<EntityStore> npcRef,
            @Nullable Store<EntityStore> store,
            @Nullable String fallbackRoleId
    ) {
        if (npcRef != null && npcRef.isValid() && store != null) {
            var npcType = NPCComponent.getComponentType();
            NPCComponent npc = npcType == null ? null : store.getComponent(npcRef, npcType);
            if (npc != null && npc.getRoleName() != null && !npc.getRoleName().isBlank()) {
                return npc.getRoleName();
            }
        }
        return fallbackRoleId == null || fallbackRoleId.isBlank()
                ? null : fallbackRoleId.trim();
    }
}
