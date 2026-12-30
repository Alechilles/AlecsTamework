package com.alechilles.alecstamework.npc.progression;

import com.alechilles.alecstamework.config.assets.AnimalAgingSettings;
import com.alechilles.alecstamework.companion.identity.CanonicalCompanionRolePolicy;
import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.alechilles.alecstamework.npc.actions.BreedingCooldownResetService;
import com.alechilles.alecstamework.npc.components.TameworkBreedingComponent;
import com.alechilles.alecstamework.npc.components.TameworkLifeStageComponent;
import com.hypixel.hytale.builtin.mounts.NPCMountComponent;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.systems.RoleChangeSystem;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Manages companion life-stage state and growth scaling progression.
 */
public final class CompanionLifeStageService {
    public static final String STAGE_BABY = "Baby";
    public static final String STAGE_ADOLESCENT = "Adolescent";
    public static final String STAGE_ADULT = "Adult";
    public static final String STAGE_PRIME = "Prime";
    public static final String STAGE_SENIOR = "Senior";

    private static final long GROWTH_TICK_INTERVAL_MS = TimeUnit.SECONDS.toMillis(3);
    private static final long INITIAL_SCALE_RETRY_INTERVAL_MS = 10L;
    private static final int INITIAL_SCALE_MAX_RETRIES = 120;
    private static final int ROLE_CHANGE_SCALE_MAX_RETRIES = 120;
    private static final int ROLE_CHANGE_SCALE_SETTLE_RETRIES = 20;
    private static final double DEFAULT_BABY_SCALE_FACTOR = 0.33;
    private static final double DEFAULT_ADOLESCENT_SCALE_FACTOR = 0.66;
    private static final double MIN_SCALE = 0.10;
    // Maps each growing NPC to its current ticker. A tick left behind when the NPC moved between
    // worlds belongs to an older ticker, so it neither runs nor cancels the current one.
    private static final Map<UUID, GrowthTicker> ACTIVE_GROWTH_TICKERS = new ConcurrentHashMap<>();
    private static final BreedingCooldownResetService BREEDING_COOLDOWN_RESET = new BreedingCooldownResetService();

    /** Controls whether offspring initialization may reinterpret a missing planned family. */
    public enum LifecycleFamilyResolution {
        CURRENT_CONFIG_FALLBACK,
        PLANNED_SELECTION_ONLY
    }

    private CompanionLifeStageService() {
    }

    /** Invalidates role appearance metadata after an asset-generation change. */
    public static void invalidateAdultRoleAppearanceCache() {
        CompanionAdultScaleResolver.invalidateRoleAppearanceCache();
    }

    public static void ensureLifeStageComponent(@Nullable Ref<EntityStore> npcRef,
                                                @Nullable Store<EntityStore> store) {
        ensureLifeStageComponent(npcRef, store, null);
    }

