package com.alechilles.alecstamework.settings;

import com.alechilles.alecstamework.api.access.AccessLevel;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Resolves optional JSON setting values into the non-null runtime settings contract.
 */
public final class TameworkSettingsResolver {
    private TameworkSettingsResolver() {
    }

    @Nonnull
    public static ResolvedTameworkSettings defaultSettings() {
        TameworkSettingsStore.GlobalOverrides defaults = TameworkSettingsStore.defaultGlobalOverrides();
        return resolve(defaults, defaults);
    }

    @Nonnull
    public static ResolvedTameworkSettings resolve(@Nullable TameworkSettingsStore.GlobalOverrides overrides) {
        return resolve(overrides, TameworkSettingsStore.defaultGlobalOverrides());
    }

    @Nonnull
    private static ResolvedTameworkSettings resolve(@Nullable TameworkSettingsStore.GlobalOverrides overrides,
                                                    @Nonnull TameworkSettingsStore.GlobalOverrides defaults) {
        TameworkSettingsStore.GlobalOverrides values = overrides == null ? defaults : overrides;
        return new ResolvedTameworkSettings(
                resolveNonNegativeInt(values.populationLimitPerPlayerOwnedTotal(), defaults.populationLimitPerPlayerOwnedTotal()),
                normalizeScope(resolveString(values.populationPerPlayerLimitScope(), defaults.populationPerPlayerLimitScope())),
                resolveBoolean(values.simpleClaimsEnabled(), defaults.simpleClaimsEnabled()),
                resolveNonNegativeInt(values.simpleClaimsLimitPerClaimChunk(), defaults.simpleClaimsLimitPerClaimChunk()),
                resolveNonNegativeInt(values.simpleClaimsLimitPerClaimTotal(), defaults.simpleClaimsLimitPerClaimTotal()),
                resolveBoolean(values.simpleClaimsBreedingRequiresClaim(), defaults.simpleClaimsBreedingRequiresClaim()),
                resolveBoolean(values.simpleClaimsProtectTamedFromNonMembers(), defaults.simpleClaimsProtectTamedFromNonMembers()),
                resolveBoolean(values.blockOwnerDamage(), defaults.blockOwnerDamage()),
                resolveBoolean(values.blockAllPlayerDamageIfOwned(), defaults.blockAllPlayerDamageIfOwned()),
                resolveBoolean(values.invulnerableIfOwned(), defaults.invulnerableIfOwned()),
                CaptureItemOwnershipMode.resolve(
                        values.captureItemOwnership(), values.captureClearsOwner(), values.spawnSetsOwner()
                ).toConfigValue(),
                resolveBoolean(values.captureRequiresOwner(), defaults.captureRequiresOwner()),
                resolveBoolean(values.spawnRequiresOwner(), defaults.spawnRequiresOwner()),
                resolveBoolean(values.interactionRequiresOwner(), defaults.interactionRequiresOwner()),
                resolveBoolean(values.linkingRequiresOwner(), defaults.linkingRequiresOwner()),
                resolveBoolean(values.needsEnabled(), defaults.needsEnabled()),
                NeedsResourceMode.fromConfigValue(resolveString(values.needsResourceMode(), defaults.needsResourceMode()))
                        .toConfigValue(),
                resolveString(values.needsTickPolicyMode(), defaults.needsTickPolicyMode()),
                resolveNonNegativeDouble(values.needsOwnerOfflineGraceHours(), defaults.needsOwnerOfflineGraceHours()),
                resolveNonNegativeDouble(values.needsOwnerOfflineDecayMultiplier(), defaults.needsOwnerOfflineDecayMultiplier()),
                resolveBoolean(values.needsDamageEnabled(), defaults.needsDamageEnabled()),
                resolveString(values.needsDamageModel(), defaults.needsDamageModel()),
                resolveString(values.needsDamageDualNeedRule(), defaults.needsDamageDualNeedRule()),
                resolveNonNegativeDouble(values.needsStarvationDamagePerMinute(), defaults.needsStarvationDamagePerMinute()),
                resolveNonNegativeDouble(values.needsDehydrationDamagePerMinute(), defaults.needsDehydrationDamagePerMinute()),
                resolveBoolean(values.needsDamageLethal(), defaults.needsDamageLethal()),
                resolveBoolean(values.happinessEnabled(), defaults.happinessEnabled()),
                resolveBoolean(values.passiveBreedingEnabled(), defaults.passiveBreedingEnabled()),
                resolveBoolean(values.breedingRequiresHappiness(), defaults.breedingRequiresHappiness()),
                resolveBoolean(values.breedingGenderEnabled(), defaults.breedingGenderEnabled()),
                resolveBoolean(values.traitsEnabled(), defaults.traitsEnabled()),
                resolveBoolean(values.levelingEnabled(), defaults.levelingEnabled()),
                resolveBoolean(values.talentsEnabled(), defaults.talentsEnabled()),
                resolveBoolean(values.reviveSystemEnabled(), defaults.reviveSystemEnabled()),
                resolveBoolean(values.recallTeleportingEnabled(), defaults.recallTeleportingEnabled()),
                resolveBoolean(values.telemetryEnabled(), defaults.telemetryEnabled()),
                resolveBoolean(values.telemetryBreadcrumbsEnabled(), defaults.telemetryBreadcrumbsEnabled()),
                AnimalAgingMode.fromConfigValue(
                        resolveString(values.animalAgingMode(), defaults.animalAgingMode())
                ).toConfigValue(),
                resolveBoolean(values.animalOldAgeDeathEnabled(), defaults.animalOldAgeDeathEnabled()),
                resolveCommandPanelCardsPerPage(
                        values.commandPanelCardsPerPage(), defaults.commandPanelCardsPerPage()
                ),
                resolveNonNegativeInt(values.populationLimitPerPlayerDeployedTotal(),
                        defaults.populationLimitPerPlayerDeployedTotal() != null
                                ? defaults.populationLimitPerPlayerDeployedTotal() : 0),
                resolveBoolean(values.mountedFlightUnlimitedVigour(),
                        Boolean.TRUE.equals(defaults.mountedFlightUnlimitedVigour())),
                resolveBoolean(values.blockNonOwnerPlayerDamage(),
                        Boolean.TRUE.equals(defaults.blockNonOwnerPlayerDamage())),
                resolveBoolean(values.sharingEnabled(), !Boolean.FALSE.equals(defaults.sharingEnabled())),
                resolveSharingHighestLevel(values.sharingHighestLevel()).name(),
                ClaimModChoice.fromConfigValue(values.claimMod()).toConfigValue()
        );
    }

