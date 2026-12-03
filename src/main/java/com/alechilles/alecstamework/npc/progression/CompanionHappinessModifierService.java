package com.alechilles.alecstamework.npc.progression;

import com.alechilles.alecstamework.api.HusbandryOutcomeKind;
import com.alechilles.alecstamework.api.HusbandryOutcomeModifiers;
import com.alechilles.alecstamework.api.internal.HusbandryOutcomeRuntime;
import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.alechilles.alecstamework.config.assets.TwHappinessConfig;
import com.alechilles.alecstamework.config.assets.TwNeedsConfig;
import com.alechilles.alecstamework.npc.components.TameworkNeedsComponent;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import org.joml.Vector3d;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Resolves active equilibrium happiness modifiers (need bands, population bands) for an NPC.
 */
public final class CompanionHappinessModifierService {
    private static final double PERCENT_EPSILON = 0.000001;
    private static final double MIN_DISPOSITION_MULTIPLIER = 0.01;

    private CompanionHappinessModifierService() {
    }

    public static void clearCache() {
        CompanionPopulationSpatialIndex.shared().invalidateAll();
    }

    @Nonnull
    public static ModifierSnapshot resolve(@Nullable Ref<EntityStore> npcRef,
                                           @Nullable Store<EntityStore> store,
                                           @Nullable TwHappinessConfig happinessConfig) {
        if (!HappinessConfigResolver.isRuntimeEnabled(happinessConfig)) {
            return new ModifierSnapshot(50.0, 50.0, List.of());
        }
        double baseSetpoint = happinessConfig.getEquilibrium().getBaseSetpoint();
        ArrayList<ModifierEntry> modifiers = new ArrayList<>();
        double offsetTotal = 0.0;
        double dispositionMultiplier = resolveDispositionMultiplier(npcRef, store, happinessConfig);
        HusbandryOutcomeModifiers careModifiers = HusbandryOutcomeRuntime.resolve(
                HusbandryOutcomeKind.HAPPINESS_CARE, npcRef, store, (String) null, null);
        offsetTotal += addCareBonus("flat_care", "Caretaking", true,
                careModifiers.happinessFlatBonus(), modifiers);

        TameworkNeedsComponent needs = resolveNeedsComponent(npcRef, store);
        TwNeedsConfig needsConfig = NeedsConfigResolver.resolveConfig(npcRef, store, needs);
        offsetTotal += resolveNeedsModifiers(needs, needsConfig, happinessConfig,
                NeedsConfigResolver.isRuntimeEnabled(needsConfig), dispositionMultiplier, careModifiers, modifiers);
        BandResolution population = resolvePopulationOffset(npcRef, store, happinessConfig, dispositionMultiplier, modifiers);
        offsetTotal += population.offset();
        offsetTotal += addCareBonus("population_care", "Husbandry Care: Population", population.careBonus(),
                careModifiers.happinessPopulationBonus(), modifiers);

        double ownerNearbyOffset = happinessConfig.getModifiers().getOwnerNearbyOffset();
        if (Math.abs(ownerNearbyOffset) > PERCENT_EPSILON) {
            double adjustedOwnerNearbyOffset = applyDispositionToOffset(ownerNearbyOffset, dispositionMultiplier);
            if (Math.abs(adjustedOwnerNearbyOffset) > PERCENT_EPSILON) {
                modifiers.add(new ModifierEntry("owner_nearby", "Owner Nearby", adjustedOwnerNearbyOffset));
                offsetTotal += adjustedOwnerNearbyOffset;
            }
        }

        if (happinessConfig.getDisposition().getMode() == TwHappinessConfig.DispositionMode.FLAT) {
            double dispositionOffset = resolveFlatDispositionOffset(npcRef, store, happinessConfig.getDisposition());
            modifiers.add(new ModifierEntry("disposition", "Attitude", dispositionOffset));
            offsetTotal += dispositionOffset;
        }

        double talentBonus = CompanionTalentService.resolvePurchasedEffectAmount(
                npcRef, store, "HappinessFlatBonus");
        if (Double.isFinite(talentBonus) && Math.abs(talentBonus) > PERCENT_EPSILON) {
            modifiers.add(new ModifierEntry("talents", "Talents", talentBonus));
            offsetTotal += talentBonus;
        }

        double target = baseSetpoint + offsetTotal;
        return new ModifierSnapshot(baseSetpoint, target, List.copyOf(modifiers));
    }