    public static void ensureLifeStageComponent(@Nullable Ref<EntityStore> npcRef,
                                                @Nullable Store<EntityStore> store,
                                                @Nullable String roleIdHint) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return;
        }
        ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
        if (type == null) {
            return;
        }
        TameworkLifeStageComponent existing = store.getComponent(npcRef, type);
        String roleId = roleIdHint;
        if (roleId == null || roleId.isBlank()) {
            roleId = CompanionRoleIdResolver.resolveRoleId(npcRef, store);
        }
        if (existing == null) {
            TameworkLifeStageComponent created = createInitialLifeStageComponent(npcRef, store, roleId);
            store.putComponent(npcRef, type, created);
            return;
        }
        if (roleId != null
                && !roleId.isBlank()
                && isUninitializedAdultComponent(existing)) {
            TameworkLifeStageComponent replacement = createInitialLifeStageComponent(npcRef, store, roleId);
            String replacementStage = normalizeStage(replacement.getStage());
            if (STAGE_BABY.equals(replacementStage) || STAGE_ADOLESCENT.equals(replacementStage)) {
                store.putComponent(npcRef, type, replacement);
                return;
            }
        }
        boolean changed = normalizeComponentDefaults(existing, npcRef, store);
        if (changed) {
            store.putComponent(npcRef, type, existing);
        }
    }

    public static void initializeOffspringLifeStage(@Nullable Ref<EntityStore> childRef,
                                                    @Nullable NPCComponent childNpc,
                                                    @Nullable Store<EntityStore> store,
                                                    @Nullable String spawnedRoleId,
                                                    @Nullable TwBreedingConfig breedingConfig,
                                                    @Nullable String selectedAdultRoleId,
                                                    @Nullable TwBreedingConfig.RoleFamily preResolvedFamily) {
        initializeOffspringLifeStage(
                childRef,
                childNpc,
                store,
                spawnedRoleId,
                breedingConfig,
                selectedAdultRoleId,
                preResolvedFamily,
                LifecycleFamilyResolution.CURRENT_CONFIG_FALLBACK
        );
    }

    /** Initializes offspring while honoring the caller's durable family-resolution policy. */
    public static void initializeOffspringLifeStage(@Nullable Ref<EntityStore> childRef,
                                                    @Nullable NPCComponent childNpc,
                                                    @Nullable Store<EntityStore> store,
                                                    @Nullable String spawnedRoleId,
                                                    @Nullable TwBreedingConfig breedingConfig,
                                                    @Nullable String selectedAdultRoleId,
                                                    @Nullable TwBreedingConfig.RoleFamily preResolvedFamily,
                                                    @Nonnull LifecycleFamilyResolution familyResolution) {
        if (childRef == null || !childRef.isValid() || store == null) {
            return;
        }
        ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
        if (type == null) {
            return;
        }

        long nowMs = BreedingTimeService.resolveCurrentTimeMs(store);
        String adultRoleId = resolveOffspringAdultRoleId(
                spawnedRoleId, selectedAdultRoleId, preResolvedFamily
        );
        double adultScale = resolveAdultScale(childRef, store, adultRoleId);
        LifecycleComputation lifecycle = computeLifecycle(
                nowMs,
                adultScale,
                breedingConfig,
                preResolvedFamily,
                spawnedRoleId,
                store,
                familyResolution
        );
        TameworkLifeStageComponent component = new TameworkLifeStageComponent(
                STAGE_BABY,
                nowMs,
                lifecycle.adolescentAtMs(),
                lifecycle.adultAtMs(),
                lifecycle.fullyGrownAtMs(),
                lifecycle.babyStartScale(),
                lifecycle.adolescentStartScale(),
                lifecycle.adolescentSwitchScale(),
                lifecycle.adultStartScale(),
                lifecycle.adultSwitchScale(),
                lifecycle.adultFinalScale(),
                true
        );
        if (preResolvedFamily != null) {
            component.setAdultRoleId(adultRoleId);
            component.setBabyRoleId(preResolvedFamily.getBabyRoleId());
            component.setAdolescentRoleId(preResolvedFamily.getAdolescentRoleId());
        } else {
            component.setAdultRoleId(adultRoleId);
            component.setBabyRoleId(spawnedRoleId);
        }
        store.putComponent(childRef, type, component);
        double initialScale = lifecycle.babyStartScale();
        CompanionModelScaleService.applyScale(childRef, childNpc, store, initialScale);
        scheduleInitialScaleRetry(childRef, childNpc, store, INITIAL_SCALE_MAX_RETRIES, null);
        ensureGrowthTickScheduled(childRef, childNpc, store);
    }

    @Nullable
    private static String resolveAdultRoleId(@Nullable String spawnedRoleId,
                                             @Nullable TwBreedingConfig.RoleFamily family) {
        if (family != null && family.getAdultRoleId() != null && !family.getAdultRoleId().isBlank()) {
            return family.getAdultRoleId();
        }
        return spawnedRoleId;
    }

    @Nullable
    static String resolveOffspringAdultRoleId(@Nullable String spawnedRoleId,
                                              @Nullable String selectedAdultRoleId,
                                              @Nullable TwBreedingConfig.RoleFamily family) {
        return selectedAdultRoleId != null && !selectedAdultRoleId.isBlank()
                ? selectedAdultRoleId
                : resolveAdultRoleId(spawnedRoleId, family);
    }

    @Nullable
    private static TwBreedingConfig.RoleFamily resolveLifecycleFamilyForProgression(
            @Nullable TwBreedingConfig config,
            @Nullable String roleId) {
        if (config == null || roleId == null || roleId.isBlank()) {
            return null;
        }
        TwBreedingConfig.RoleFamily lineFamily = config.resolveLifecycleLineFamilyForRole(roleId);
        return lineFamily != null ? lineFamily : config.resolveLifecycleFamilyForRole(roleId);
    }

    private static TameworkLifeStageComponent createInitialLifeStageComponent(Ref<EntityStore> npcRef,
                                                                              Store<EntityStore> store,
                                                                              @Nullable String roleId) {
        String stage = STAGE_ADULT;
        TwBreedingConfig.RoleFamily family = null;
        String adultRoleId = roleId;

        if (roleId != null && !roleId.isBlank()) {
            TwBreedingConfig config = TwBreedingConfig.resolveForRole(roleId);
            if (config != null && config.isEnabled()) {
                TwBreedingConfig.OffspringLifecycleSettings lifecycleSettings =
                        config.resolveOffspringLifecycle(roleId);
                if (lifecycleSettings != null && lifecycleSettings.isEnabled()) {
                    family = resolveLifecycleFamilyForProgression(config, roleId);
                    if (family != null && family.getAdultRoleId() != null && !family.getAdultRoleId().isBlank()) {
                        adultRoleId = family.matchesAdultRole(roleId) ? roleId : family.getAdultRoleId();
                    }
                    String inferredStage = inferStageFromFamilyRole(roleId, family);
                    if (STAGE_BABY.equals(inferredStage) || STAGE_ADOLESCENT.equals(inferredStage)) {
                        stage = inferredStage;
                    }
                }
            }
        }

        double adultScale = resolveAdultScale(npcRef, store, adultRoleId);
        double defaultAdolescentScale = resolveAdolescentScale(adultScale);
        double babyScale = resolveBabyScale(adultScale);
        double adolescentScale = defaultAdolescentScale;
        double adolescentSwitchScale = defaultAdolescentScale;
        double adultStartScale = defaultAdolescentScale;
        double adultSwitchScale = adultScale;
        double adultFinalScale = adultScale;
        long bornAtMs = 0L;
        long adolescentAtMs = 0L;
        long adultAtMs = 0L;
        long fullyGrownAtMs = 0L;
        boolean growthScalingEnabled = false;

        if ((STAGE_BABY.equals(stage) || STAGE_ADOLESCENT.equals(stage)) && roleId != null && !roleId.isBlank()) {
            TwBreedingConfig config = TwBreedingConfig.resolveForRole(roleId);
            if (config != null && config.isEnabled()) {
                long nowMs = BreedingTimeService.resolveCurrentTimeMs(store);
                LifecycleComputation lifecycle = computeLifecycle(
                        nowMs,
                        adultScale,
                        config,
                        family,
                        roleId,
                        store
                );
                babyScale = lifecycle.babyStartScale();
                adolescentScale = lifecycle.adolescentStartScale();
                adolescentSwitchScale = lifecycle.adolescentSwitchScale();
                adultStartScale = lifecycle.adultStartScale();
                adultSwitchScale = lifecycle.adultSwitchScale();
                adultFinalScale = lifecycle.adultFinalScale();
                growthScalingEnabled = true;
                bornAtMs = nowMs;
                adolescentAtMs = lifecycle.adolescentAtMs();
                adultAtMs = lifecycle.adultAtMs();
                fullyGrownAtMs = lifecycle.fullyGrownAtMs();
                if (STAGE_ADOLESCENT.equals(stage)) {
                    long babyDurationMs = Math.max(1L, BreedingTimeService.saturatingSubtract(
                            lifecycle.adolescentAtMs(), nowMs
                    ));
                    long adolescentDurationMs = Math.max(1L, BreedingTimeService.saturatingSubtract(
                            lifecycle.adultAtMs(), lifecycle.adolescentAtMs()
                    ));
                    long adultDurationMs = Math.max(1L, BreedingTimeService.saturatingSubtract(
                            lifecycle.fullyGrownAtMs(), lifecycle.adultAtMs()
                    ));
                    bornAtMs = BreedingTimeService.saturatingSubtract(nowMs, babyDurationMs);
                    adolescentAtMs = nowMs;
                    adultAtMs = BreedingTimeService.saturatingAdd(nowMs, adolescentDurationMs);
                    fullyGrownAtMs = BreedingTimeService.saturatingAdd(
                            adultAtMs, adultDurationMs
                    );
                }
            }
        }

        TameworkLifeStageComponent created = new TameworkLifeStageComponent(
                stage,
                bornAtMs,
                adolescentAtMs,
                adultAtMs,
                fullyGrownAtMs,
                babyScale,
                adolescentScale,
                adolescentSwitchScale,
                adultStartScale,
                adultSwitchScale,
                adultFinalScale,
                growthScalingEnabled
        );
        if (family != null) {
            if (adultRoleId != null && !adultRoleId.isBlank()) {
                created.setAdultRoleId(adultRoleId);
            }
            if (family.getBabyRoleId() != null && !family.getBabyRoleId().isBlank()) {
                created.setBabyRoleId(family.getBabyRoleId());
            }
            if (family.getAdolescentRoleId() != null && !family.getAdolescentRoleId().isBlank()) {
                created.setAdolescentRoleId(family.getAdolescentRoleId());
            }
        }
        return created;
    }

    // Older saves can still carry the former offspring cooldown into adulthood.
    private static void clearJuvenileBreedingCooldown(Ref<EntityStore> npcRef,
                                                      @Nullable NPCComponent npc,
                                                      Store<EntityStore> store) {
        ComponentType<EntityStore, TameworkBreedingComponent> type = TameworkBreedingComponent.getComponentType();
        if (type == null) return;
        TameworkBreedingComponent breeding = store.getComponent(npcRef, type);
        if (breeding == null || breeding.getCooldownUntilMs() == 0L
                && breeding.getCooldownStartedAtMs() == 0L && breeding.getCooldownDurationMs() == 0L) return;
        boolean ready = breeding.isReady();
        if (BREEDING_COOLDOWN_RESET.forceReady(npcRef, npc, breeding, store)) {
            // Keep readiness under the normal happiness/needs rules.
            breeding.setReady(ready);
            store.putComponent(npcRef, type, breeding);
        }
    }

    public static void refreshLifeStage(@Nullable Ref<EntityStore> npcRef,
                                        @Nullable NPCComponent npc,
                                        @Nullable Store<EntityStore> store) {
        refreshLifeStage(npcRef, npc, store, false);
    }

    /** Applies an explicit life stage for in-game debug commands. */
    @Nonnull
    public static DebugSetResult setLifeStageForDebug(@Nullable Ref<EntityStore> npcRef,
                                                      @Nullable NPCComponent npc,
                                                      @Nullable Store<EntityStore> store,
                                                      @Nullable String requestedStage) {
        String targetStage = normalizeDebugStage(requestedStage);
        if (targetStage == null) {
            return DebugSetResult.failed(DebugSetStatus.INVALID_STAGE);
        }
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return DebugSetResult.failed(DebugSetStatus.COMPONENT_UNAVAILABLE);
        }
        ComponentType<EntityStore, TameworkLifeStageComponent> type =
                TameworkLifeStageComponent.getComponentType();
        if (type == null) {
            return DebugSetResult.failed(DebugSetStatus.COMPONENT_UNAVAILABLE);
        }

        String roleId = CompanionRoleIdResolver.resolveRoleId(npcRef, store);
        TameworkLifeStageComponent existing = store.getComponent(npcRef, type);
        TameworkLifeStageComponent component = existing != null
                ? existing.clone() : createInitialLifeStageComponent(npcRef, store, roleId);
        String configRoleId = roleId;
        TwBreedingConfig config = configRoleId == null ? null : TwBreedingConfig.resolveForRole(configRoleId);
        if (config == null && component.getAdultRoleId() != null && !component.getAdultRoleId().isBlank()) {
            configRoleId = component.getAdultRoleId();
            config = TwBreedingConfig.resolveForRole(configRoleId);
        }
        String previousStage = resolveDebugDisplayStage(component, configRoleId, store);
        AnimalProgressionService.advance(component, npcRef, store, true);
        long nowMs = AnimalProgressionService.lifeTime(component, store);
        CompanionOffspringLifecycleComputation.Result lifecycle = null;
        AnimalAgingSettings agingSettings = null;

        if (STAGE_BABY.equals(targetStage) || STAGE_ADOLESCENT.equals(targetStage)) {
            if (config == null || !config.isEnabled()) {
                return DebugSetResult.failed(DebugSetStatus.JUVENILE_LIFECYCLE_UNAVAILABLE);
            }
            TwBreedingConfig.OffspringLifecycleSettings lifecycleSettings =
                    config.resolveOffspringLifecycle(configRoleId);
            if (lifecycleSettings == null || !lifecycleSettings.isEnabled()) {
                return DebugSetResult.failed(DebugSetStatus.JUVENILE_LIFECYCLE_UNAVAILABLE);
            }
            TwBreedingConfig.RoleFamily family = resolveLifecycleFamilyForProgression(config, configRoleId);
            String adultRoleId = family != null && family.getAdultRoleId() != null
                    && !family.getAdultRoleId().isBlank()
                    ? family.getAdultRoleId() : configRoleId;
            double adultScale = resolveAdultScale(npcRef, store, adultRoleId);
            lifecycle = CompanionOffspringLifecycleComputation.compute(
                    nowMs, adultScale, config, family, configRoleId, store
            );
            if (STAGE_ADOLESCENT.equals(targetStage)
                    && lifecycle.adultAtMs() <= lifecycle.adolescentAtMs()) {
                return DebugSetResult.failed(DebugSetStatus.STAGE_UNAVAILABLE);
            }
            component.setAdultRoleId(adultRoleId);
            component.setBabyRoleId(family != null ? family.getBabyRoleId() : null);
            component.setAdolescentRoleId(family != null ? family.getAdolescentRoleId() : null);
        } else if (STAGE_PRIME.equals(targetStage) || STAGE_SENIOR.equals(targetStage)) {
            agingSettings = AnimalProgressionService.resolveAgingSettings(config, configRoleId);
            if (agingSettings == null || !agingSettings.isEnabled()
                    || agingSettings.getMode() == AnimalAgingSettings.LifecycleMode.OFF) {
                return DebugSetResult.failed(DebugSetStatus.ADULT_AGING_UNAVAILABLE);
            }
            if (STAGE_SENIOR.equals(targetStage)
                    && agingSettings.getMode() != AnimalAgingSettings.LifecycleMode.FULL) {
                return DebugSetResult.failed(DebugSetStatus.STAGE_UNAVAILABLE);
            }
        }

        if (!applyDebugStageState(component, targetStage, nowMs, lifecycle, agingSettings)) {
            return DebugSetResult.failed(DebugSetStatus.STAGE_UNAVAILABLE);
        }
        store.putComponent(npcRef, type, component);

        NPCComponent resolvedNpc = npc != null ? npc : store.getComponent(npcRef, NPCComponent.getComponentType());
        if (!STAGE_BABY.equals(targetStage) && !STAGE_ADOLESCENT.equals(targetStage)) {
            clearJuvenileBreedingCooldown(npcRef, resolvedNpc, store);
        }
        refreshLifeStage(npcRef, resolvedNpc, store, true);
        TameworkLifeStageComponent updated = store.getComponent(npcRef, type);
        if (updated != null) {
            double targetScale = resolveScale(updated, AnimalProgressionService.lifeTime(updated, store));
            CompanionModelScaleService.applyScale(npcRef, resolvedNpc, store, targetScale);
        }
        ensureGrowthTickScheduled(npcRef, resolvedNpc, store);
        String currentStage = updated == null
                ? targetStage : resolveDebugDisplayStage(updated, configRoleId, store);
        return new DebugSetResult(DebugSetStatus.APPLIED, previousStage, currentStage);
    }

    static boolean applyDebugStageState(
            @Nonnull TameworkLifeStageComponent component,
            @Nullable String requestedStage,
            long nowMs,
            @Nullable CompanionOffspringLifecycleComputation.Result lifecycle,
            @Nullable AnimalAgingSettings agingSettings) {
        String targetStage = normalizeDebugStage(requestedStage);
        if (targetStage == null) {
            return false;
        }
        boolean juvenile = STAGE_BABY.equals(targetStage) || STAGE_ADOLESCENT.equals(targetStage);
        if (juvenile && lifecycle == null) {
            return false;
        }
        if (STAGE_ADOLESCENT.equals(targetStage)
                && lifecycle.adultAtMs() <= lifecycle.adolescentAtMs()) {
            return false;
        }
        if ((STAGE_PRIME.equals(targetStage) || STAGE_SENIOR.equals(targetStage))
                && (agingSettings == null || !agingSettings.isEnabled()
                || agingSettings.getMode() == AnimalAgingSettings.LifecycleMode.OFF)) {
            return false;
        }
        if (STAGE_SENIOR.equals(targetStage)
                && agingSettings.getMode() != AnimalAgingSettings.LifecycleMode.FULL) {
            return false;
        }

        component.setLifecycleNowMs(nowMs);
        component.setJuvenileClockInitialized(true);
        if (juvenile) {
            applyDebugLifecycle(component, targetStage, nowMs, lifecycle);
            component.setAgeProgressMs(0.0);
            component.setAgingInitialized(false);
            return true;
        }

        component.setStage(STAGE_ADULT);
        component.setGrowthScalingEnabled(false);
        component.setAgingInitialized(true);
        if (STAGE_PRIME.equals(targetStage)) {
            component.setAgeProgressMs(agingSettings.getAdultToPrimeMs());
        } else if (STAGE_SENIOR.equals(targetStage)) {
            component.setAgeProgressMs((double) agingSettings.getAdultToPrimeMs() + agingSettings.getPrimeMs());
        } else {
            component.setAgeProgressMs(0.0);
        }
        return true;
    }

    private static void applyDebugLifecycle(
            @Nonnull TameworkLifeStageComponent component,
            @Nonnull String targetStage,
            long nowMs,
            @Nonnull CompanionOffspringLifecycleComputation.Result lifecycle) {
        long adolescentAtMs = lifecycle.adolescentAtMs();
        long adultAtMs = lifecycle.adultAtMs();
        long fullyGrownAtMs = lifecycle.fullyGrownAtMs();
        long bornAtMs = nonZeroTimelineTimestamp(nowMs);
        if (STAGE_ADOLESCENT.equals(targetStage)) {
            long babyDurationMs = Math.max(1L, BreedingTimeService.saturatingSubtract(
                    adolescentAtMs, nowMs
            ));
            long adolescentDurationMs = Math.max(1L, BreedingTimeService.saturatingSubtract(
                    adultAtMs, adolescentAtMs
            ));
            long adultDurationMs = Math.max(1L, BreedingTimeService.saturatingSubtract(
                    fullyGrownAtMs, adultAtMs
            ));
            bornAtMs = nonZeroTimelineTimestamp(BreedingTimeService.saturatingSubtract(nowMs, babyDurationMs));
            adolescentAtMs = nonZeroTimelineTimestamp(nowMs);
            adultAtMs = BreedingTimeService.saturatingAdd(nowMs, adolescentDurationMs);
            fullyGrownAtMs = BreedingTimeService.saturatingAdd(adultAtMs, adultDurationMs);
        }
        component.setStage(targetStage);
        component.setBornAtMs(bornAtMs);
        component.setAdolescentAtMs(adolescentAtMs);
        component.setAdultAtMs(adultAtMs);
        component.setFullyGrownAtMs(fullyGrownAtMs);
        component.setBabyScale(lifecycle.babyStartScale());
        component.setAdolescentScale(lifecycle.adolescentStartScale());
        component.setAdolescentSwitchScale(lifecycle.adolescentSwitchScale());
        component.setAdultStartScale(lifecycle.adultStartScale());
        component.setAdultSwitchScale(lifecycle.adultSwitchScale());
        component.setAdultScale(lifecycle.adultFinalScale());
        component.setGrowthScalingEnabled(true);
    }

    @Nonnull
    private static String resolveDebugDisplayStage(@Nonnull TameworkLifeStageComponent component,
                                                   @Nullable String roleId,
                                                   @Nonnull Store<EntityStore> store) {
        AnimalProgressionService.Presentation presentation =
                AnimalProgressionService.presentation(component, roleId, false);
        return presentation != null
                ? presentation.stage()
                : resolveStageId(component, AnimalProgressionService.lifeTime(component, store));
    }

    private static long nonZeroTimelineTimestamp(long value) {
        return value == 0L ? -1L : value;
    }

    @Nullable
    private static String normalizeDebugStage(@Nullable String stage) {
        if (stage == null || stage.isBlank()) {
            return null;
        }
        return switch (stage.trim().toLowerCase(Locale.ROOT)) {
            case "baby" -> STAGE_BABY;
            case "adolescent", "juvenile" -> STAGE_ADOLESCENT;
            case "adult" -> STAGE_ADULT;
            case "prime" -> STAGE_PRIME;
            case "senior" -> STAGE_SENIOR;
            default -> null;
        };
    }

    public enum DebugSetStatus {
        APPLIED,
        INVALID_STAGE,
        COMPONENT_UNAVAILABLE,
        JUVENILE_LIFECYCLE_UNAVAILABLE,
        ADULT_AGING_UNAVAILABLE,
        STAGE_UNAVAILABLE
    }

    public record DebugSetResult(@Nonnull DebugSetStatus status,
                                 @Nullable String previousStage,
                                 @Nullable String currentStage) {
        @Nonnull
        private static DebugSetResult failed(@Nonnull DebugSetStatus status) {
            return new DebugSetResult(status, null, null);
        }

        public boolean applied() {
            return status == DebugSetStatus.APPLIED;
        }
    }

    /** @return true when this refresh requested a lifecycle role change (it lands on a later tick) */
    private static boolean refreshLifeStage(@Nullable Ref<EntityStore> npcRef,
                                            @Nullable NPCComponent npc,
                                            @Nullable Store<EntityStore> store,
                                            boolean loaded) {
        if (npcRef == null || !npcRef.isValid() || store == null) return false;
        ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
        if (type == null) return false;
        TameworkLifeStageComponent stage = store.getComponent(npcRef, type);
        if (stage == null) return false;

        String previousStage = normalizeStage(stage.getStage());
        boolean changed = normalizeComponentDefaults(stage, npcRef, store);
        AnimalProgressionService.advance(stage, npcRef, store, loaded);
        changed = true;
        long nowMs = AnimalProgressionService.lifeTime(stage, store);
        String resolvedStage = resolveStageId(stage, nowMs);
        if (!STAGE_ADULT.equals(previousStage) || !STAGE_ADULT.equals(resolvedStage)) {
            clearJuvenileBreedingCooldown(npcRef, npc, store);
        }
        if (!resolvedStage.equals(stage.getStage())) {
            stage.setStage(resolvedStage);
            changed = true;
        }
        if (enteredAdultStage(previousStage, resolvedStage)) {
            changed |= CompanionAdultFlockService.removeIfConfigured(npcRef, npc, store);
        }

        if (stage.isGrowthScalingEnabled()) {
            double targetScale = resolveScale(stage, nowMs);
            CompanionModelScaleService.applyScale(npcRef, npc, store, targetScale);
            if (hasTimelineTimestamp(stage.getFullyGrownAtMs()) && nowMs >= stage.getFullyGrownAtMs()) {
                stage.setGrowthScalingEnabled(false);
                changed = true;
            }
        }

        if (STAGE_ADULT.equals(previousStage) && STAGE_ADULT.equals(resolvedStage) && !isMounted(npcRef, store)) {
            adoptSettledAdultRole(stage, CompanionRoleIdResolver.resolveRoleId(npcRef, store));
        }

        boolean roleChangeRequested = applyLifecycleRoleForStage(npcRef, npc, store, resolvedStage, stage);
        if (roleChangeRequested) {
            changed = true;
        }

        if (changed) {
            store.putComponent(npcRef, type, stage);
        }
        AnimalAgingPolicy.Progress age = AnimalProgressionService.aging(npcRef, store,
                CompanionRoleIdResolver.resolveRoleId(npcRef, store));
        if (age != null && age.dead()) {
            com.hypixel.hytale.server.core.modules.entity.damage.DamageCause cause =
                    com.hypixel.hytale.server.core.modules.entity.damage.DamageCause.ENVIRONMENT;
            if (cause != null) {
                com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent.tryAddComponent(store, npcRef,
                        new com.hypixel.hytale.server.core.modules.entity.damage.Damage(
                                new com.alechilles.alecstamework.damage.TameworkEnvironmentSource(
                                        com.alechilles.alecstamework.items.CompanionRevivePolicy.OLD_AGE_SOURCE),
                                cause, Float.MAX_VALUE));
            }
        }
        return roleChangeRequested;
    }

    /** What one growth and aging fast-forward did. Durations are real milliseconds on the owner clock. */
    public record GrowthAdvanceResult(long requestedMs,
                                      long countedMs,
                                      @Nonnull String stageBefore,
                                      @Nonnull String stageAfter,
                                      boolean roleChangeRequested,
                                      boolean oldAgeDeath) {
    }

    /**
     * Debug fast-forward for tests: lets {@code advanceMs} of time pass for one animal through the rules
     * real time uses. The owner progression clock's offline rule decides how much of it counts. The
     * counted time is then applied as a growth tick of a loaded animal applies time owed since its last
     * checkpoint: growth at the current care rate, adult aging, and the animal's progression time, which
     * also moves its Tamework harvest alarm and breeding cooldown deadlines. Old-age death and a lifecycle
     * role change follow as they would in real time, and the result is saved with the entity. Needs do not
     * decay here ({@link CompanionNeedsService#advanceNeedsForDebug} does that). No clock moves. Call on the
     * NPC's world thread.
     *
     * @return the outcome, or null when the NPC has no life-stage component
     */
    @Nullable
    public static GrowthAdvanceResult advanceGrowthForDebug(@Nullable Ref<EntityStore> npcRef,
                                                            @Nullable NPCComponent npc,
                                                            @Nullable Store<EntityStore> store,
                                                            long advanceMs) {
        ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
        if (npcRef == null || !npcRef.isValid() || store == null || type == null || advanceMs <= 0L
                || store.getComponent(npcRef, type) == null) {
            return null;
        }
        // Settle the time owed since the last tick first, so the jump applies only the advance.
        boolean roleChangeRequested = refreshLifeStage(npcRef, npc, store, true);
        TameworkLifeStageComponent settled = store.getComponent(npcRef, type);
        if (settled == null) {
            return null;
        }
        String roleId = debugConfigRoleId(settled, CompanionRoleIdResolver.resolveRoleId(npcRef, store));
        String stageBefore = resolveDebugDisplayStage(settled, roleId, store);
        long countedMs = 0L;
        UUID clockOwner = null;
        boolean clockOwnerValid = true;
        if (settled.getProgressionOwnerId() != null) {
            try {
                clockOwner = UUID.fromString(settled.getProgressionOwnerId());
            } catch (IllegalArgumentException ignored) {
                // An unreadable clock id earns no time in real play either (pending time is zero).
                clockOwnerValid = false;
            }
        }
        if (clockOwnerValid && settled.isProgressionInitialized() && !settled.isStoredProgressionPaused()) {
            countedMs = AnimalProgressionClock.get().eligibleAdvance(clockOwner, advanceMs);
        }
        if (countedMs > 0L) {
            // The next refresh reads the counted time as owed since the last checkpoint.
            TameworkLifeStageComponent moved = settled.clone();
            moved.setProgressionClockMs(BreedingTimeService.saturatingSubtract(moved.getProgressionClockMs(), countedMs));
            store.putComponent(npcRef, type, moved);
            roleChangeRequested |= refreshLifeStage(npcRef, npc, store, true);
        }
        TameworkLifeStageComponent after = store.getComponent(npcRef, type);
        String stageAfter = after == null ? stageBefore : resolveDebugDisplayStage(after, roleId, store);
        AnimalAgingPolicy.Progress age = AnimalProgressionService.aging(npcRef, store,
                CompanionRoleIdResolver.resolveRoleId(npcRef, store));
        ensureGrowthTickScheduled(npcRef, npc, store);
        return new GrowthAdvanceResult(advanceMs, countedMs, stageBefore, stageAfter, roleChangeRequested,
                age != null && age.dead());
    }

    /** The role whose breeding config describes this animal: its own, else its adult role's. */
    @Nullable
    private static String debugConfigRoleId(@Nonnull TameworkLifeStageComponent component, @Nullable String roleId) {
        if ((roleId == null || TwBreedingConfig.resolveForRole(roleId) == null)
                && component.getAdultRoleId() != null && !component.getAdultRoleId().isBlank()) {
            return component.getAdultRoleId();
        }
        return roleId;
    }

    /**
     * Ensures periodic growth processing is running for entities with active growth scaling.
     *
     * <p>This is used after load/bootstrap to resume lifecycle progression that otherwise only started at spawn.
     */
    public static void ensureGrowthTickScheduled(@Nullable Ref<EntityStore> npcRef,
                                                 @Nullable NPCComponent npc,
                                                 @Nullable Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return;
        }
        ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
        if (type == null) {
            return;
        }
        TameworkLifeStageComponent stage = store.getComponent(npcRef, type);
        if (stage == null || (!stage.isGrowthScalingEnabled() && !isAgingEnabled(npcRef, store))) {
            return;
        }
        NPCComponent resolvedNpc = npc != null ? npc : store.getComponent(npcRef, NPCComponent.getComponentType());
        UUID npcUuid = resolvedNpc != null ? resolveUuid(npcRef, store) : null;
        World world = store.getExternalData() != null ? store.getExternalData().getWorld() : null;
        if (npcUuid == null || world == null) {
            return;
        }
        GrowthTicker ticker = new GrowthTicker(world);
        if (ACTIVE_GROWTH_TICKERS.compute(npcUuid,
                (id, current) -> current != null && current.world == world ? current : ticker) != ticker) {
            return;
        }
        scheduleGrowthTick(ticker, npcUuid);
    }

    @Nullable
    private static UUID resolveUuid(@Nullable Ref<EntityStore> npcRef, @Nonnull Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid()) {
            return null;
        }
        UUIDComponent component = store.getComponent(npcRef, UUIDComponent.getComponentType());
        return component != null ? component.getUuid() : null;
    }

    public static boolean isAdult(@Nullable Ref<EntityStore> npcRef,
                                  @Nullable Store<EntityStore> store,
                                  @Nullable String roleIdFallback) {
        // Keep this path read-only; it is called from chunk iteration contexts (e.g. partner scans).
        if (npcRef != null && npcRef.isValid() && store != null) {
            ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
            if (type != null) {
                TameworkLifeStageComponent stage = store.getComponent(npcRef, type);
                if (stage != null) {
                    AnimalAgingPolicy.Progress aging = AnimalProgressionService.aging(npcRef, store, roleIdFallback);
                    return (aging == null || !aging.dead())
                            && STAGE_ADULT.equals(resolveStageId(stage, AnimalProgressionService.lifeTime(stage, store)));
                }
            }
        }
        return isAdultRoleFallback(roleIdFallback);
    }

    public static String resolveCurrentStage(@Nullable Ref<EntityStore> npcRef,
                                             @Nullable Store<EntityStore> store,
                                             @Nullable String roleIdFallback) {
        // Keep this path read-only; callers may run inside store iteration callbacks.
        if (npcRef != null && npcRef.isValid() && store != null) {
            ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
            if (type != null) {
                TameworkLifeStageComponent stage = store.getComponent(npcRef, type);
                if (stage != null) {
                    return resolveStageId(stage, AnimalProgressionService.lifeTime(stage, store));
                }
            }
        }
        return isAdultRoleFallback(roleIdFallback) ? STAGE_ADULT : STAGE_BABY;
    }

    /**
     * Applies a relative size-multiplier change to active model scale and tracked life-stage scale targets.
     *
     * <p>This is intended for explicit trait mutation flows (for example, debug commands) where the previous and
     * next SizeMultiplier values are both known.
     */
    public static void applySizeMultiplierDelta(@Nullable Ref<EntityStore> npcRef,
                                                @Nullable Store<EntityStore> store,
                                                double previousMultiplier,
                                                double nextMultiplier) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return;
        }
        double safePrevious = sanitizeMultiplier(previousMultiplier);
        double safeNext = sanitizeMultiplier(nextMultiplier);
        if (Math.abs(safePrevious - safeNext) <= 0.000001) {
            return;
        }
        double ratio = safeNext / safePrevious;
        if (!Double.isFinite(ratio) || ratio <= 0.0) {
            return;
        }

        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        ComponentType<EntityStore, TameworkLifeStageComponent> lifeStageType = TameworkLifeStageComponent.getComponentType();
        TameworkLifeStageComponent stage = lifeStageType != null ? store.getComponent(npcRef, lifeStageType) : null;
        if (stage != null) {
            stage.setAdultScale(clampScale(stage.getAdultScale() * ratio));
            stage.setBabyScale(clampScale(stage.getBabyScale() * ratio));
            stage.setAdolescentScale(clampScale(stage.getAdolescentScale() * ratio));
            stage.setAdolescentSwitchScale(clampScale(stage.getAdolescentSwitchScale() * ratio));
            stage.setAdultStartScale(clampScale(stage.getAdultStartScale() * ratio));
            stage.setAdultSwitchScale(clampScale(stage.getAdultSwitchScale() * ratio));
            long now = AnimalProgressionService.lifeTime(stage, store);
            String resolvedStage = resolveStageId(stage, now);
            if (!resolvedStage.equals(stage.getStage())) {
                stage.setStage(resolvedStage);
            }
            double targetScale = resolveScale(stage, now);
            CompanionModelScaleService.applyScale(npcRef, npc, store, targetScale);
            store.putComponent(npcRef, lifeStageType, stage);
            return;
        }

        double current = CompanionModelScaleService.resolveCurrentScale(npcRef, store, 1.0);
        CompanionModelScaleService.applyScale(npcRef, npc, store, current * ratio);
    }

    static String resolveStageId(@Nullable TameworkLifeStageComponent component, long nowMs) {
        if (component == null) {
            return STAGE_ADULT;
        }
        if (!component.isGrowthScalingEnabled()) {
            String normalized = normalizeStage(component.getStage());
            return normalized != null ? normalized : STAGE_ADULT;
        }
        long adultAtMs = component.getAdultAtMs();
        long adolescentAtMs = component.getAdolescentAtMs();
        long bornAtMs = component.getBornAtMs();

        if (hasTimelineTimestamp(adultAtMs) && nowMs >= adultAtMs) {
            return STAGE_ADULT;
        }
        if (hasTimelineTimestamp(adolescentAtMs)
                && adultAtMs > adolescentAtMs
                && nowMs >= adolescentAtMs) {
            return STAGE_ADOLESCENT;
        }
        if (hasTimelineTimestamp(bornAtMs)) {
            return STAGE_BABY;
        }
        String normalized = normalizeStage(component.getStage());
        return normalized != null ? normalized : STAGE_ADULT;
    }

    static double resolveScale(@Nullable TameworkLifeStageComponent component, long nowMs) {
        if (component == null) {
            return 1.0;
        }
        double babyStart = clampScale(component.getBabyScale());
        double adolescentStart = clampScale(component.getAdolescentScale());
        double adolescentSwitch = clampScale(component.getAdolescentSwitchScale());
        double adultStart = clampScale(component.getAdultStartScale());
        double adultSwitch = clampScale(component.getAdultSwitchScale());
        double adultFinal = clampScale(component.getAdultScale());

        if (!component.isGrowthScalingEnabled()) {
            return adultFinal;
        }

        long bornAtMs = component.getBornAtMs();
        long adolescentAtMs = component.getAdolescentAtMs();
        long adultAtMs = component.getAdultAtMs();
        long fullyGrownAtMs = component.getFullyGrownAtMs();
        boolean hasAdolescentStage = adultAtMs > adolescentAtMs;
        double babySwitch = hasAdolescentStage ? adolescentSwitch : adultSwitch;
        if (fullyGrownAtMs <= bornAtMs) {
            return adultFinal;
        }
        if (nowMs <= bornAtMs) {
            return babyStart;
        }
        if (adolescentAtMs > bornAtMs && nowMs < adolescentAtMs) {
            double progress = (double) (nowMs - bornAtMs) / (double) (adolescentAtMs - bornAtMs);
            return lerp(babyStart, babySwitch, progress);
        }
        if (hasAdolescentStage && nowMs < adultAtMs) {
            double progress = (double) (nowMs - adolescentAtMs) / (double) (adultAtMs - adolescentAtMs);
            return lerp(adolescentStart, adultSwitch, progress);
        }
        long adultStartAtMs = hasTimelineTimestamp(adultAtMs) ? adultAtMs : Math.max(adolescentAtMs, bornAtMs);
        if (fullyGrownAtMs > adultStartAtMs && nowMs < fullyGrownAtMs) {
            double progress = (double) (nowMs - adultStartAtMs) / (double) (fullyGrownAtMs - adultStartAtMs);
            return lerp(adultStart, adultFinal, progress);
        }
        return adultFinal;
    }

    /**
     * Replaces a stored adult role left over from another role family with the NPC's current role.
     *
     * <p>A role change outside the lifecycle, such as taming a wild {@code Deer_Doe} into
     * {@code Tamed_Deer_Doe}, keeps the life-stage component. Its stored adult role then names the old
     * family, and the next refresh would switch the NPC back to it. The stored role is stale when the
     * current role is itself an adult role of {@code family} and the stored one is not.
     *
     * @return true when the stored adult role changed
     */
    static boolean adoptCurrentAdultRole(@Nonnull TameworkLifeStageComponent component,
                                         @Nullable String roleId,
                                         @Nonnull TwBreedingConfig.RoleFamily family) {
        String stored = component.getAdultRoleId();
        if (stored == null || stored.isBlank()
                || !family.matchesAdultRole(roleId) || family.matchesAdultRole(stored)) {
            return false;
        }
        component.setAdultRoleId(roleId);
        return true;
    }

    /**
     * Makes the current role of an animal that was already an adult its stored adult role.
     *
     * <p>Growth picks a role once, when a juvenile becomes an adult. An adult in another role was changed
     * afterwards on purpose (an evolution through the {@code Role} action or a {@code SetRole} effect), and the
     * stored role would switch it back. {@link #adoptCurrentAdultRole} covers only a change into another
     * breeding family; this also covers a role with no breeding config and another adult role of the same
     * family. An adult still in its baby or adolescent role is waiting for its growth role (it was mounted when
     * it grew up), so it keeps the stored one, and the temporary parking role of a mount is never adopted.
     *
     * @return true when the stored adult role changed
     */
    static boolean adoptSettledAdultRole(@Nonnull TameworkLifeStageComponent component, @Nullable String roleId) {
        String stored = component.getAdultRoleId();
        if (stored == null || stored.isBlank() || roleId == null || roleId.isBlank()
                || CanonicalCompanionRolePolicy.isTemporaryParkingRole(roleId)
                || roleIdsMatch(roleId, stored)
                || roleIdsMatch(roleId, component.getBabyRoleId())
                || roleIdsMatch(roleId, component.getAdolescentRoleId())) {
            return false;
        }
        component.setAdultRoleId(roleId);
        return true;
    }

    /**
     * Replaces stored baby and adolescent roles that are not in the NPC's current role family with that family's.
     *
     * <p>A role change outside the lifecycle (a renamed role whose old id now only changes into the new one, or a
     * wild juvenile tamed into its tamed role) keeps the life-stage component. While the NPC is a baby or adolescent,
     * the lifecycle switches it to the stored juvenile role, so a stored role from another family would switch it
     * straight back. The stored adult role is left alone: it keeps the adult chosen at birth, and
     * {@link #adoptCurrentAdultRole} replaces a stale one once the NPC is in an adult role of the family.
     *
     * @return true when a stored juvenile role changed
     */
    static boolean adoptCurrentJuvenileRoles(@Nonnull TameworkLifeStageComponent component,
                                             @Nullable String roleId,
                                             @Nonnull TwBreedingConfig.RoleFamily family) {
        if (!family.matchesRole(roleId)) {
            return false;
        }
        boolean changed = false;
        String baby = component.getBabyRoleId();
        if (baby != null && !baby.isBlank() && !family.matchesRole(baby)) {
            component.setBabyRoleId(blankToNull(family.getBabyRoleId()));
            changed = true;
        }
        String adolescent = component.getAdolescentRoleId();
        if (adolescent != null && !adolescent.isBlank() && !family.matchesRole(adolescent)) {
            component.setAdolescentRoleId(blankToNull(family.getAdolescentRoleId()));
            changed = true;
        }
        return changed;
    }

    /** True while the companion has not reached its adult stage. */
    public static boolean isGrowing(@Nullable TameworkLifeStageComponent component) {
        String stage = component == null ? null : normalizeStage(component.getStage());
        return STAGE_BABY.equals(stage) || STAGE_ADOLESCENT.equals(stage);
    }

    /**
     * The life stage of an adult that was put in {@code roleId} on purpose: that is its adult role from now on, and
     * its younger roles are those of the role's own family, or none. Without this the next refresh would switch the
     * companion back to the role it grew into.
     */
    @Nonnull
    public static TameworkLifeStageComponent settledInRole(@Nonnull TameworkLifeStageComponent component,
                                                           @Nonnull String roleId) {
        TwBreedingConfig config = TwBreedingConfig.resolveForRole(roleId);
        TwBreedingConfig.RoleFamily family = null;
        if (config != null && config.isEnabled()) {
            family = config.resolveLifecycleLineFamilyForRole(roleId);
            family = family != null ? family : config.resolveLifecycleFamilyForRole(roleId);
        }
        TameworkLifeStageComponent settled = component.clone();
        settled.setAdultRoleId(roleId);
        settled.setBabyRoleId(family == null ? null : blankToNull(family.getBabyRoleId()));
        settled.setAdolescentRoleId(family == null ? null : blankToNull(family.getAdolescentRoleId()));
        return settled;
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static boolean normalizeComponentDefaults(TameworkLifeStageComponent component,
                                                      Ref<EntityStore> npcRef,
                                                      Store<EntityStore> store) {
        boolean changed = false;
        String stage = normalizeStage(component.getStage());
        if (stage == null) {
            component.setStage(STAGE_ADULT);
            changed = true;
        } else if (!stage.equals(component.getStage())) {
            component.setStage(stage);
            changed = true;
        }

        if (!Double.isFinite(component.getAdultScale()) || component.getAdultScale() <= 0.0) {
            component.setAdultScale(resolveAdultScale(npcRef, store, component.getAdultRoleId()));
            changed = true;
        }
        if (!Double.isFinite(component.getBabyScale()) || component.getBabyScale() <= 0.0) {
            component.setBabyScale(resolveBabyScale(component.getAdultScale()));
            changed = true;
        }
        if (!Double.isFinite(component.getAdolescentScale()) || component.getAdolescentScale() <= 0.0) {
            component.setAdolescentScale(resolveAdolescentScale(component.getAdultScale()));
            changed = true;
        }
        if (!Double.isFinite(component.getAdolescentSwitchScale()) || component.getAdolescentSwitchScale() <= 0.0) {
            component.setAdolescentSwitchScale(component.getAdolescentScale());
            changed = true;
        }
        if (!Double.isFinite(component.getAdultStartScale()) || component.getAdultStartScale() <= 0.0) {
            component.setAdultStartScale(component.getAdolescentScale());
            changed = true;
        }
        if (!Double.isFinite(component.getAdultSwitchScale()) || component.getAdultSwitchScale() <= 0.0) {
            component.setAdultSwitchScale(component.getAdultScale());
            changed = true;
        }

        String roleId = CompanionRoleIdResolver.resolveRoleId(npcRef, store);
        if (roleId != null && !roleId.isBlank()) {
            TwBreedingConfig config = TwBreedingConfig.resolveForRole(roleId);
            TwBreedingConfig.RoleFamily family = resolveLifecycleFamilyForProgression(config, roleId);
            if (family != null) {
                changed |= adoptCurrentAdultRole(component, roleId, family);
                changed |= adoptCurrentJuvenileRoles(component, roleId, family);
                if ((component.getAdultRoleId() == null || component.getAdultRoleId().isBlank())
                        && family.getAdultRoleId() != null
                        && !family.getAdultRoleId().isBlank()) {
                    component.setAdultRoleId(family.matchesAdultRole(roleId) ? roleId : family.getAdultRoleId());
                    changed = true;
                }
                if ((component.getBabyRoleId() == null || component.getBabyRoleId().isBlank())
                        && family.getBabyRoleId() != null
                        && !family.getBabyRoleId().isBlank()) {
                    component.setBabyRoleId(family.getBabyRoleId());
                    changed = true;
                }
                if ((component.getAdolescentRoleId() == null || component.getAdolescentRoleId().isBlank())
                        && family.getAdolescentRoleId() != null
                        && !family.getAdolescentRoleId().isBlank()) {
                    component.setAdolescentRoleId(family.getAdolescentRoleId());
                    changed = true;
                }
            }
        }

        if (!component.isJuvenileClockInitialized()) changed |= migrateLegacyTimelineBasis(component, npcRef, store);

        if (component.getFullyGrownAtMs() < component.getAdultAtMs()) {
            component.setFullyGrownAtMs(component.getAdultAtMs());
            changed = true;
        }
        if (component.isGrowthScalingEnabled()
                && hasTimelineTimestamp(component.getBornAtMs())
                && hasTimelineTimestamp(component.getFullyGrownAtMs())
                && component.getFullyGrownAtMs() <= component.getBornAtMs()) {
            component.setGrowthScalingEnabled(false);
            component.setStage(STAGE_ADULT);
            changed = true;
        }
        return changed;
    }

    private static boolean migrateLegacyTimelineBasis(TameworkLifeStageComponent component,
                                                      Ref<EntityStore> npcRef,
                                                      Store<EntityStore> store) {
        if (component == null || npcRef == null || !npcRef.isValid() || store == null) {
            return false;
        }
        long nowGameMs = BreedingTimeService.resolveCurrentTimeMs(store);
        if (!hasLegacyTimelineTimestamp(component, nowGameMs)) {
            return false;
        }

        if (!component.isGrowthScalingEnabled()) {
            boolean cleared = false;
            String normalizedStage = normalizeStage(component.getStage());
            if (!STAGE_ADULT.equals(normalizedStage)) {
                component.setStage(STAGE_ADULT);
                cleared = true;
            }
            if (component.getBornAtMs() != 0L) {
                component.setBornAtMs(0L);
                cleared = true;
            }
            if (component.getAdolescentAtMs() != 0L) {
                component.setAdolescentAtMs(0L);
                cleared = true;
            }
            if (component.getAdultAtMs() != 0L) {
                component.setAdultAtMs(0L);
                cleared = true;
            }
            if (component.getFullyGrownAtMs() != 0L) {
                component.setFullyGrownAtMs(0L);
                cleared = true;
            }
            return cleared;
        }

        long nowRealMs = System.currentTimeMillis();
        TwBreedingConfig.TimerBasis timerBasis = resolveTimerBasis(npcRef, store);

        long born = migrateLegacyAbsoluteTimestamp(component.getBornAtMs(), nowRealMs, nowGameMs, timerBasis, store);
        long adolescent = migrateLegacyAbsoluteTimestamp(
                component.getAdolescentAtMs(),
                nowRealMs,
                nowGameMs,
                timerBasis,
                store
        );
        long adult = migrateLegacyAbsoluteTimestamp(component.getAdultAtMs(), nowRealMs, nowGameMs, timerBasis, store);
        long fullyGrown = migrateLegacyAbsoluteTimestamp(
                component.getFullyGrownAtMs(),
                nowRealMs,
                nowGameMs,
                timerBasis,
                store
        );

        if (born > 0L) {
            if (adolescent > 0L && adolescent <= born) {
                adolescent = born + 1L;
            }
            if (adult > 0L && adult <= adolescent) {
                adult = adolescent + 1L;
            }
            if (fullyGrown > 0L && fullyGrown <= adult) {
                fullyGrown = adult + 1L;
            }
        }

        boolean changed = false;
        if (born != component.getBornAtMs()) {
            component.setBornAtMs(born);
            changed = true;
        }
        if (adolescent != component.getAdolescentAtMs()) {
            component.setAdolescentAtMs(adolescent);
            changed = true;
        }
        if (adult != component.getAdultAtMs()) {
            component.setAdultAtMs(adult);
            changed = true;
        }
        if (fullyGrown != component.getFullyGrownAtMs()) {
            component.setFullyGrownAtMs(fullyGrown);
            changed = true;
        }
        return changed;
    }

    private static boolean hasLegacyTimelineTimestamp(TameworkLifeStageComponent component, long nowGameMs) {
        return LegacyWorldTimestampClassifier.shouldTranslate(component.getBornAtMs(), nowGameMs)
                || LegacyWorldTimestampClassifier.shouldTranslate(component.getAdolescentAtMs(), nowGameMs)
                || LegacyWorldTimestampClassifier.shouldTranslate(component.getAdultAtMs(), nowGameMs)
                || LegacyWorldTimestampClassifier.shouldTranslate(component.getFullyGrownAtMs(), nowGameMs);
    }

    private static long migrateLegacyAbsoluteTimestamp(long legacyTimestampMs,
                                                       long nowRealMs,
                                                       long nowGameMs,
                                                       TwBreedingConfig.TimerBasis timerBasis,
                                                       Store<EntityStore> store) {
        if (!LegacyWorldTimestampClassifier.shouldTranslate(legacyTimestampMs, nowGameMs)) {
            return legacyTimestampMs;
        }
        long deltaRealMs = legacyTimestampMs - nowRealMs;
        long deltaGameMs = BreedingTimeService.legacyRealToGameDurationMs(
                Math.abs(deltaRealMs) / 1000.0,
                timerBasis,
                store
        );
        if (deltaGameMs <= 0L) {
            return nowGameMs;
        }
        return deltaRealMs < 0L
                ? nowGameMs - deltaGameMs
                : nowGameMs + deltaGameMs;
    }

    private static TwBreedingConfig.TimerBasis resolveTimerBasis(Ref<EntityStore> npcRef,
                                                                 Store<EntityStore> store) {
        String roleId = CompanionRoleIdResolver.resolveRoleId(npcRef, store);
        TwBreedingConfig config = roleId != null ? TwBreedingConfig.resolveForRole(roleId) : null;
        return config != null
                ? config.resolveTiming(roleId).getTimerBasis()
                : TwBreedingConfig.TimerBasis.WORLD_TIME_SCALED;
    }

    private static boolean applyLifecycleRoleForStage(@Nullable Ref<EntityStore> npcRef,
                                                      @Nullable NPCComponent providedNpc,
                                                      @Nullable Store<EntityStore> store,
                                                      @Nullable String stage,
                                                      @Nullable TameworkLifeStageComponent lifeStage) {
        if (npcRef == null || !npcRef.isValid() || store == null || stage == null || stage.isBlank()) {
            return false;
        }
        NPCComponent npc = providedNpc != null ? providedNpc : store.getComponent(npcRef, NPCComponent.getComponentType());
        if (npc == null) {
            return false;
        }
        if (isMounted(npcRef, store)) {
            return false;
        }
        String currentRoleId = resolveRoleId(npc);
        if (currentRoleId == null || currentRoleId.isBlank()) {
            return false;
        }
        if ("Empty_Role".equalsIgnoreCase(currentRoleId)) {
            return false;
        }
        String targetRoleId = resolveTargetRoleIdForStage(stage, lifeStage, null);
        if (targetRoleId == null || targetRoleId.isBlank()) {
            TwBreedingConfig config = TwBreedingConfig.resolveForRole(currentRoleId);
            if (config == null || !config.isEnabled()) {
                return false;
            }
            TwBreedingConfig.OffspringLifecycleSettings lifecycle = config.resolveOffspringLifecycle(currentRoleId);
            if (lifecycle == null || !lifecycle.isEnabled()) {
                return false;
            }
            TwBreedingConfig.RoleFamily family = resolveLifecycleFamilyForProgression(config, currentRoleId);
            targetRoleId = resolveTargetRoleIdForStage(stage, lifeStage, family);
            if (targetRoleId == null || targetRoleId.isBlank()) {
                family = resolveLifecycleFamilyForProgression(config, resolveRoleIdFromIndex(npc));
                targetRoleId = resolveTargetRoleIdForStage(stage, lifeStage, family);
            }
        }
        if (targetRoleId == null || targetRoleId.isBlank()) {
            return false;
        }
        NPCPlugin plugin = NPCPlugin.get();
        if (plugin == null) {
            return false;
        }
        int targetRoleIndex = plugin.getIndex(targetRoleId);
        if (targetRoleIndex < 0) {
            return false;
        }
        if (npc.getRoleIndex() == targetRoleIndex) {
            return false;
        }
        Role role = npc.getRole();
        if (role == null) {
            return false;
        }
        RoleChangeSystem.requestRoleChange(npcRef, role, targetRoleIndex, true, store);
        scheduleInitialScaleRetry(npcRef, npc, store, ROLE_CHANGE_SCALE_MAX_RETRIES, targetRoleId);
        return true;
    }

    @Nullable
    private static String resolveTargetRoleIdForStage(@Nullable String stage,
                                                      @Nullable TameworkLifeStageComponent lifeStage,
                                                      @Nullable TwBreedingConfig.RoleFamily family) {
        if (stage == null || stage.isBlank()) {
            return null;
        }
        if (STAGE_BABY.equals(stage)) {
            if (lifeStage != null && lifeStage.getBabyRoleId() != null && !lifeStage.getBabyRoleId().isBlank()) {
                return lifeStage.getBabyRoleId();
            }
            if (family == null) {
                return null;
            }
            if (family.getBabyRoleId() != null && !family.getBabyRoleId().isBlank()) {
                return family.getBabyRoleId();
            }
            return family.getAdultRoleId();
        }
        if (STAGE_ADOLESCENT.equals(stage)) {
            if (lifeStage != null
                    && lifeStage.getAdolescentRoleId() != null
                    && !lifeStage.getAdolescentRoleId().isBlank()) {
                return lifeStage.getAdolescentRoleId();
            }
            if (lifeStage != null && lifeStage.getAdultRoleId() != null && !lifeStage.getAdultRoleId().isBlank()) {
                return lifeStage.getAdultRoleId();
            }
            if (family == null) {
                return null;
            }
            if (family.getAdolescentRoleId() != null && !family.getAdolescentRoleId().isBlank()) {
                return family.getAdolescentRoleId();
            }
            return family.getAdultRoleId();
        }
        if (lifeStage != null && lifeStage.getAdultRoleId() != null && !lifeStage.getAdultRoleId().isBlank()) {
            return lifeStage.getAdultRoleId();
        }
        if (family == null) {
            return null;
        }
        return family.getAdultRoleId();
    }

    private static LifecycleComputation computeLifecycle(long nowMs,
                                                         double adultScale,
                                                         @Nullable TwBreedingConfig breedingConfig,
                                                         @Nullable TwBreedingConfig.RoleFamily preResolvedFamily,
                                                         @Nullable String spawnedRoleId,
                                                         @Nullable Store<EntityStore> store) {
        return computeLifecycle(
                nowMs,
                adultScale,
                breedingConfig,
                preResolvedFamily,
                spawnedRoleId,
                store,
                LifecycleFamilyResolution.CURRENT_CONFIG_FALLBACK
        );
    }

    private static LifecycleComputation computeLifecycle(long nowMs,
                                                         double adultScale,
                                                         @Nullable TwBreedingConfig breedingConfig,
                                                         @Nullable TwBreedingConfig.RoleFamily preResolvedFamily,
                                                         @Nullable String spawnedRoleId,
                                                         @Nullable Store<EntityStore> store,
                                                         @Nonnull LifecycleFamilyResolution familyResolution) {
        TwBreedingConfig.RoleFamily family = resolveLifecycleFamilyForInitialization(
                breedingConfig, preResolvedFamily, spawnedRoleId, familyResolution
        );
        CompanionOffspringLifecycleComputation.Result result =
                CompanionOffspringLifecycleComputation.compute(
                        nowMs, adultScale, breedingConfig, family, spawnedRoleId, store
                );
        return new LifecycleComputation(
                result.babyStartScale(), result.adolescentStartScale(),
                result.adolescentSwitchScale(), result.adultStartScale(),
                result.adultSwitchScale(), result.adultFinalScale(),
                result.adolescentAtMs(), result.adultAtMs(), result.fullyGrownAtMs()
        );
    }

    @Nullable
    static TwBreedingConfig.RoleFamily resolveLifecycleFamilyForInitialization(
            @Nullable TwBreedingConfig breedingConfig,
            @Nullable TwBreedingConfig.RoleFamily preResolvedFamily,
            @Nullable String spawnedRoleId,
            @Nonnull LifecycleFamilyResolution familyResolution) {
        if (preResolvedFamily != null
                || familyResolution == LifecycleFamilyResolution.PLANNED_SELECTION_ONLY) {
            return preResolvedFamily;
        }
        return resolveLifecycleFamilyForProgression(breedingConfig, spawnedRoleId);
    }

    private static void scheduleGrowthTick(@Nonnull GrowthTicker ticker, @Nonnull UUID npcUuid) {
        CompletableFuture.runAsync(
                () -> {
                    try {
                        ticker.world.execute(() -> onGrowthTick(ticker, npcUuid));
                    } catch (RuntimeException rejected) {
                        // The world stopped first. Clear the entry so the NPC can tick again on load.
                        ACTIVE_GROWTH_TICKERS.remove(npcUuid, ticker);
                    }
                },
                CompletableFuture.delayedExecutor(GROWTH_TICK_INTERVAL_MS, TimeUnit.MILLISECONDS)
        );
    }

    private static void scheduleInitialScaleRetry(Ref<EntityStore> npcRef,
                                                  @Nullable NPCComponent npc,
                                                  Store<EntityStore> store,
                                                  int remainingRetries,
                                                  @Nullable String expectedRoleId) {
        int settleRetries = expectedRoleId != null && !expectedRoleId.isBlank()
                ? ROLE_CHANGE_SCALE_SETTLE_RETRIES
                : 0;
        scheduleInitialScaleRetry(npcRef, npc, store, remainingRetries, expectedRoleId, settleRetries);
    }

    private static void scheduleInitialScaleRetry(Ref<EntityStore> npcRef,
                                                  @Nullable NPCComponent npc,
                                                  Store<EntityStore> store,
                                                  int remainingRetries,
                                                  @Nullable String expectedRoleId,
                                                  int settleRetriesRemaining) {
        World world = store.getExternalData() != null ? store.getExternalData().getWorld() : null;
        UUID npcUuid = npc != null ? resolveUuid(npcRef, store) : null;
        if (world == null || npcUuid == null || remainingRetries <= 0) {
            return;
        }
        int nextSettleRetries = Math.max(0, settleRetriesRemaining);
        CompletableFuture.runAsync(
                () -> world.execute(() -> onInitialScaleRetry(
                        world,
                        npcUuid,
                        remainingRetries,
                        expectedRoleId,
                        nextSettleRetries
                )),
                CompletableFuture.delayedExecutor(INITIAL_SCALE_RETRY_INTERVAL_MS, TimeUnit.MILLISECONDS)
        );
    }

    private static void onInitialScaleRetry(@Nullable World world,
                                            @Nullable UUID npcUuid,
                                            int remainingRetries,
                                            @Nullable String expectedRoleId,
                                            int settleRetriesRemaining) {
        if (world == null || npcUuid == null || remainingRetries <= 0) {
            return;
        }
        Ref<EntityStore> npcRef = world.getEntityRef(npcUuid);
        if (npcRef == null || !npcRef.isValid()) {
            return;
        }
        Store<EntityStore> store = world.getEntityStore().getStore();
        if (store == null) {
            return;
        }
        ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
        if (type == null) {
            return;
        }
        TameworkLifeStageComponent stage = store.getComponent(npcRef, type);
        if (stage == null) {
            return;
        }
        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        String currentRoleId = resolveRoleId(npc);
        boolean targetRoleReady = expectedRoleId == null
                || expectedRoleId.isBlank()
                || (currentRoleId != null && expectedRoleId.equalsIgnoreCase(currentRoleId));
        double targetScale = resolveScale(stage, AnimalProgressionService.lifeTime(stage, store));
        boolean applied = CompanionModelScaleService.applyScale(npcRef, npc, store, targetScale);
        boolean closeEnough = isScaleClose(npcRef, store, targetScale);
        boolean roleSpecificRetry = expectedRoleId != null && !expectedRoleId.isBlank();
        if (!roleSpecificRetry) {
            if (remainingRetries <= 1 || applied || closeEnough) {
                return;
            }
            scheduleInitialScaleRetry(npcRef, npc, store, remainingRetries - 1, expectedRoleId, 0);
            return;
        }
        int nextSettleRetries = settleRetriesRemaining;
        if (!targetRoleReady) {
            nextSettleRetries = ROLE_CHANGE_SCALE_SETTLE_RETRIES;
        } else if (applied || closeEnough) {
            nextSettleRetries = Math.max(0, settleRetriesRemaining - 1);
        } else {
            nextSettleRetries = ROLE_CHANGE_SCALE_SETTLE_RETRIES;
        }
        if (remainingRetries <= 1) {
            return;
        }
        if (targetRoleReady && (applied || closeEnough) && nextSettleRetries <= 0) {
            return;
        }
        scheduleInitialScaleRetry(
                npcRef,
                npc,
                store,
                remainingRetries - 1,
                expectedRoleId,
                nextSettleRetries
        );
    }

    private static void onGrowthTick(GrowthTicker ticker, UUID npcUuid) {
        if (ticker == null || npcUuid == null || ACTIVE_GROWTH_TICKERS.get(npcUuid) != ticker) {
            return;
        }
        boolean rescheduled = false;
        try {
            Ref<EntityStore> npcRef = ticker.world.getEntityRef(npcUuid);
            Store<EntityStore> store = ticker.world.getEntityStore().getStore();
            if (npcRef == null || !npcRef.isValid() || store == null) {
                return;
            }
            NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
            refreshLifeStage(npcRef, npc, store, true);
            if (isGrowthInProgress(npcRef, store)) {
                scheduleGrowthTick(ticker, npcUuid);
                rescheduled = true;
            }
        } finally {
            if (!rescheduled) {
                ACTIVE_GROWTH_TICKERS.remove(npcUuid, ticker);
            }
        }
    }

    /** One scheduled growth ticker. Compared by identity, so each schedule is its own token. */
    private static final class GrowthTicker {
        private final World world;

        private GrowthTicker(World world) {
            this.world = world;
        }
    }

    private static boolean isGrowthInProgress(Ref<EntityStore> npcRef, Store<EntityStore> store) {
        ComponentType<EntityStore, TameworkLifeStageComponent> type = TameworkLifeStageComponent.getComponentType();
        if (type == null) {
            return false;
        }
        TameworkLifeStageComponent stage = store.getComponent(npcRef, type);
        return stage != null && (stage.isGrowthScalingEnabled() || isAgingEnabled(npcRef, store));
    }

    /** Whether this NPC's current role has adult aging turned on. */
    public static boolean isAgingEnabled(Ref<EntityStore> ref, Store<EntityStore> store) {
        TwBreedingConfig config = TwBreedingConfig.resolveForRole(CompanionRoleIdResolver.resolveRoleId(ref, store));
        return config != null && config.resolveAging(CompanionRoleIdResolver.resolveRoleId(ref, store)).isEnabled();
    }

    /** Clears scheduler ownership during plugin shutdown; queued callbacks become inert. */
    public static void shutdown() { ACTIVE_GROWTH_TICKERS.clear(); }

    private static boolean isUninitializedAdultComponent(@Nullable TameworkLifeStageComponent component) {
        if (component == null) {
            return false;
        }
        if (!STAGE_ADULT.equals(normalizeStage(component.getStage()))) {
            return false;
        }
        if (component.isGrowthScalingEnabled()) {
            return false;
        }
        return component.getBornAtMs() == 0L
                && component.getAdolescentAtMs() == 0L
                && component.getAdultAtMs() == 0L
                && component.getFullyGrownAtMs() == 0L;
    }

    @Nullable
    private static String inferStageFromFamilyRole(@Nullable String roleId,
                                                   @Nullable TwBreedingConfig.RoleFamily family) {
        if (roleId == null || roleId.isBlank() || family == null) {
            return null;
        }
        if (roleIdsMatch(roleId, family.getBabyRoleId())) {
            return STAGE_BABY;
        }
        if (roleIdsMatch(roleId, family.getAdolescentRoleId())) {
            return STAGE_ADOLESCENT;
        }
        if (family.matchesAdultRole(roleId)) {
            return STAGE_ADULT;
        }
        return null;
    }

    private static boolean roleIdsMatch(@Nullable String left, @Nullable String right) {
        if (left == null || left.isBlank() || right == null || right.isBlank()) {
            return false;
        }
        return normalizeRoleId(left).equals(normalizeRoleId(right));
    }

    private static String normalizeRoleId(String roleId) {
        String normalized = roleId.trim().toLowerCase(Locale.ROOT);
        int separator = normalized.lastIndexOf(':');
        if (separator >= 0 && separator < normalized.length() - 1) {
            return normalized.substring(separator + 1);
        }
        return normalized;
    }

    private static boolean isAdultRoleFallback(@Nullable String roleId) {
        if (roleId == null || roleId.isBlank()) {
            return true;
        }
        String normalized = roleId.trim().toLowerCase(Locale.ROOT);
        return !normalized.contains("baby") && !normalized.contains("adolescent");
    }

    @Nullable
    private static String normalizeStage(@Nullable String stage) {
        if (stage == null || stage.isBlank()) {
            return null;
        }
        String normalized = stage.trim().toLowerCase(Locale.ROOT);
        if ("baby".equals(normalized)) {
            return STAGE_BABY;
        }
        if ("adolescent".equals(normalized) || "juvenile".equals(normalized)) {
            return STAGE_ADOLESCENT;
        }
        if ("adult".equals(normalized)) {
            return STAGE_ADULT;
        }
        return null;
    }

    @Nullable
    private static String resolveRoleId(@Nullable NPCComponent npc) {
        if (npc == null) {
            return null;
        }
        String fromIndex = resolveRoleIdFromIndex(npc);
        if (fromIndex != null && !fromIndex.isBlank()) {
            return fromIndex;
        }
        String roleName = npc.getRoleName();
        if (roleName != null && !roleName.isBlank()) {
            return roleName;
        }
        return null;
    }

    @Nullable
    private static String resolveRoleIdFromIndex(@Nullable NPCComponent npc) {
        if (npc == null) {
            return null;
        }
        int roleIndex = npc.getRoleIndex();
        if (roleIndex < 0) {
            return null;
        }
        NPCPlugin plugin = NPCPlugin.get();
        if (plugin == null) {
            return null;
        }
        String resolved = plugin.getName(roleIndex);
        return resolved == null || resolved.isBlank() ? null : resolved;
    }

    private static boolean isMounted(@Nullable Ref<EntityStore> npcRef,
                                     @Nullable Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return false;
        }
        try {
            ComponentType<EntityStore, NPCMountComponent> mountType = NPCMountComponent.getComponentType();
            return mountType != null && store.getComponent(npcRef, mountType) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static double resolveAdultScale(Ref<EntityStore> npcRef,
                                            Store<EntityStore> store,
                                            @Nullable String adultRoleId) {
        double fallback = clampScale(CompanionModelScaleService.resolveCurrentScale(npcRef, store, 1.0));
        return clampScale(CompanionAdultScaleResolver.resolveAdultScale(npcRef, store, adultRoleId, fallback));
    }

    private static double resolveBabyScale(double adultScale) {
        return clampScale(adultScale * DEFAULT_BABY_SCALE_FACTOR);
    }

    private static double resolveAdolescentScale(double adultScale) {
        return clampScale(adultScale * DEFAULT_ADOLESCENT_SCALE_FACTOR);
    }

    private static double clampScale(double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            return 1.0;
        }
        return Math.max(MIN_SCALE, value);
    }

    private static double sanitizeMultiplier(double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            return 1.0;
        }
        return value;
    }

    private static boolean isScaleClose(@Nullable Ref<EntityStore> npcRef,
                                        @Nullable Store<EntityStore> store,
                                        double targetScale) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return false;
        }
        double currentScale = CompanionModelScaleService.resolveCurrentScale(npcRef, store, 1.0);
        return Math.abs(currentScale - targetScale) <= 0.0001;
    }

    private static boolean hasTimelineTimestamp(long value) {
        return value != 0L;
    }

    private static boolean enteredAdultStage(@Nullable String previousStage, @Nullable String resolvedStage) {
        return STAGE_ADULT.equals(resolvedStage)
                && previousStage != null
                && !STAGE_ADULT.equals(previousStage);
    }

    private static double lerp(double start, double end, double progress) {
        double clamped = progress;
        if (clamped < 0.0) {
            clamped = 0.0;
        } else if (clamped > 1.0) {
            clamped = 1.0;
        }
        return start + (end - start) * clamped;
    }

    private record LifecycleComputation(double babyStartScale,
                                        double adolescentStartScale,
                                        double adolescentSwitchScale,
                                        double adultStartScale,
                                        double adultSwitchScale,
                                        double adultFinalScale,
                                        long adolescentAtMs,
                                        long adultAtMs,
                                        long fullyGrownAtMs) {
    }
}
