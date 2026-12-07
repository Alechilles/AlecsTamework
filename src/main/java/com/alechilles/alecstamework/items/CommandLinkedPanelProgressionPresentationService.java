package com.alechilles.alecstamework.items;

import com.alechilles.alecstamework.config.assets.TwTraitConfig;
import com.alechilles.alecstamework.api.ProgressionView;
import com.alechilles.alecstamework.config.assets.TwHappinessConfig;
import com.alechilles.alecstamework.localization.LocalizedText;
import com.alechilles.alecstamework.npc.components.TameworkTraitsComponent;
import com.alechilles.alecstamework.npc.progression.CompanionLevelingService;
import com.alechilles.alecstamework.npc.progression.CompanionTalentService;
import com.alechilles.alecstamework.npc.progression.CompanionProgressionModifierBreakdownService;
import com.alechilles.alecstamework.npc.progression.CompanionRoleIdResolver;
import com.alechilles.alecstamework.npc.progression.CompanionHappinessModifierService;
import com.alechilles.alecstamework.npc.progression.TraitPresentationViewMapper;
import com.alechilles.alecstamework.ui.LinkedNpcEntry;
import com.alechilles.alecstamework.ui.LinkedNpcTraitIndicator;
import com.alechilles.alecstamework.ui.TraitDescriptionFormatter;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.movement.controllers.MotionController;
import com.hypixel.hytale.server.npc.role.Role;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Builds linked-panel view details for companion progression, talents, traits, and stat modifiers.
 */
final class CommandLinkedPanelProgressionPresentationService {
    private static final int MAX_TRAIT_INDICATORS = 4;
    private static final double EPSILON = 0.000001;
    private static final String HEALTH_EFFECT_KEY = "MaxHealthMultiplier";
    private static final String SPEED_EFFECT_KEY = "MoveSpeedMultiplier";

    LinkedNpcEntry.FutureStat buildLevelFutureStat(@Nonnull CompanionLevelingService.LevelingSnapshot snapshot,
                                                   @Nullable String language,
                                                   @Nullable String modifierTooltip) {
        if (snapshot.atMaxLevel()) {
            return new LinkedNpcEntry.FutureStat(
                    LocalizedText.format(language, "tamework.ui.talents.levelSummary.max", snapshot.level()),
                    1,
                    1,
                    LocalizedText.format(language, "tamework.ui.roster.progression.max", snapshot.level(), snapshot.maxLevel()),
                    modifierTooltip
            );
        }
        int current = Math.max(0, (int) Math.round(snapshot.currentXp()));
        int max = Math.max(1, (int) Math.round(snapshot.nextLevelDeltaXp()));
        return new LinkedNpcEntry.FutureStat(
                LocalizedText.format(language, "tamework.ui.roster.progression.level", snapshot.level()),
                current,
                max,
                LocalizedText.format(language, "tamework.ui.roster.progression.xp", snapshot.level(), snapshot.maxLevel(), current, max),
                modifierTooltip
        );
    }

    LinkedNpcEntry.FutureStat buildTalentPointFutureStat(int availablePoints,
                                                         int totalEarnedPoints,
                                                         @Nullable String language) {
        String label = LocalizedText.resolve(language, "tamework.ui.linkedPanel.futureStat.talentPoints");
        return new LinkedNpcEntry.FutureStat(label, Math.max(0, availablePoints), Math.max(1, totalEarnedPoints));
    }

    @Nullable
    String buildModifierTooltip(@Nullable Ref<EntityStore> npcRef,
                                @Nullable Store<EntityStore> store,
                                @Nullable NPCComponent npc) {
        return buildModifierTooltip(npcRef, store, npc, null);
    }