    // Disabled needs count as satisfied without modifying stored hunger or thirst.
    static double resolveNeedsModifiers(@Nullable TameworkNeedsComponent needs,
                                        @Nullable TwNeedsConfig needsConfig,
                                        @Nonnull TwHappinessConfig happinessConfig,
                                        boolean needsEnabled,
                                        double dispositionMultiplier,
                                        @Nonnull HusbandryOutcomeModifiers careModifiers,
                                        @Nonnull List<ModifierEntry> modifiers) {
        double offsetTotal = 0.0;
        if (needsConfig != null && (!needsEnabled || needs != null)) {
            BandResolution hunger = resolveNeedOffset(
                    "hunger",
                    needsEnabled ? "Hunger" : "Hunger (needs disabled)",
                    happinessConfig.getModifiers().getHunger(),
                    needsEnabled ? needs.getHunger() : needsConfig.getValues().getHungerMax(),
                    needsConfig.getValues().getHungerMin(),
                    needsConfig.getValues().getHungerMax(),
                    dispositionMultiplier,
                    modifiers
            );
            offsetTotal += hunger.offset();
            offsetTotal += addCareBonus("hunger_care", "Husbandry Care: Hunger", hunger.careBonus(),
                    careModifiers.happinessHungerBonus(), modifiers);
            BandResolution thirst = resolveNeedOffset(
                    "thirst",
                    needsEnabled ? "Thirst" : "Thirst (needs disabled)",
                    happinessConfig.getModifiers().getThirst(),
                    needsEnabled ? needs.getThirst() : needsConfig.getValues().getThirstMax(),
                    needsConfig.getValues().getThirstMin(),
                    needsConfig.getValues().getThirstMax(),
                    dispositionMultiplier,
                    modifiers
            );
            offsetTotal += thirst.offset();
            offsetTotal += addCareBonus("thirst_care", "Husbandry Care: Thirst", thirst.careBonus(),
                    careModifiers.happinessThirstBonus(), modifiers);
        }
        return offsetTotal;
    }

    @Nullable
    private static TameworkNeedsComponent resolveNeedsComponent(@Nullable Ref<EntityStore> npcRef,
                                                                @Nullable Store<EntityStore> store) {
        if (npcRef == null || store == null || !npcRef.isValid()) {
            return null;
        }
        ComponentType<EntityStore, TameworkNeedsComponent> needsType = TameworkNeedsComponent.getComponentType();
        if (needsType == null) {
            return null;
        }
        return store.getComponent(npcRef, needsType);
    }

