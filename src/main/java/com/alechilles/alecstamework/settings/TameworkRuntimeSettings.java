package com.alechilles.alecstamework.settings;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.api.access.AccessLevel;
import com.alechilles.alecstamework.config.assets.TwGlobalConfig;
import com.alechilles.alecstamework.config.assets.TwNeedsConfig;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Non-null runtime view of the server-wide settings owned by `/tw settings`.
 */
public final class TameworkRuntimeSettings {
    @Nullable
    private static volatile TameworkRuntimeSettings cachedCurrent;

    private final ResolvedTameworkSettings values;
    private final NeedsResourceMode resolvedNeedsResourceMode;
    private final TwNeedsConfig.TickPolicySettings resolvedNeedsTickPolicy;
    private final TwNeedsConfig.DamageSettings resolvedNeedsDamage;
    private final AnimalAgingMode resolvedAnimalAgingMode;
    private final CaptureItemOwnershipMode resolvedCaptureItemOwnership;
    private final AccessLevel resolvedSharingHighestLevel;

    private TameworkRuntimeSettings(@Nonnull ResolvedTameworkSettings values) {
        this.values = values;
        this.resolvedNeedsResourceMode = NeedsResourceMode.fromConfigValue(values.needsResourceMode());
        this.resolvedNeedsTickPolicy = TwNeedsConfig.TickPolicySettings.of(
                TwNeedsConfig.TickPolicyMode.fromConfigValue(values.needsTickPolicyMode()),
                values.needsOwnerOfflineGraceHours(),
                values.needsOwnerOfflineDecayMultiplier()
        );
        this.resolvedNeedsDamage = TwNeedsConfig.DamageSettings.of(
                values.needsDamageEnabled(),
                TwNeedsConfig.DamageModel.fromConfigValue(values.needsDamageModel()),
                TwNeedsConfig.DualNeedRule.fromConfigValue(values.needsDamageDualNeedRule()),
                values.needsStarvationDamagePerMinute(),
                values.needsDehydrationDamagePerMinute(),
                values.needsDamageLethal()
        );
        this.resolvedAnimalAgingMode = AnimalAgingMode.fromConfigValue(values.animalAgingMode());
        this.resolvedCaptureItemOwnership = values.captureItemOwnershipMode();
        this.resolvedSharingHighestLevel = values.sharingHighestAccessLevel();
    }

    @Nonnull
    public static TameworkRuntimeSettings current() {
        ResolvedTameworkSettings values = TameworkSettingsStore.loadRuntimeGlobalSettings();
        TameworkRuntimeSettings cached = cachedCurrent;
        // The settings store replaces this immutable snapshot when settings change.
        if (cached != null && cached.values == values) {
            return cached;
        }
        TameworkRuntimeSettings refreshed = new TameworkRuntimeSettings(values);
        cachedCurrent = refreshed;
        return refreshed;
    }