    /**
     * The highest level an owner may grant, from its saved name in any letter case. A missing or
     * unknown name, and a level an owner cannot grant, give {@link AccessLevel#MANAGER}.
     */
    @Nonnull
    public static AccessLevel resolveSharingHighestLevel(@Nullable String value) {
        String name = trimToNull(value);
        if (name != null) {
            for (AccessLevel level : AccessLevel.values()) {
                if (level.isGrantable() && level.name().equalsIgnoreCase(name)) {
                    return level;
                }
            }
        }
        return AccessLevel.MANAGER;
    }

    @Nonnull
    private static String resolveString(@Nullable String value, @Nonnull String fallback) {
        String trimmed = trimToNull(value);
        return trimmed == null ? fallback : trimmed;
    }

    private static boolean resolveBoolean(@Nullable Boolean value, boolean fallback) {
        return value != null ? value : fallback;
    }

    private static int resolveNonNegativeInt(@Nullable Integer value, int fallback) {
        return Math.max(0, value != null ? value : fallback);
    }

    private static int resolveCommandPanelCardsPerPage(@Nullable Integer value, @Nullable Integer fallback) {
        int resolved = value != null ? value : fallback != null ? fallback : 50;
        return Math.max(1, Math.min(100, resolved));
    }

    private static double resolveNonNegativeDouble(@Nullable Double value, double fallback) {
        double resolved = value != null ? value : fallback;
        if (!Double.isFinite(resolved) || resolved < 0.0) {
            return fallback;
        }
        return resolved;
    }

    @Nonnull
    private static String normalizeScope(@Nullable String scope) {
        if (scope == null || scope.isBlank()) {
            return "PerWorld";
        }
        String normalized = scope.trim();
        if ("global".equalsIgnoreCase(normalized)) {
            return "Global";
        }
        return "PerWorld";
    }

    @Nullable
    private static String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isBlank() ? null : trimmed;
    }
}