    private static BandResolution resolvePopulationOffset(@Nullable Ref<EntityStore> npcRef,
                                                          @Nullable Store<EntityStore> store,
                                                          @Nonnull TwHappinessConfig happinessConfig,
                                                          double dispositionMultiplier,
                                                          @Nonnull List<ModifierEntry> outModifiers) {
        if (npcRef == null || store == null || !npcRef.isValid()) {
            return BandResolution.none();
        }
        TwHappinessConfig.PopulationModifierSettings settings = happinessConfig.getModifiers().getPopulation();
        if (!settings.isEnabled()) {
            return BandResolution.none();
        }
        double radius = settings.getRadius();
        if (radius <= 0.0) {
            return BandResolution.none();
        }
        TwHappinessConfig.PopulationBandSettings[] bands = settings.getBands();
        if (bands.length == 0) {
            return BandResolution.none();
        }
        ComponentType<EntityStore, NPCComponent> npcType = NPCComponent.getComponentType();
        ComponentType<EntityStore, TransformComponent> transformType = TransformComponent.getComponentType();
        if (npcType == null || transformType == null) {
            return BandResolution.none();
        }
        NPCComponent sourceNpc = store.getComponent(npcRef, npcType);
        TransformComponent sourceTransform = store.getComponent(npcRef, transformType);
        if (sourceNpc == null || sourceTransform == null) {
            return BandResolution.none();
        }
        String sourceRoleId = resolveRoleId(sourceNpc);
        if (sourceRoleId == null || sourceRoleId.isBlank()) {
            return BandResolution.none();
        }
        TwBreedingConfig breedingConfig = TwBreedingConfig.resolveForRole(sourceRoleId);
        String sourceTypeKey = resolvePopulationTypeKey(sourceRoleId, breedingConfig);
        if (sourceTypeKey == null || sourceTypeKey.isBlank()) {
            return BandResolution.none();
        }
        UUIDComponent sourceUuidComponent = store.getComponent(npcRef, UUIDComponent.getComponentType());
        int nearbyCount = resolveNearbyPopulationCount(
                store,
                sourceUuidComponent != null ? sourceUuidComponent.getUuid() : null,
                sourceTransform.getPosition(),
                radius,
                sourceTypeKey,
                breedingConfig
        );
        TwHappinessConfig.PopulationBandSettings band = findPopulationBand(settings, nearbyCount);
        if (band == null) {
            return BandResolution.none();
        }
        double offset = band.getOffset();
        if (!Double.isFinite(offset) || Math.abs(offset) <= PERCENT_EPSILON) {
            return new BandResolution(0.0, band.hasCareBonus());
        }
        double adjustedOffset = applyDispositionToOffset(offset, dispositionMultiplier);
        if (Math.abs(adjustedOffset) <= PERCENT_EPSILON) {
            return new BandResolution(0.0, band.hasCareBonus());
        }
        String suffix = band.getLabel();
        if (suffix == null || suffix.isBlank()) {
            suffix = band.getId();
        }
        if (suffix == null || suffix.isBlank()) {
            suffix = "Band";
        }
        String entryId = "population_" + normalizeToken(suffix);
        String entryLabel = "Population: " + suffix;
        outModifiers.add(new ModifierEntry(entryId, entryLabel, adjustedOffset));
        return new BandResolution(adjustedOffset, band.hasCareBonus());
    }

    private static int resolveNearbyPopulationCount(@Nonnull Store<EntityStore> store,
                                                    @Nullable UUID sourceUuid,
                                                    @Nonnull Vector3d sourcePosition,
                                                    double radius,
                                                    @Nonnull String sourceTypeKey,
                                                    @Nullable TwBreedingConfig breedingConfig) {
        return CompanionPopulationSpatialIndex.shared().countNearby(
                store,
                sourceUuid,
                sourcePosition,
                radius,
                sourceTypeKey,
                breedingConfig
        );
    }

    private static BandResolution resolveNeedOffset(@Nonnull String idPrefix,
                                                    @Nonnull String labelPrefix,
                                                    @Nonnull TwHappinessConfig.NeedModifierSettings modifierSettings,
                                                    double currentValue,
                                                    double minValue,
                                                    double maxValue,
                                                    double dispositionMultiplier,
                                                    @Nonnull List<ModifierEntry> outModifiers) {
        if (!modifierSettings.isEnabled()) {
            return BandResolution.none();
        }
        if (!Double.isFinite(currentValue) || !Double.isFinite(minValue) || !Double.isFinite(maxValue)) {
            return BandResolution.none();
        }
        double span = maxValue - minValue;
        if (span <= 0.0) {
            return BandResolution.none();
        }
        double percent = clamp(((currentValue - minValue) / span) * 100.0, 0.0, 100.0);
        TwHappinessConfig.NeedBandSettings band = findBand(modifierSettings, percent);
        if (band == null) {
            return BandResolution.none();
        }
        double offset = band.getOffset();
        if (!Double.isFinite(offset) || Math.abs(offset) <= PERCENT_EPSILON) {
            return new BandResolution(0.0, band.hasCareBonus());
        }
        double adjustedOffset = applyDispositionToOffset(offset, dispositionMultiplier);
        if (Math.abs(adjustedOffset) <= PERCENT_EPSILON) {
            return new BandResolution(0.0, band.hasCareBonus());
        }
        String suffix = band.getLabel();
        if (suffix == null || suffix.isBlank()) {
            suffix = band.getId();
        }
        if (suffix == null || suffix.isBlank()) {
            suffix = "Band";
        }
        String entryId = idPrefix + "_" + normalizeToken(suffix);
        String entryLabel = labelPrefix + ": " + suffix;
        outModifiers.add(new ModifierEntry(entryId, entryLabel, adjustedOffset));
        return new BandResolution(adjustedOffset, band.hasCareBonus());
    }