    @Nullable
    String buildModifierTooltip(@Nullable Ref<EntityStore> npcRef,
                                @Nullable Store<EntityStore> store,
                                @Nullable NPCComponent npc,
                                @Nullable String language) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        List<CompanionProgressionModifierBreakdownService.ModifierBreakdown> breakdowns =
                CompanionProgressionModifierBreakdownService.resolveBreakdowns(
                        npcRef,
                        store,
                        CompanionRoleIdResolver.resolveRoleId(npcRef, store)
                );
        TwHappinessConfig happiness = TwHappinessConfig.resolveForRole(
                CompanionRoleIdResolver.resolveRoleId(npcRef, store));
        Double attitude = happiness != null
                && happiness.getDisposition().getMode() == TwHappinessConfig.DispositionMode.FLAT
                ? CompanionHappinessModifierService.resolveFlatDispositionOffset(
                        npcRef, store, happiness.getDisposition()) : null;
        return buildModifierTooltip(
                breakdowns,
                resolveBaseHealth(npc),
                resolveBaseSpeed(npc),
                language,
                attitude,
                CompanionTalentService.resolvePurchasedEffectAmount(npcRef, store, "HappinessFlatBonus")
        );
    }

    @Nullable
    static String buildModifierTooltip(
            @Nonnull List<CompanionProgressionModifierBreakdownService.ModifierBreakdown> breakdowns,
            double baseHealth,
            double baseSpeed) {
        return buildModifierTooltip(breakdowns, baseHealth, baseSpeed, null);
    }

    @Nullable
    static String buildModifierTooltip(
            @Nonnull List<CompanionProgressionModifierBreakdownService.ModifierBreakdown> breakdowns,
            double baseHealth,
            double baseSpeed,
            @Nullable String language) {
        return buildModifierTooltip(breakdowns, baseHealth, baseSpeed, language, null, 0.0);
    }

    @Nullable
    static String buildModifierTooltip(
            List<CompanionProgressionModifierBreakdownService.ModifierBreakdown> breakdowns,
            double baseHealth, double baseSpeed, @Nullable String language,
            @Nullable Double attitude, double happinessTalents) {
        ArrayList<String> lines = new ArrayList<>(breakdowns.size() + 1);
        lines.add(LocalizedText.resolve(language, "tamework.ui.linkedPanel.progression.modifiersBreakdown"));
        for (CompanionProgressionModifierBreakdownService.ModifierBreakdown breakdown : breakdowns) {
            if (breakdown == null) {
                continue;
            }
            if ("HappinessFlatBonus".equalsIgnoreCase(breakdown.effectKey())
                    || (attitude != null && "HappinessGainMultiplier".equalsIgnoreCase(breakdown.effectKey()))) {
                continue;
            }
            lines.add(formatModifierLine(breakdown, baseHealth, baseSpeed, language));
        }
        if (attitude != null || Math.abs(happinessTalents) > EPSILON) {
            double traitBonus = attitude == null ? 0.0 : attitude;
            lines.add(LocalizedText.format(
                    language,
                    "tamework.ui.linkedPanel.progression.happinessBreakdown",
                    formatSignedWhole(traitBonus + happinessTalents),
                    formatSignedWhole(happinessTalents),
                    formatSignedWhole(traitBonus)
            ));
        }
        return lines.size() == 1 ? null : String.join("\n", lines);
    }

    LinkedNpcTraitIndicator[] readLoadedTraitIndicators(Ref<EntityStore> npcRef,
                                                        Store<EntityStore> store) {
        return readLoadedTraitIndicators(npcRef, store, null);
    }

    LinkedNpcTraitIndicator[] readLoadedTraitIndicators(Ref<EntityStore> npcRef,
                                                        Store<EntityStore> store,
                                                        @Nullable String language) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return LinkedNpcTraitIndicator.EMPTY;
        }
        return readLoadedTraitPresentation(
                npcRef,
                store,
                null,
                language
        ).indicators();
    }

    /** Reads immutable trait values during the existing world-thread card pass. */
    @Nullable
    ProgressionView.TraitsView readLoadedTraitValues(Ref<EntityStore> npcRef,
                                                      Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        return readLoadedTraitPresentation(
                npcRef,
                store,
                null,
                null
        ).traitValues();
    }

    /**
     * Captures loaded trait state once for a card, then derives both its visual indicators and API view.
     * The caller must stay on the current world thread while this reads the component.
     */
    @Nonnull
    LoadedTraitPresentation readLoadedTraitPresentation(@Nullable Ref<EntityStore> npcRef,
                                                        @Nullable Store<EntityStore> store,
                                                        @Nullable String resolvedRoleId,
                                                        @Nullable String language) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return LoadedTraitPresentation.EMPTY;
        }
        TameworkTraitsComponent traits = safeGetComponent(
                store,
                npcRef,
                TameworkTraitsComponent.getComponentType()
        );
        if (traits == null) {
            return LoadedTraitPresentation.EMPTY;
        }
        String roleId = resolvedRoleId != null && !resolvedRoleId.isBlank()
                ? resolvedRoleId
                : CompanionRoleIdResolver.resolveRoleId(npcRef, store);
        TwTraitConfig traitConfig = resolveTraitConfig(traits, roleId);
        TwHappinessConfig happinessConfig = TwHappinessConfig.resolveForRole(roleId);
        return buildLoadedTraitPresentation(traits, traitConfig, happinessConfig, language);
    }

    @Nonnull
    LoadedTraitPresentation buildLoadedTraitPresentation(@Nullable TameworkTraitsComponent traits,
                                                         @Nullable TwTraitConfig traitConfig,
                                                         @Nullable TwHappinessConfig happinessConfig,
                                                         @Nullable String language) {
        if (traits == null) {
            return LoadedTraitPresentation.EMPTY;
        }
        CapturedTraitValues values = captureTraitValues(traits);
        ProgressionView.TraitsView traitValues = TraitPresentationViewMapper.map(
                values.configId(),
                values.rollSeed(),
                values.apiValues(),
                traitConfig
        );
        LinkedNpcTraitIndicator[] indicators = traitConfig == null
                ? LinkedNpcTraitIndicator.EMPTY
                : buildTraitIndicators(traitConfig, values.indicatorValues(), happinessConfig, language);
        return new LoadedTraitPresentation(indicators, traitValues);
    }

    /** Uses the same trait icons and tooltips for immutable saved values and live values. */
    LinkedNpcTraitIndicator[] buildSavedTraitIndicators(TwTraitConfig config,
            Map<String, Double> rolledValues, String roleId, String language) {
        return buildTraitIndicators(config, rolledValues, TwHappinessConfig.resolveForRole(roleId), language);
    }

    private LinkedNpcTraitIndicator[] buildTraitIndicators(@Nullable TwTraitConfig config,
                                                           @Nonnull Map<String, Double> rolledValues,
                                                           @Nullable TwHappinessConfig happinessConfig,
                                                           @Nullable String language) {
        if (config == null || rolledValues.isEmpty()) {
            return LinkedNpcTraitIndicator.EMPTY;
        }
        ArrayList<LinkedNpcTraitIndicator> indicators = new ArrayList<>(MAX_TRAIT_INDICATORS);
        boolean flatDisposition = happinessConfig != null
                && happinessConfig.getDisposition().getMode() == TwHappinessConfig.DispositionMode.FLAT;
        for (TwTraitConfig.TraitDefinition definition : config.getTraits()) {
            if (definition == null) {
                continue;
            }
            String traitId = normalize(definition.getId());
            if (traitId == null) {
                continue;
            }
            Double value = rolledValues.get(traitId);
            if (value == null || !Double.isFinite(value)) {
                continue;
            }
            double min = Math.min(definition.getBreedingMin(), definition.getBreedingMax());
            double max = Math.max(definition.getBreedingMin(), definition.getBreedingMax());
            double defaultValue = clamp(definition.getDefaultValue(), min, max);
            boolean belowDefault = value < defaultValue;
            double fillRatio = belowDefault
                    ? ratioToLowerBound(value, min, defaultValue)
                    : ratioToUpperBound(value, defaultValue, max);
            String label = resolveLabel(definition, language);
            Double flatOffset = flatDisposition && "HappinessGainMultiplier".equalsIgnoreCase(definition.getEffectKey())
                    ? CompanionHappinessModifierService.resolveFlatDispositionOffset(value, happinessConfig.getDisposition())
                    : null;
            String traitTooltip = TraitDescriptionFormatter.append(label, definition, value, flatOffset, language);
            if (traitTooltip.equals(label)) {
                traitTooltip = buildTraitTooltip(language, label, value, min, defaultValue, max, flatOffset);
            }
            indicators.add(new LinkedNpcTraitIndicator(
                    resolveIconGlyph(label),
                    resolveIconTexturePath(definition),
                    label,
                    traitTooltip,
                    fillRatio,
                    !belowDefault,
                    definition.getMutationPreference() == TwTraitConfig.MutationPreference.LOWER
                            ? value > defaultValue : belowDefault
            ));
            if (indicators.size() >= MAX_TRAIT_INDICATORS) {
                break;
            }
        }
        return indicators.isEmpty()
                ? LinkedNpcTraitIndicator.EMPTY
                : indicators.toArray(new LinkedNpcTraitIndicator[0]);
    }

    private static String formatModifierLine(
            CompanionProgressionModifierBreakdownService.ModifierBreakdown breakdown,
            double baseHealth,
            double baseSpeed,
            @Nullable String language) {
        String absolute = formatAbsoluteBonus(
                breakdown.effectKey(),
                breakdown.totalMultiplier(),
                baseHealth,
                baseSpeed,
                language
        );
        return labelForEffectKey(breakdown.effectKey(), language)
                + ": "
                + formatSignedPercent(breakdown.totalMultiplier())
                + absolute
                + " - ["
                + formatSignedPercent(breakdown.levelMultiplier())
                + " / "
                + formatSignedPercent(breakdown.talentMultiplier())
                + " / "
                + formatSignedPercent(breakdown.traitMultiplier())
                + "]";
    }

    private static String formatAbsoluteBonus(
            String effectKey,
            double totalMultiplier,
            double baseHealth,
            double baseSpeed,
            @Nullable String language
    ) {
        if (HEALTH_EFFECT_KEY.equalsIgnoreCase(effectKey)) {
            double bonus = baseHealth * (totalMultiplier - 1.0);
            if (Double.isFinite(bonus) && Math.abs(bonus) > EPSILON) {
                return " (" + LocalizedText.format(
                        language,
                        "tamework.ui.linkedPanel.progression.healthBonus",
                        formatWholeDelta(bonus)
                ) + ")";
            }
        }
        if (SPEED_EFFECT_KEY.equalsIgnoreCase(effectKey)) {
            double bonus = baseSpeed * (totalMultiplier - 1.0);
            if (Double.isFinite(bonus) && Math.abs(bonus) > EPSILON) {
                return " (" + LocalizedText.format(
                        language,
                        "tamework.ui.linkedPanel.progression.speedBonus",
                        formatDecimalDelta(bonus)
                ) + ")";
            }
        }
        return "";
    }

    private static String formatSignedPercent(double multiplier) {
        double percent = (multiplier - 1.0) * 100.0;
        if (!Double.isFinite(percent)) {
            percent = 0.0;
        }
        int rounded = (int) Math.round(percent);
        return String.format(Locale.ROOT, "%+d%%", rounded);
    }

    private static String labelForEffectKey(String effectKey, @Nullable String language) {
        String normalizedKey = effectKey == null ? "" : effectKey.trim();
        if (!normalizedKey.isBlank()) {
            String languageKey = "tamework.ui.linkedPanel.progression.effect." + normalizedKey;
            String localized = LocalizedText.resolve(language, languageKey);
            if (!localized.equals(languageKey)) {
                return localized;
            }
        }
        return LocalizedText.format(
                language,
                "tamework.ui.linkedPanel.progression.effect.unknown",
                humanizeEffectKey(effectKey)
        );
    }

    private static String humanizeEffectKey(String effectKey) {
        if (effectKey == null || effectKey.isBlank()) {
            return "";
        }
        String trimmed = effectKey.trim();
        if (trimmed.endsWith("Multiplier")) {
            trimmed = trimmed.substring(0, trimmed.length() - "Multiplier".length());
        }
        StringBuilder out = new StringBuilder();
        char previous = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if ((c == '_' || c == '-' || c == ':') && !out.isEmpty()) {
                out.append(' ');
                previous = ' ';
                continue;
            }
            if (i > 0 && Character.isUpperCase(c) && Character.isLowerCase(previous)) {
                out.append(' ');
            }
            out.append(c);
            previous = c;
        }
        return out.toString().trim();
    }

    private static String formatWholeDelta(double value) {
        long rounded = Math.round(value);
        return rounded > 0L
                ? Long.toString(rounded)
                : String.format(Locale.ROOT, "%d", rounded);
    }

    private static String formatSignedWhole(double value) {
        return String.format(Locale.ROOT, "%+d", Math.round(value));
    }

    private static String formatDecimalDelta(double value) {
        String formatted = String.format(Locale.ROOT, "%.1f", value);
        return formatted.startsWith("-") ? formatted : formatted;
    }

    private static double resolveBaseHealth(@Nullable NPCComponent npc) {
        Role role = npc != null ? npc.getRole() : null;
        int initialMaxHealth = role != null ? role.getInitialMaxHealth() : 0;
        return initialMaxHealth > 0 ? initialMaxHealth : 0.0;
    }

    private static double resolveBaseSpeed(@Nullable NPCComponent npc) {
        Role role = npc != null ? npc.getRole() : null;
        MotionController motionController = role != null ? role.getActiveMotionController() : null;
        if (motionController == null) {
            return 0.0;
        }
        double maximumSpeed = motionController.getMaximumSpeed();
        return Double.isFinite(maximumSpeed) && maximumSpeed > 0.0 ? maximumSpeed : 0.0;
    }

    @Nullable
    private TwTraitConfig resolveTraitConfig(TameworkTraitsComponent traits,
                                             @Nullable String resolvedRoleId) {
        String configId = traits.getConfigId();
        if (configId != null && !configId.isBlank()) {
            TwTraitConfig config = TwTraitConfig.resolveById(configId);
            if (config != null) {
                return config;
            }
        }
        if (resolvedRoleId == null || resolvedRoleId.isBlank()) {
            return null;
        }
        return TwTraitConfig.resolveForRole(resolvedRoleId);
    }

    private CapturedTraitValues captureTraitValues(TameworkTraitsComponent traits) {
        LinkedHashMap<String, Double> apiValues = new LinkedHashMap<>();
        HashMap<String, Double> indicatorValues = new HashMap<>();
        for (TameworkTraitsComponent.TraitValue traitValue : traits.getTraitValues()) {
            if (traitValue == null) {
                continue;
            }
            double value = traitValue.getValue();
            if (!Double.isFinite(value)) {
                continue;
            }
            String rawTraitId = traitValue.getId();
            if (rawTraitId == null || rawTraitId.isBlank()) {
                continue;
            }
            String apiTraitId = rawTraitId.trim();
            apiValues.putIfAbsent(apiTraitId, value);
            String indicatorTraitId = normalize(apiTraitId);
            if (indicatorTraitId != null) {
                indicatorValues.putIfAbsent(indicatorTraitId, value);
            }
        }
        return new CapturedTraitValues(
                traits.getConfigId(),
                traits.getRollSeed(),
                Collections.unmodifiableMap(apiValues),
                Collections.unmodifiableMap(indicatorValues)
        );
    }

    record LoadedTraitPresentation(@Nonnull LinkedNpcTraitIndicator[] indicators,
                                   @Nullable ProgressionView.TraitsView traitValues) {
        private static final LoadedTraitPresentation EMPTY =
                new LoadedTraitPresentation(LinkedNpcTraitIndicator.EMPTY, null);
    }

    private record CapturedTraitValues(@Nullable String configId,
                                       long rollSeed,
                                       @Nonnull Map<String, Double> apiValues,
                                       @Nonnull Map<String, Double> indicatorValues) {
    }

    private String resolveIconGlyph(String label) {
        String source = label == null ? "" : label;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                return String.valueOf(Character.toUpperCase(c));
            }
        }
        return "?";
    }

    private String resolveIconTexturePath(TwTraitConfig.TraitDefinition definition) {
        if (definition == null) {
            return null;
        }
        String iconPath = definition.getIconPath();
        if (iconPath == null || iconPath.isBlank()) {
            return null;
        }
        return iconPath;
    }

    private String resolveLabel(TwTraitConfig.TraitDefinition definition, @Nullable String language) {
        String fallback = definition.getId() != null && !definition.getId().isBlank()
                ? definition.getId()
                : LocalizedText.resolve(language, "tamework.ui.linkedPanel.trait.fallback");
        return LocalizedText.resolveConfigValue(language, definition.getDisplayName(), fallback);
    }

    private double ratioToUpperBound(double value, double defaultValue, double max) {
        double distance = max - defaultValue;
        if (distance <= 0.0) {
            return 0.0;
        }
        return clamp((value - defaultValue) / distance, 0.0, 1.0);
    }

    private double ratioToLowerBound(double value, double min, double defaultValue) {
        double distance = defaultValue - min;
        if (distance <= 0.0) {
            return 0.0;
        }
        return clamp((defaultValue - value) / distance, 0.0, 1.0);
    }

    private double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private String buildTraitTooltip(@Nullable String language,
                                     String label,
                                     double value,
                                     double min,
                                     double defaultValue,
                                     double max,
                                     @Nullable Double flatDispositionOffset) {
        if (flatDispositionOffset != null) {
            return LocalizedText.format(
                    language,
                    "tamework.ui.linkedPanel.trait.flatBonus",
                    label,
                    formatSignedPoints(language, flatDispositionOffset)
            );
        }
        double safeMin = Double.isFinite(min) ? min : 0.0;
        double safeMax = Double.isFinite(max) ? max : 0.0;
        if (safeMax < safeMin) {
            double swap = safeMin;
            safeMin = safeMax;
            safeMax = swap;
        }
        double safeDefault = clamp(defaultValue, safeMin, safeMax);
        double safeValue = clamp(value, safeMin, safeMax);
        boolean belowDefault = safeValue < safeDefault;
        double normalized = belowDefault
                ? ratioToLowerBound(safeValue, safeMin, safeDefault)
                : ratioToUpperBound(safeValue, safeDefault, safeMax);
        String boundLabel = LocalizedText.resolve(
                language,
                belowDefault
                        ? "tamework.ui.linkedPanel.trait.minimum"
                        : "tamework.ui.linkedPanel.trait.maximum"
        );
        double boundValue = belowDefault ? safeMin : safeMax;
        return LocalizedText.format(
                language,
                "tamework.ui.linkedPanel.trait.tooltip",
                label,
                format(safeValue),
                format(boundValue),
                boundLabel,
                formatPercent(normalized, belowDefault)
        );
    }

    private static String formatSignedPoints(@Nullable String language, double value) {
        if (!Double.isFinite(value)) {
            return LocalizedText.format(
                    language,
                    "tamework.ui.talents.effect.points",
                    "+0"
            );
        }
        String magnitude = format(Math.abs(value));
        return LocalizedText.format(
                language,
                "tamework.ui.talents.effect.points",
                (value >= 0.0 ? "+" : "-") + magnitude
        );
    }

    private static String format(double value) {
        if (!Double.isFinite(value)) {
            return "0.00";
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private String formatPercent(double ratio, boolean negativeDirection) {
        if (!Double.isFinite(ratio)) {
            return "0%";
        }
        int percent = (int) Math.round(clamp(ratio, 0.0, 1.0) * 100.0);
        if (negativeDirection && percent > 0) {
            return "-" + percent + "%";
        }
        return percent + "%";
    }

    private <T extends com.hypixel.hytale.component.Component<EntityStore>> T safeGetComponent(
            Store<EntityStore> store,
            Ref<EntityStore> npcRef,
            ComponentType<EntityStore, T> componentType) {
        if (store == null || npcRef == null || !npcRef.isValid() || componentType == null) {
            return null;
        }
        try {
            return store.getComponent(npcRef, componentType);
        } catch (IndexOutOfBoundsException | IllegalArgumentException ex) {
            return null;
        }
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