    @Nullable
    public static TameworkRuntimeSettings currentOrNull() {
        try {
            if (Tamework.getInstance() == null) {
                return null;
            }
            return current();
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nonnull
    public static TameworkRuntimeSettings from(@Nonnull ResolvedTameworkSettings values) {
        return new TameworkRuntimeSettings(values);
    }

    @Nonnull
    public ResolvedTameworkSettings values() {
        return values;
    }

    /**
     * Stable non-negative fingerprint used to keep one admission on one immutable settings view.
     */
    public long revision() {
        long hash = 0xcbf29ce484222325L;
        String serialized = values.toString();
        for (int index = 0; index < serialized.length(); index++) {
            hash ^= serialized.charAt(index);
            hash *= 0x100000001b3L;
        }
        return hash & Long.MAX_VALUE;
    }

    public int populationLimitPerPlayerOwnedTotal() {
        return values.populationLimitPerPlayerOwnedTotal();
    }

    /** The limit on a player's companions out in the world; 0 = no limit. */
    public int populationLimitPerPlayerDeployedTotal() {
        return values.populationLimitPerPlayerDeployedTotal();
    }

    @Nonnull
    public String populationPerPlayerLimitScope() {
        return values.populationPerPlayerLimitScope();
    }

    public boolean simpleClaimsEnabled() {
        return values.simpleClaimsEnabled();
    }

    public int simpleClaimsLimitPerClaimChunk() {
        return values.simpleClaimsLimitPerClaimChunk();
    }

    public int simpleClaimsLimitPerClaimTotal() {
        return values.simpleClaimsLimitPerClaimTotal();
    }

    public boolean simpleClaimsBreedingRequiresClaim() {
        return values.simpleClaimsBreedingRequiresClaim();
    }

    /** The claim mod chosen in settings; {@link ClaimModChoice#AUTOMATIC} picks one at each check. */
    @Nonnull
    public ClaimModChoice claimMod() {
        return values.claimModChoice();
    }

    public boolean simpleClaimsProtectTamedFromNonMembers() {
        return values.simpleClaimsProtectTamedFromNonMembers();
    }

    public boolean blockOwnerDamage() {
        return values.blockOwnerDamage();
    }

    public boolean blockAllPlayerDamageIfOwned() {
        return values.blockAllPlayerDamageIfOwned();
    }

    /** True when owned companions ignore damage from every player except their owner. */
    public boolean blockNonOwnerPlayerDamage() {
        return values.blockNonOwnerPlayerDamage();
    }

    public boolean invulnerableIfOwned() {
        return values.invulnerableIfOwned();
    }

    /** How a companion held by a capture item changes owner. */
    @Nonnull
    public CaptureItemOwnershipMode captureItemOwnership() {
        return resolvedCaptureItemOwnership;
    }

    /** @deprecated retired; always false. Use {@link #captureItemOwnership()}. */
    @Deprecated
    public boolean captureClearsOwner() {
        return values.captureClearsOwner();
    }

    /** @deprecated retired; derived from {@link #captureItemOwnership()}. */
    @Deprecated
    public boolean spawnSetsOwner() {
        return values.spawnSetsOwner();
    }

    public boolean captureRequiresOwner() {
        return values.captureRequiresOwner();
    }

    /**
     * @deprecated retired; the capture item ownership mode alone decides who may release a
     * captured companion. True when {@link #captureItemOwnership()} is {@code OWNER_ONLY}.
     */
    @Deprecated
    public boolean spawnRequiresOwner() {
        return resolvedCaptureItemOwnership == CaptureItemOwnershipMode.OWNER_ONLY;
    }

    public boolean interactionRequiresOwner() {
        return values.interactionRequiresOwner();
    }

    public boolean linkingRequiresOwner() {
        return values.linkingRequiresOwner();
    }

    /** True when owners may share their animals with other players. Off keeps saved grants but gives no access. */
    public boolean sharingEnabled() {
        return values.sharingEnabled();
    }

    /** The highest level an owner may grant; grants above it count as this level. */
    @Nonnull
    public AccessLevel sharingHighestLevel() {
        return resolvedSharingHighestLevel;
    }

    public boolean needsEnabled() {
        return values.needsEnabled();
    }

    @Nonnull
    public String needsResourceMode() {
        return values.needsResourceMode();
    }

    @Nonnull
    public NeedsResourceMode needsResourceModeValue() {
        return resolvedNeedsResourceMode;
    }

    @Nonnull
    public String needsTickPolicyMode() {
        return values.needsTickPolicyMode();
    }

    public double needsOwnerOfflineGraceHours() {
        return values.needsOwnerOfflineGraceHours();
    }

    public double needsOwnerOfflineDecayMultiplier() {
        return values.needsOwnerOfflineDecayMultiplier();
    }

    /** Shared owner-offline policy used by needs, lifecycle, and cooldown progression. */
    @Nonnull
    public TwNeedsConfig.TickPolicySettings resolveAnimalProgressionPolicy() {
        return resolvedNeedsTickPolicy;
    }

    @Nonnull
    public String animalProgressionPolicyMode() {
        return values.animalProgressionPolicyMode();
    }

    public double animalProgressionOwnerOfflineGraceHours() {
        return values.animalProgressionOwnerOfflineGraceHours();
    }

    public double animalProgressionOwnerOfflineMultiplier() {
        return values.animalProgressionOwnerOfflineMultiplier();
    }

    @Nonnull
    public AnimalAgingMode animalAgingMode() {
        return resolvedAnimalAgingMode;
    }

    public boolean animalOldAgeDeathEnabled() {
        return values.animalOldAgeDeathEnabled();
    }

    public boolean needsDamageEnabled() {
        return values.needsDamageEnabled();
    }

    @Nonnull
    public String needsDamageModel() {
        return values.needsDamageModel();
    }

    @Nonnull
    public String needsDamageDualNeedRule() {
        return values.needsDamageDualNeedRule();
    }

    public double needsStarvationDamagePerMinute() {
        return values.needsStarvationDamagePerMinute();
    }

    public double needsDehydrationDamagePerMinute() {
        return values.needsDehydrationDamagePerMinute();
    }

    public boolean needsDamageLethal() {
        return values.needsDamageLethal();
    }

    @Nonnull
    public TwNeedsConfig.TickPolicySettings resolveNeedsTickPolicy(@Nullable TwNeedsConfig.TickPolicySettings ignoredBase) {
        return resolvedNeedsTickPolicy;
    }

    @Nonnull
    public TwNeedsConfig.DamageSettings resolveNeedsDamage(@Nullable TwNeedsConfig.DamageSettings ignoredBase) {
        return resolvedNeedsDamage;
    }

    public boolean happinessEnabled() {
        return values.happinessEnabled();
    }

    public boolean passiveBreedingEnabled() {
        return values.passiveBreedingEnabled();
    }

    public boolean breedingRequiresHappiness() {
        return values.breedingRequiresHappiness();
    }

    public boolean breedingHappinessRequirementEnabled() {
        return values.happinessEnabled() && values.breedingRequiresHappiness();
    }

    public boolean breedingGenderEnabled() {
        return values.breedingGenderEnabled();
    }

    public boolean breedingGenderEnabledForConfig(boolean configEnabled) {
        return configEnabled && values.breedingGenderEnabled();
    }

    public boolean traitsEnabled() {
        return values.traitsEnabled();
    }

    public boolean levelingEnabled() {
        return values.levelingEnabled();
    }

    public boolean talentsEnabled() {
        return values.talentsEnabled();
    }

    public boolean reviveSystemEnabled() {
        return values.reviveSystemEnabled();
    }

    public boolean recallTeleportingEnabled() {
        return values.recallTeleportingEnabled();
    }

    /** Maximum number of companion cards the linked command panel builds for one page. */
    public int commandPanelCardsPerPage() {
        return values.commandPanelCardsPerPage();
    }

    /** True when mounted-flight launches, flaps and boosts cost no Vigour on this server. */
    public boolean mountedFlightUnlimitedVigour() {
        return values.mountedFlightUnlimitedVigour();
    }

    public boolean telemetryEnabled() {
        return values.telemetryEnabled();
    }

    public boolean telemetryBreadcrumbsEnabled() {
        return values.telemetryBreadcrumbsEnabled();
    }

    public static int populationLimitPerPlayerOwnedTotal(int configLimit) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.populationLimitPerPlayerOwnedTotal() : configLimit;
    }

    public static int populationLimitPerPlayerDeployedTotal(int configLimit) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.populationLimitPerPlayerDeployedTotal() : configLimit;
    }