    static double resolveDispositionMultiplier(@Nullable Ref<EntityStore> npcRef,
                                               @Nullable Store<EntityStore> store,
                                               @Nonnull TwHappinessConfig happinessConfig) {
        if (happinessConfig.getDisposition().getMode() == TwHappinessConfig.DispositionMode.FLAT) {
            return 1.0;
        }
        double traitMultiplier = CompanionProgressionModifierService.resolveMultiplier(
                npcRef,
                store,
                "HappinessGainMultiplier",
                1.0
        );
        HusbandryOutcomeModifiers husbandryModifiers = HusbandryOutcomeRuntime.resolve(
                HusbandryOutcomeKind.HAPPINESS_DISPOSITION,
                npcRef,
                store,
                (String) null,
                null
        );
        double multiplier = traitMultiplier * husbandryModifiers.happinessDispositionMultiplier();
        return sanitizeDispositionMultiplier(multiplier);
    }

    public static double resolveFlatDispositionOffset(@Nullable Ref<EntityStore> npcRef,
                                                      @Nullable Store<EntityStore> store,
                                                      @Nonnull TwHappinessConfig.DispositionSettings settings) {
        double traitScore = TraitModifierService.resolveMultiplier(npcRef, store, "HappinessGainMultiplier", 1.0);
        return resolveFlatDispositionOffset(traitScore, settings);
    }

    public static double resolveFlatDispositionOffset(double traitScore,
                                                      @Nonnull TwHappinessConfig.DispositionSettings settings) {
        if (!Double.isFinite(traitScore)) {
            traitScore = settings.getTraitNeutral();
        }
        double traitMin = settings.getTraitMin();
        double neutral = settings.getTraitNeutral();
        double traitMax = settings.getTraitMax();
        if (traitScore <= traitMin) {
            return settings.getMinOffset();
        }
        if (traitScore >= traitMax) {
            return settings.getMaxOffset();
        }
        if (traitScore <= neutral) {
            return interpolate(traitScore, traitMin, neutral, settings.getMinOffset(), 0.0);
        }
        return interpolate(traitScore, neutral, traitMax, 0.0, settings.getMaxOffset());
    }

    private static double interpolate(double value, double min, double max, double minValue, double maxValue) {
        if (max <= min) {
            return minValue;
        }
        return minValue + (value - min) / (max - min) * (maxValue - minValue);
    }

    private static double addCareBonus(@Nonnull String id,
                                       @Nonnull String label,
                                       boolean eligible,
                                       double bonus,
                                       @Nonnull List<ModifierEntry> outModifiers) {
        if (!eligible || !Double.isFinite(bonus) || Math.abs(bonus) <= PERCENT_EPSILON) {
            return 0.0;
        }
        outModifiers.add(new ModifierEntry(id, label, bonus));
        return bonus;
    }

    static double applyDispositionToOffset(double offset, double dispositionMultiplier) {
        if (!Double.isFinite(offset) || Math.abs(offset) <= PERCENT_EPSILON) {
            return 0.0;
        }
        double sanitizedMultiplier = sanitizeDispositionMultiplier(dispositionMultiplier);
        if (offset > 0.0) {
            return offset * sanitizedMultiplier;
        }
        return offset / sanitizedMultiplier;
    }

    private static double sanitizeDispositionMultiplier(double multiplier) {
        if (!Double.isFinite(multiplier) || multiplier <= 0.0) {
            return 1.0;
        }
        return Math.max(MIN_DISPOSITION_MULTIPLIER, multiplier);
    }

    @Nullable
    private static TwHappinessConfig.NeedBandSettings findBand(@Nonnull TwHappinessConfig.NeedModifierSettings settings,
                                                               double percent) {
        TwHappinessConfig.NeedBandSettings[] bands = settings.getBands();
        for (TwHappinessConfig.NeedBandSettings band : bands) {
            if (band == null) {
                continue;
            }
            if (matchesBand(percent, band)) {
                return band;
            }
        }
        return null;
    }

    @Nullable
    private static TwHappinessConfig.PopulationBandSettings findPopulationBand(@Nonnull TwHappinessConfig.PopulationModifierSettings settings,
                                                                               int nearbyCount) {
        TwHappinessConfig.PopulationBandSettings[] bands = settings.getBands();
        for (TwHappinessConfig.PopulationBandSettings band : bands) {
            if (band == null) {
                continue;
            }
            if (matchesPopulationBand(nearbyCount, band)) {
                return band;
            }
        }
        return null;
    }

    private static boolean matchesPopulationBand(int nearbyCount, @Nonnull TwHappinessConfig.PopulationBandSettings band) {
        int min = band.getMinCount();
        int max = band.getMaxCount();
        if (nearbyCount < min) {
            return false;
        }
        if (max < 0) {
            return true;
        }
        return nearbyCount <= max;
    }

    @Nullable
    private static String resolvePopulationTypeKey(@Nullable String roleId, @Nullable TwBreedingConfig breedingConfig) {
        return CompanionPopulationSpatialIndex.resolvePopulationTypeKey(roleId, breedingConfig);
    }

    @Nullable
    private static String resolveRoleId(@Nullable NPCComponent npc) {
        if (npc == null) {
            return null;
        }
        int roleIndex = npc.getRoleIndex();
        if (roleIndex >= 0) {
            NPCPlugin plugin = NPCPlugin.get();
            if (plugin != null) {
                String resolved = plugin.getName(roleIndex);
                if (resolved != null && !resolved.isBlank()) {
                    return resolved;
                }
            }
        }
        String roleName = npc.getRoleName();
        if (roleName != null && !roleName.isBlank()) {
            return roleName;
        }
        return null;
    }

    private static boolean matchesBand(double percent, @Nonnull TwHappinessConfig.NeedBandSettings band) {
        double min = band.getMinPercent();
        double max = band.getMaxPercent();
        if (max < min) {
            double swap = min;
            min = max;
            max = swap;
        }
        boolean upperInclusive = Math.abs(max - 100.0) <= PERCENT_EPSILON;
        if (percent < min) {
            return false;
        }
        if (upperInclusive) {
            return percent <= max;
        }
        return percent < max;
    }

    @Nonnull
    private static String normalizeToken(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        String normalized = value.trim().toLowerCase();
        StringBuilder builder = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                builder.append(c);
            } else if (c == ' ' || c == '-' || c == '_') {
                builder.append('_');
            }
        }
        if (builder.length() == 0) {
            return "unknown";
        }
        return builder.toString();
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    /**
     * One active equilibrium modifier contribution.
     */
    public record ModifierEntry(String id, String label, double value) {
    }

    /**
     * Effective base/target snapshot used by happiness updates and UI presentation.
     */
    public record ModifierSnapshot(double baseSetpoint, double target, List<ModifierEntry> modifiers) {
    }

    private record BandResolution(double offset, boolean careBonus) {
        private static BandResolution none() {
            return new BandResolution(0.0, false);
        }
    }

}