    @Nonnull
    public static TwGlobalConfig.PerPlayerLimitScope populationPerPlayerLimitScope(
            @Nullable TwGlobalConfig.PerPlayerLimitScope configScope) {
        TameworkRuntimeSettings settings = currentOrNull();
        if (settings != null) {
            return TwGlobalConfig.PerPlayerLimitScope.fromConfigValue(settings.populationPerPlayerLimitScope());
        }
        return configScope != null ? configScope : TwGlobalConfig.PerPlayerLimitScope.PER_WORLD;
    }

    public static boolean simpleClaimsEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.simpleClaimsEnabled() : configEnabled;
    }

    public static int simpleClaimsLimitPerClaimChunk(int configLimit) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.simpleClaimsLimitPerClaimChunk() : configLimit;
    }

    public static int simpleClaimsLimitPerClaimTotal(int configLimit) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.simpleClaimsLimitPerClaimTotal() : configLimit;
    }

    /**
     * The claim mod chosen in settings, or the asset's {@code SimpleClaims.Provider} value when no
     * settings are loaded. Missing and unknown values give {@link ClaimModChoice#AUTOMATIC}.
     */
    @Nonnull
    public static ClaimModChoice claimMod(@Nullable String configValue) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.claimMod() : ClaimModChoice.fromConfigValue(configValue);
    }

    public static boolean simpleClaimsBreedingRequiresClaim(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.simpleClaimsBreedingRequiresClaim() : configEnabled;
    }

    public static boolean simpleClaimsProtectTamedFromNonMembers(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.simpleClaimsProtectTamedFromNonMembers() : configEnabled;
    }

    public static boolean blockOwnerDamage(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.blockOwnerDamage() : configEnabled;
    }

    public static boolean blockAllPlayerDamageIfOwned(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.blockAllPlayerDamageIfOwned() : configEnabled;
    }

    public static boolean blockNonOwnerPlayerDamage(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.blockNonOwnerPlayerDamage() : configEnabled;
    }

    public static boolean invulnerableIfOwned(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.invulnerableIfOwned() : configEnabled;
    }

    public static boolean captureRequiresOwner(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.captureRequiresOwner() : configEnabled;
    }

    /** @deprecated retired; see {@link #spawnRequiresOwner()}. */
    @Deprecated
    public static boolean spawnRequiresOwner(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.spawnRequiresOwner() : configEnabled;
    }

    public static boolean interactionRequiresOwner(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.interactionRequiresOwner() : configEnabled;
    }

    public static boolean linkingRequiresOwner(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.linkingRequiresOwner() : configEnabled;
    }

    public static boolean reviveSystemEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.reviveSystemEnabled() : configEnabled;
    }

    public static boolean needsEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.needsEnabled() : configEnabled;
    }

    @Nonnull
    public static NeedsResourceMode needsResourceMode(@Nullable String configMode) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.needsResourceModeValue() : NeedsResourceMode.fromConfigValue(configMode);
    }

    public static boolean happinessEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.happinessEnabled() : configEnabled;
    }

    public static boolean traitsEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.traitsEnabled() : configEnabled;
    }

    public static boolean levelingEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.levelingEnabled() : configEnabled;
    }

    public static boolean talentsEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.talentsEnabled() : configEnabled;
    }

    public static boolean passiveBreedingEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.passiveBreedingEnabled() : configEnabled;
    }

    public static boolean breedingRequiresHappiness(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.breedingRequiresHappiness() : configEnabled;
    }

    public static boolean breedingHappinessRequirementEnabled(boolean configHappinessEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null
                ? settings.breedingHappinessRequirementEnabled()
                : configHappinessEnabled;
    }

    public static boolean breedingGenderEnabled(boolean configEnabled) {
        TameworkRuntimeSettings settings = currentOrNull();
        return settings != null ? settings.breedingGenderEnabledForConfig(configEnabled) : configEnabled;
    }

    public static double breedingHappinessThreshold(double configThreshold) {
        return breedingHappinessThreshold(configThreshold, true);
    }

    public static double breedingHappinessThreshold(double configThreshold, boolean configHappinessEnabled) {
        return breedingHappinessRequirementEnabled(configHappinessEnabled) ? configThreshold : 0.0;
    }
}
