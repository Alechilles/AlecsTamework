package com.alechilles.alecstamework.items;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.assets.TwDynamicIconConfig;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.alechilles.alecstamework.config.assets.TwNeedsConfig;
import com.alechilles.alecstamework.config.assets.TwFoodConfig;
import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.alechilles.alecstamework.config.assets.TwHappinessConfig;
import com.alechilles.alecstamework.config.assets.TwCompanionConfig;
import com.alechilles.alecstamework.config.assets.TwCompanionFlightToggleSettings;
import com.alechilles.alecstamework.config.assets.TwCompanionShoulderRideSettings;
import com.alechilles.alecstamework.config.assets.TwTalentConfig;
import com.alechilles.alecstamework.companion.bonded.BondedCompanionNames;
import com.alechilles.alecstamework.localization.LocalizedText;
import com.alechilles.alecstamework.localization.RoleNameResolver;
import com.alechilles.alecstamework.npc.components.TameworkCommandLinksComponent;
import com.alechilles.alecstamework.npc.components.TameworkBreedingComponent;
import com.alechilles.alecstamework.npc.components.TameworkNeedsComponent;
import com.alechilles.alecstamework.npc.components.TameworkLifeStageComponent;
import com.alechilles.alecstamework.npc.components.TameworkShoulderRideComponent;
import com.alechilles.alecstamework.npc.progression.CompanionGenderService;
import com.alechilles.alecstamework.npc.progression.BreedingConfigResolver;
import com.alechilles.alecstamework.npc.progression.CompanionHappinessModifierService;
import com.alechilles.alecstamework.npc.progression.CompanionHappinessPresentationService;
import com.alechilles.alecstamework.npc.progression.CompanionHappinessService;
import com.alechilles.alecstamework.npc.progression.CompanionLevelingService;
import com.alechilles.alecstamework.npc.progression.CompanionLifeStageService;
import com.alechilles.alecstamework.npc.progression.CompanionTalentService;
import com.alechilles.alecstamework.npc.progression.NeedsConfigResolver;
import com.alechilles.alecstamework.npc.progression.AnimalProgressionService;
import com.alechilles.alecstamework.npc.movement.MountedNpcSnapshotRoleResolver;
import com.alechilles.alecstamework.ui.LinkedNpcEntry;
import com.alechilles.alecstamework.ui.LinkedNpcTraitIndicator;
import com.alechilles.alecstamework.settings.TameworkRuntimeSettings;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.EntityStatType;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.builtin.mounts.MountedComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Builds the loaded-NPC status surface shared by linked panels, nearby panels, and target HUDs.
 */
public final class CommandLoadedNpcStatusSnapshotService {
    private final CommandNpcNameResolver npcNameResolver;
    private final CommandLinkPolicyService linkPolicyService;
    private final CommandLinkedPanelProgressionPresentationService progressionPresentationService;
    private final CommandLinkedPanelCooldownSnapshotService cooldownSnapshotService;

    CommandLoadedNpcStatusSnapshotService(CommandNpcNameResolver npcNameResolver,
                                          CommandLinkPolicyService linkPolicyService,
                                          CommandLinkedPanelProgressionPresentationService progressionPresentationService,
                                          CommandLinkedPanelCooldownSnapshotService cooldownSnapshotService) {
        this.npcNameResolver = npcNameResolver != null ? npcNameResolver : new CommandNpcNameResolver();
        this.linkPolicyService = linkPolicyService != null ? linkPolicyService : new CommandLinkPolicyService();
        this.progressionPresentationService = progressionPresentationService != null
                ? progressionPresentationService
                : new CommandLinkedPanelProgressionPresentationService();
        this.cooldownSnapshotService = cooldownSnapshotService != null
                ? cooldownSnapshotService
                : new CommandLinkedPanelCooldownSnapshotService();
    }

    @Nullable
    LinkedNpcEntry buildLoadedEntry(@Nullable Player player,
                                    @Nullable Ref<EntityStore> npcRef,
                                    @Nullable Store<EntityStore> store,
                                    @Nullable NpcStatusContext context) {
        return buildLoadedEntry(player, npcRef, store, context, SnapshotOptions.linkedPanel());
    }

    @Nullable
    LinkedNpcEntry buildLoadedEntry(@Nullable Player player,
                                    @Nullable Ref<EntityStore> npcRef,
                                    @Nullable Store<EntityStore> store,
                                    @Nullable NpcStatusContext context,
                                    @Nullable SnapshotOptions options) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        NPCComponent npc = safeGetComponent(store, npcRef, NPCComponent.getComponentType());
        if (npc == null) {
            return null;
        }
        SnapshotOptions resolvedOptions = options != null ? options : SnapshotOptions.linkedPanel();
        String language = player != null && player.getPlayerRef() != null ? player.getPlayerRef().getLanguage() : null;
        UUIDComponent uuidComponent = safeGetComponent(store, npcRef, UUIDComponent.getComponentType());
        UUID componentUuid = uuidComponent != null ? uuidComponent.getUuid() : null;
        NpcStatusContext resolvedContext = context != null ? context : NpcStatusContext.empty(componentUuid);
        UUID npcUuid = resolvedContext.npcUuid() != null ? resolvedContext.npcUuid() : componentUuid;
        MountedNpcSnapshotRoleResolver.Resolution roleResolution =
                resolveSpeciesRole(npcRef, store, npc, resolvedContext.cachedRoleId());
        String resolvedRoleId = normalize(roleResolution.roleId());
        String displayName = npcNameResolver.resolveNpcDisplayName(npcRef, store, npc);
        String customName = npcNameResolver.resolveCustomNpcName(npcRef, store);
        if (roleResolution.temporarilyParked()) {
            displayName = firstNonBlank(
                    resolvedContext.fallbackDisplayName(),
                    npcNameResolver.resolveRoleDisplayName(
                            resolvedRoleId, resolvedContext.cachedNameKey()
                    ),
                    displayName
            );
        } else if (displayName == null || displayName.isBlank()) {
            displayName = resolvedContext.fallbackDisplayName();
        }
        String speciesId = resolvedRoleId;
        String speciesLabel = firstNonBlank(
                BondedCompanionNames.speciesLabel(null,
                        firstNonBlank(RoleNameResolver.resolveRoleNameKey(roleResolution.roleId()),
                                resolvedContext.cachedNameKey(), null),
                        roleResolution.roleId(), language),
                resolvedRoleId, null);
        String gender = CompanionGenderService.resolveGender(npcRef, store, resolvedRoleId, null);
        boolean hasHome = resolvedContext.hasHome();
        TameworkCommandLinksComponent links = safeGetComponent(store, npcRef, TameworkCommandLinksComponent.getComponentType());
        if (links != null && links.hasHome()) {
            hasHome = true;
        }

        int health = 0;
        int maxHealth = 0;
        HealthSnapshot healthSnapshot = readNpcHealthSnapshot(npcRef, store);
        if (healthSnapshot != null) {
            health = healthSnapshot.current;
            maxHealth = healthSnapshot.max;
        }

        int happiness = 0;
        int maxHappiness = 0;
        int targetHappinessPercent = 0;
        String happinessModifierBreakdown = null;
        HappinessSnapshot happinessSnapshot = readNpcHappinessSnapshot(
                npcRef,
                store,
                language,
                resolvedRoleId,
                resolvedOptions.includeHappinessBreakdown()
        );
        if (happinessSnapshot != null) {
            happiness = happinessSnapshot.current;
            maxHappiness = happinessSnapshot.max;
            targetHappinessPercent = happinessSnapshot.targetPercent;
            happinessModifierBreakdown = happinessSnapshot.modifierBreakdown;
        }

        int hunger = 0;
        int maxHunger = 0;
        int thirst = 0;
        int maxThirst = 0;
        NeedsSnapshot needsSnapshot = readNpcNeedsSnapshot(npcRef, store, TameworkNeedsComponent.getComponentType());
        if (needsSnapshot != null) {
            hunger = needsSnapshot.hungerCurrent;
            maxHunger = needsSnapshot.hungerMax;
            thirst = needsSnapshot.thirstCurrent;
            maxThirst = needsSnapshot.thirstMax;
        }

        boolean breedingEnabled = resolvedContext.breedingEnabled();
        boolean breedingAvailable = false;
        boolean breedingCooldownActive = false;
        long breedingCooldownRemainingMs = 0L;
        double breedingCooldownRatio = 0.0;
        boolean breedingCooldownKnown = false;
        boolean breedingMature = CompanionLifeStageService.isAdult(npcRef, store, speciesId);
        if (breedingMature) {
            CommandLinkedPanelCooldownSnapshotService.CooldownSnapshot breedingSnapshot =
                    cooldownSnapshotService.readBreedingCooldownSnapshot(npcRef, store, speciesId);
            if (breedingSnapshot != null) {
                breedingAvailable = breedingSnapshot.available;
                if (breedingSnapshot.known) {
                    breedingEnabled = breedingSnapshot.enabled;
                }
                breedingCooldownKnown = breedingSnapshot.known;
                breedingCooldownActive = breedingSnapshot.active;
                breedingCooldownRemainingMs = breedingSnapshot.remainingMs;
                breedingCooldownRatio = breedingSnapshot.ratio;
            }
        } else {
            breedingEnabled = false;
        }

        boolean harvestCooldownActive = false;
        long harvestCooldownRemainingMs = 0L;
        double harvestCooldownRatio = 0.0;
        boolean harvestCooldownKnown = false;
        CommandLinkedPanelCooldownSnapshotService.CooldownSnapshot harvestSnapshot =
                cooldownSnapshotService.readHarvestCooldownSnapshot(npcRef, store);
        if (harvestSnapshot != null) {
            harvestCooldownKnown = harvestSnapshot.known;
            harvestCooldownActive = harvestSnapshot.active;
            harvestCooldownRemainingMs = harvestSnapshot.remainingMs;
            harvestCooldownRatio = harvestSnapshot.ratio;
        }

        LinkedNpcEntry.FutureStat futureStatA = null;
        LinkedNpcEntry.FutureStat futureStatB = null;
        boolean talentsActionVisible = false;
        boolean talentsActionEnabled = false;
        CompanionLevelingService.LevelingSnapshot levelingSnapshot =
                CompanionLevelingService.resolveSnapshot(npcRef, store, resolvedRoleId);
        if (levelingSnapshot != null) {
            String modifierTooltip = resolvedOptions.includeProgressionModifierTooltip()
                    ? progressionPresentationService.buildModifierTooltip(npcRef, store, npc, language)
                    : null;
            futureStatA = progressionPresentationService.buildLevelFutureStat(
                    levelingSnapshot,
                    language,
                    modifierTooltip
            );
        }
        TwTalentConfig talentConfig = CompanionTalentService.resolveTalentConfig(npcRef, store);
        if (talentConfig != null && talentConfig.isEnabled()) {
            int availableTalentPoints = CompanionTalentService.resolveAvailablePoints(npcRef, store);
            int totalEarnedTalentPoints = levelingSnapshot != null
                    ? CompanionLevelingService.resolveEarnedTalentPoints(
                    levelingSnapshot.level(),
                    levelingSnapshot.configId()
            )
                    : 0;
            futureStatB = progressionPresentationService.buildTalentPointFutureStat(
                    availableTalentPoints,
                    totalEarnedTalentPoints,
                    language
            );
            talentsActionVisible = true;
            talentsActionEnabled = true;
        }
        CommandLinkedPanelProgressionPresentationService.LoadedTraitPresentation traitPresentation =
                progressionPresentationService.readLoadedTraitPresentation(
                        npcRef,
                        store,
                        resolvedRoleId,
                        language
                );
        LinkedNpcTraitIndicator[] traitIndicators = traitPresentation.indicators();

        LinkedNpcEntry entry = new LinkedNpcEntry(
                npcUuid,
                displayName,
                gender,
                health,
                maxHealth,
                happiness,
                maxHappiness,
                targetHappinessPercent,
                happinessModifierBreakdown,
                hunger,
                maxHunger,
                thirst,
                maxThirst,
                true,
                hasHome,
                false,
                false,
                false,
                false,
                0L,
                null,
                futureStatA,
                futureStatB,
                traitIndicators,
                false,
                false,
                talentsActionVisible,
                talentsActionEnabled,
                resolvedContext.linked(),
                resolvedContext.active(),
                speciesId,
                speciesLabel,
                resolvedContext.groupId(),
                resolvedContext.groupName(),
                resolvedContext.groupColorHex(),
                breedingEnabled,
                breedingAvailable,
                breedingCooldownActive,
                breedingCooldownRemainingMs,
                breedingCooldownRatio,
                breedingCooldownKnown,
                harvestCooldownActive,
                harvestCooldownRemainingMs,
                harvestCooldownRatio,
                harvestCooldownKnown,
                false,
                0L
        );
        entry = entry.withTraitValues(traitPresentation.traitValues());
        TwCompanionFlightToggleSettings flightToggle =
                TwCompanionConfig.resolveEffectiveForRole(resolvedRoleId)
                        .getFlightToggle();
        Optional<Boolean> flightMode = new BondedCompanionFlightModeReader()
                .read(npc, flightToggle);
        entry = entry.withBreedingHappinessRatio(breedingMature
                ? resolveBreedingHappinessRatio(npcRef, store, resolvedRoleId, maxHappiness)
                : -1.0);
        LinkedNpcEntry result = entry.withFlightToggle(flightMode.isPresent(),
                flightMode.orElse(false));
        TwCompanionShoulderRideSettings shoulderRide =
                TwCompanionConfig.resolveEffectiveForRole(resolvedRoleId)
                        .getShoulderRide();
        boolean mounted = isShoulderMounted(npcRef, player, store);
        return result.withShoulderRide(mounted || shoulderRide.isConfigured(), mounted)
                .withRoleSubtitle(npcNameResolver.resolveRoleSubtitle(
                        customName, resolvedRoleId, resolvedContext.cachedNameKey()))
                .withPortraitIcon(resolvedOptions.includePortrait() ? resolvePortrait(npcRef, store, resolvedRoleId) : null)
                .withAnimalLifecycle(loadedLifecycle(npcRef, store, resolvedRoleId, needsSnapshot));
    }

    /** Life-cycle view of a loaded animal at its current care rate, or null without a life stage. */
    @Nullable
    private static AnimalProgressionService.Presentation loadedLifecycle(Ref<EntityStore> npcRef,
                                                                         Store<EntityStore> store,
                                                                         @Nullable String roleId,
                                                                         @Nullable NeedsSnapshot needs) {
        TameworkLifeStageComponent lifeStage = safeGetComponent(
                store, npcRef, TameworkLifeStageComponent.getComponentType());
        return AnimalProgressionService.loadedPresentation(lifeStage, roleId,
                needs != null && needs.hungerMax > 0 ? needs.hungerCurrent * 100.0 / needs.hungerMax : 100,
                needs != null && needs.thirstMax > 0 ? needs.thirstCurrent * 100.0 / needs.thirstMax : 100);
    }

    /** Portrait icon id from the body's model. World thread only. Shared with the companion summary. */
    @Nullable
    public static String resolvePortrait(Ref<EntityStore> npcRef, Store<EntityStore> store, @Nullable String roleId) {
        ModelComponent component = safeGetComponent(store, npcRef, ModelComponent.getComponentType());
        var model = component == null ? null : component.getModel();
        String icon = TwDynamicIconConfig.resolveIcon(roleId,
                model == null ? null : model.getRandomAttachmentIds());
        if (icon != null || model == null || model.getModelAssetId() == null) return icon;
        ModelAsset asset = ModelAsset.getAssetMap().getAsset(model.getModelAssetId());
        return asset == null ? null : asset.getIcon();
    }

    private static boolean isShoulderMounted(Ref<EntityStore> npcRef,
                                             @Nullable Player player,
                                             Store<EntityStore> store) {
        if (player == null || player.getReference() == null
                || TameworkShoulderRideComponent.getComponentType() == null
                || MountedComponent.getComponentType() == null
                || store.getComponent(npcRef,
                TameworkShoulderRideComponent.getComponentType()) == null) return false;
        MountedComponent mounted = store.getComponent(npcRef,
                MountedComponent.getComponentType());
        return mounted != null && player.getReference().equals(
                mounted.getMountedToEntity());
    }

    LinkedNpcTraitIndicator[] readLoadedTraitIndicators(Ref<EntityStore> npcRef,
                                                        Store<EntityStore> store,
                                                        @Nullable String language) {
        return progressionPresentationService.readLoadedTraitIndicators(npcRef, store, language);
    }

    @Nullable
    String buildHappinessModifierBreakdown(CompanionHappinessService.HappinessSnapshot snapshot) {
        return buildHappinessModifierBreakdown(snapshot, null);
    }

    @Nullable
    String buildHappinessModifierBreakdown(CompanionHappinessService.HappinessSnapshot snapshot,
                                           @Nullable String language) {
        return buildHappinessModifierBreakdown(snapshot, language, null);
    }

    @Nullable
    String buildHappinessModifierBreakdown(CompanionHappinessService.HappinessSnapshot snapshot,
                                           @Nullable String language,
                                           @Nullable TwFoodConfig.ResolvedFoodProfile foodProfile) {
        if (snapshot == null) {
            return null;
        }
        ArrayList<String> modifierLines = new ArrayList<>();
        double caretaking = 0.0;
        for (CompanionHappinessModifierService.ModifierEntry modifier : snapshot.modifiers()) {
            if (modifier == null || !Double.isFinite(modifier.value())) {
                continue;
            }
            if (Math.abs(modifier.value()) <= 0.000001) {
                continue;
            }
            if ("hunger_care".equals(modifier.id()) || "thirst_care".equals(modifier.id())
                    || "population_care".equals(modifier.id()) || "flat_care".equals(modifier.id())) {
                caretaking += modifier.value();
                continue;
            }
            String label = resolveModifierLabel(modifier, language);
            modifierLines.add(label + ": " + formatSigned(modifier.value()));
        }
        if (Math.abs(caretaking) > 0.000001) {
            modifierLines.add(LocalizedText.resolve(language,
                    "tamework.ui.linkedPanel.happiness.modifier.caretaking") + ": " + formatSigned(caretaking));
        }

        ArrayList<String> impulseLines = new ArrayList<>();
        for (CompanionHappinessService.ActiveImpulseSnapshot activeImpulse : snapshot.activeImpulses()) {
            if (activeImpulse == null || !Double.isFinite(activeImpulse.value())) {
                continue;
            }
            if (Math.abs(activeImpulse.value()) <= 0.000001) {
                continue;
            }
            String label = resolveImpulseLabel(activeImpulse, language, foodProfile);
            impulseLines.add(label + ": " + formatSigned(activeImpulse.value()));
        }

        if (modifierLines.isEmpty() && impulseLines.isEmpty()) {
            return null;
        }
        ArrayList<String> lines = new ArrayList<>(modifierLines.size() + impulseLines.size());
        lines.addAll(modifierLines);
        lines.addAll(impulseLines);
        return String.join("\n", lines);
    }

    static int computePercentForTests(double value, double min, double max) {
        return computePercent(value, min, max);
    }

    static String formatSignedForTests(double value) {
        return formatSigned(value);
    }

    @Nullable
    private HealthSnapshot readNpcHealthSnapshot(Ref<EntityStore> npcRef, Store<EntityStore> store) {
        EntityStatValue value = readHealthStat(npcRef, store);
        if (value == null) {
            return null;
        }
        int current = Math.max(0, Math.round(value.get()));
        int max = Math.max(1, Math.round(value.getMax()));
        if (current > max) {
            current = max;
        }
        return new HealthSnapshot(current, max);
    }

    /** The body's raw health stat, or null when it has none. World thread only. Shared with the companion summary. */
    @Nullable
    public static EntityStatValue readHealthStat(Ref<EntityStore> npcRef, Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        ComponentType<EntityStore, EntityStatMap> statType = EntityStatMap.getComponentType();
        if (statType == null) {
            return null;
        }
        EntityStatMap statMap = safeGetComponent(store, npcRef, statType);
        if (statMap == null) {
            return null;
        }
        int healthIndex = EntityStatType.getAssetMap().getIndex("Health");
        if (healthIndex < 0) {
            return null;
        }
        return statMap.get(healthIndex);
    }

    @Nullable
    private HappinessSnapshot readNpcHappinessSnapshot(Ref<EntityStore> npcRef,
                                                       Store<EntityStore> store,
                                                       @Nullable String language,
                                                       @Nullable String roleId,
                                                       boolean includeModifierBreakdown) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        if (includeModifierBreakdown) {
            // The explanation already resolves happiness, including the population query.
            // Use that same result for the meter instead of calculating it a second time.
            var presentation = CompanionHappinessPresentationService.resolve(npcRef, store, roleId);
            return presentation == null ? null : happinessSnapshot(
                    presentation.current(), presentation.min(), presentation.max(),
                    presentation.target(), buildHappinessPresentation(presentation, language));
        }
        CompanionHappinessService.HappinessSnapshot snapshot = CompanionHappinessService.resolveSnapshot(npcRef, store);
        if (snapshot == null) {
            return null;
        }
        return happinessSnapshot(snapshot.value(), snapshot.min(), snapshot.max(), snapshot.target(), null);
    }

    private HappinessSnapshot happinessSnapshot(double current, double minimum, double maximum,
                                                double target, @Nullable String modifierBreakdown) {
        double value = clamp(current, minimum, maximum);
        double max = Math.max(1.0, maximum);
        int roundedMax = Math.max(1, Math.round((float) max));
        int roundedValue = Math.max(0, Math.min(roundedMax, Math.round((float) value)));
        int targetPercent = computePercent(target, minimum, maximum);
        return new HappinessSnapshot(roundedValue, roundedMax, targetPercent, modifierBreakdown);
    }

    @Nullable
    String buildHappinessPresentation(
            @Nullable CompanionHappinessPresentationService.PresentationSnapshot presentation,
            @Nullable String language) {
        if (presentation == null) {
            return null;
        }
        ArrayList<String> lines = new ArrayList<>();
        lines.add(LocalizedText.format(
                language,
                "tamework.ui.linkedPanel.happiness.tooltip",
                computePercent(presentation.current(), presentation.min(), presentation.max())
        ));
        var activeCategories = new java.util.EnumMap<HappinessSummaryCategory,
                List<CompanionHappinessPresentationService.EffectEntry>>(HappinessSummaryCategory.class);
        ArrayList<CompanionHappinessPresentationService.EffectEntry> activeOther = new ArrayList<>();
        for (CompanionHappinessPresentationService.EffectEntry effect : presentation.activeEffects()) {
            HappinessSummaryCategory category = summaryCategory(effect, presentation.foodEffectsExclusive());
            if (category == null) {
                activeOther.add(effect);
            } else {
                activeCategories.computeIfAbsent(category, ignored -> new ArrayList<>()).add(effect);
            }
        }
        if (!activeCategories.isEmpty() || !activeOther.isEmpty()) {
            lines.add(LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.activeEffects"));
            appendActiveHappinessCategories(lines, activeCategories, language);
            appendHappinessEffects(lines, activeOther, language);
        }
        var inactiveCategories = new java.util.EnumMap<HappinessSummaryCategory,
                List<CompanionHappinessPresentationService.EffectEntry>>(HappinessSummaryCategory.class);
        ArrayList<CompanionHappinessPresentationService.EffectEntry> inactiveOther = new ArrayList<>();
        for (CompanionHappinessPresentationService.EffectEntry effect : presentation.inactiveEffects()) {
            HappinessSummaryCategory category = summaryCategory(effect, presentation.foodEffectsExclusive());
            if (category == null) {
                inactiveOther.add(effect);
            } else if (!activeCategories.containsKey(category)) {
                inactiveCategories.computeIfAbsent(category, ignored -> new ArrayList<>()).add(effect);
            }
        }
        if (!inactiveCategories.isEmpty() || !inactiveOther.isEmpty()) {
            lines.add(LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.allEffects"));
            for (HappinessSummaryCategory category : HappinessSummaryCategory.values()) {
                List<CompanionHappinessPresentationService.EffectEntry> effects = inactiveCategories.get(category);
                if (effects != null && !effects.isEmpty()) {
                    lines.add(summaryCategoryLabel(category, language) + ": "
                            + formatEffectRange(effects, language));
                }
            }
            appendInactiveHappinessEffects(lines, inactiveOther, language);
        }
        return lines.isEmpty() ? null : String.join("\n", lines);
    }

    private void appendActiveHappinessCategories(
            @Nonnull List<String> lines,
            @Nonnull java.util.Map<HappinessSummaryCategory,
                    List<CompanionHappinessPresentationService.EffectEntry>> categories,
            @Nullable String language) {
        for (HappinessSummaryCategory category : HappinessSummaryCategory.values()) {
            List<CompanionHappinessPresentationService.EffectEntry> effects = categories.get(category);
            if (effects == null || effects.isEmpty()) {
                continue;
            }
            double total = 0.0;
            java.util.LinkedHashSet<String> details = new java.util.LinkedHashSet<>();
            for (CompanionHappinessPresentationService.EffectEntry effect : effects) {
                total += effect.value();
                String detail = resolvePresentationEffectLabel(effect, language);
                if (detail != null && !detail.isBlank()) {
                    details.add(detail);
                }
            }
            lines.add(summaryCategoryLabel(category, language) + ": " + formatSigned(total));
            for (String detail : details) {
                lines.add("  " + detail);
            }
        }
    }

    private void appendHappinessEffects(@Nonnull List<String> lines,
                                        @Nonnull List<CompanionHappinessPresentationService.EffectEntry> effects,
                                        @Nullable String language) {
        for (CompanionHappinessPresentationService.EffectEntry effect : effects) {
            lines.add(resolvePresentationEffectLabel(effect, language) + ": " + formatSigned(effect.value()));
        }
    }

    private void appendInactiveHappinessEffects(@Nonnull List<String> lines,
                                                @Nonnull List<CompanionHappinessPresentationService.EffectEntry> effects,
                                                @Nullable String language) {
        for (CompanionHappinessPresentationService.EffectEntry effect : effects) {
            lines.add(resolvePresentationEffectLabel(effect, language) + ": " + formatSigned(effect.value()));
        }
    }

    @Nonnull
    private String formatEffectRange(@Nonnull List<CompanionHappinessPresentationService.EffectEntry> effects,
                                     @Nullable String language) {
        double minimum = Double.POSITIVE_INFINITY;
        double maximum = Double.NEGATIVE_INFINITY;
        for (CompanionHappinessPresentationService.EffectEntry effect : effects) {
            if (effect != null && Double.isFinite(effect.value())) {
                minimum = Math.min(minimum, effect.value());
                maximum = Math.max(maximum, effect.value());
            }
        }
        if (!Double.isFinite(minimum) || !Double.isFinite(maximum)) {
            return formatSigned(0.0);
        }
        String lower = formatSigned(minimum);
        if (Math.abs(maximum - minimum) <= 0.000001) {
            return lower;
        }
        return LocalizedText.format(language, "tamework.ui.linkedPanel.happiness.range", lower, formatSigned(maximum));
    }

    @Nullable
    private HappinessSummaryCategory summaryCategory(
            @Nullable CompanionHappinessPresentationService.EffectEntry effect,
            boolean foodEffectsExclusive) {
        if (effect == null) {
            return null;
        }
        String id = normalize(effect.id());
        if (id != null && id.startsWith("hunger_")) {
            return HappinessSummaryCategory.HUNGER;
        }
        if (id != null && id.startsWith("thirst_")) {
            return HappinessSummaryCategory.THIRST;
        }
        if (id != null && id.startsWith("population_")) {
            return HappinessSummaryCategory.SOCIAL_NEEDS;
        }
        if (effect.kind() == CompanionHappinessPresentationService.EffectKind.FOOD
                || id != null && id.startsWith("food_")) {
            return foodEffectsExclusive ? HappinessSummaryCategory.LAST_FOOD : HappinessSummaryCategory.FOOD;
        }
        return null;
    }

    @Nonnull
    private String summaryCategoryLabel(@Nonnull HappinessSummaryCategory category, @Nullable String language) {
        return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.category." + category.key);
    }

    private enum HappinessSummaryCategory {
        HUNGER("hunger"),
        THIRST("thirst"),
        SOCIAL_NEEDS("socialNeeds"),
        LAST_FOOD("lastFood"),
        FOOD("food");

        private final String key;

        HappinessSummaryCategory(String key) {
            this.key = key;
        }
    }

    @Nonnull
    private String resolvePresentationEffectLabel(
            @Nonnull CompanionHappinessPresentationService.EffectEntry effect,
            @Nullable String language) {
        if (effect.kind() == CompanionHappinessPresentationService.EffectKind.FOOD
                || effect.id().startsWith("food_")) {
            return resolveItemDisplayName(language, effect.label());
        }
        String id = normalize(effect.id());
        if ("impulse_hand_feed".equals(id)) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.impulse.handFed");
        }
        if ("impulse_pet".equals(id)) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.impulse.petted");
        }
        if ("impulse_damage".equals(id)) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.impulse.attacked");
        }
        if ("owner_nearby".equals(normalize(effect.id()))) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.modifier.ownerNearby");
        }
        if ("caretaking".equals(normalize(effect.id()))) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.modifier.caretaking");
        }
        if ("disposition".equals(normalize(effect.id()))) {
            return LocalizedText.resolve(language, "tamework.traits.disposition.name");
        }
        String label = effect.label();
        if (label == null || label.isBlank()) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.modifier.generic");
        }
        String stripped = stripModifierPrefix(label);
        return LocalizedText.resolveConfigValue(language, stripped, stripped);
    }

    private double resolveBreedingHappinessRatio(Ref<EntityStore> npcRef,
                                                Store<EntityStore> store,
                                                String roleId,
                                                int maxHappiness) {
        if (maxHappiness <= 0) {
            return -1.0;
        }
        TameworkBreedingComponent breeding = safeGetComponent(
                store, npcRef, TameworkBreedingComponent.getComponentType());
        TwBreedingConfig config = BreedingConfigResolver.resolveConfig(npcRef, store, breeding);
        if (config == null || !config.isEnabled()) {
            return -1.0;
        }
        double threshold = TameworkRuntimeSettings.breedingHappinessThreshold(
                config.resolveHappiness(roleId).getThreshold(), TwHappinessConfig.isEnabledForRole(roleId));
        return Double.isFinite(threshold) && threshold > 0.0 ? threshold / maxHappiness : -1.0;
    }

    private String resolveModifierLabel(CompanionHappinessModifierService.ModifierEntry modifier,
                                        @Nullable String language) {
        if (modifier == null) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.modifier.generic");
        }
        String modifierId = normalize(modifier.id());
        if ("owner_nearby".equals(modifierId)) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.modifier.ownerNearby");
        }
        String label = modifier.label();
        if (label == null || label.isBlank()) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.modifier.generic");
        }
        String stripped = stripModifierPrefix(label);
        return LocalizedText.resolveConfigValue(language, stripped, stripped);
    }

    private String resolveImpulseLabel(CompanionHappinessService.ActiveImpulseSnapshot activeImpulse,
                                       @Nullable String language,
                                       @Nullable TwFoodConfig.ResolvedFoodProfile foodProfile) {
        String key = normalize(activeImpulse.key());
        if ("feed:hand".equals(key)) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.impulse.handFed");
        }
        if (key != null && key.startsWith("feed:")) {
            String category = switch (key) {
                case "feed:param:foodpremium" -> "premiumFeed";
                case "feed:param:foodfavorite", "feed:param:foodpreferred" -> "favoriteFood";
                case "feed:param:foodgeneric" -> "genericFeed";
                case "feed:param:fooddisliked" -> "dislikedFood";
                default -> "food";
            };
            if (foodProfile != null && activeImpulse.itemId() != null) {
                for (TwFoodConfig.FoodEntry entry : foodProfile.displayEntries(true)) {
                    if (entry.itemId().equalsIgnoreCase(activeImpulse.itemId().trim())) {
                        category = switch (entry.category()) {
                            case Premium -> "premiumFeed";
                            case Preferred -> "favoriteFood";
                            case Compatible -> "genericFeed";
                            case Disliked -> "dislikedFood";
                        };
                        break;
                    }
                }
            }
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.impulse." + category);
        }
        if ("pet".equals(key)) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.impulse.petted");
        }
        if ("damage".equals(key)) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.impulse.attacked");
        }
        String label = activeImpulse.label();
        if (label == null || label.isBlank()) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.impulse.generic");
        }
        String resolvedLabel = LocalizedText.resolveConfigValue(language, label, label);
        String itemId = activeImpulse.itemId();
        if (itemId != null && !itemId.isBlank()) {
            return resolvedLabel + " " + resolveItemDisplayName(language, itemId);
        }
        return resolvedLabel;
    }

    private String resolveItemDisplayName(@Nullable String language, @Nullable String itemId) {
        String canonicalItemId = sanitizeItemId(itemId);
        if (canonicalItemId == null || canonicalItemId.isBlank()) {
            return LocalizedText.resolve(language, "tamework.ui.linkedPanel.happiness.food.unknown");
        }
        String itemNameKey = "items." + canonicalItemId + ".name";
        String localizedFromKey = LocalizedText.resolve(language, itemNameKey);
        if (localizedFromKey != null && !localizedFromKey.isBlank() && !itemNameKey.equals(localizedFromKey)) {
            return localizedFromKey;
        }
        try {
            Item itemAsset = Item.getAssetMap().getAsset(canonicalItemId);
            if (itemAsset != null && itemAsset.getTranslationKey() != null && !itemAsset.getTranslationKey().isBlank()) {
                String translated = LocalizedText.resolve(language, itemAsset.getTranslationKey());
                if (translated != null && !translated.isBlank() && !translated.equals(itemAsset.getTranslationKey())) {
                    return translated;
                }
            }
        } catch (Throwable ignored) {
            // Some tests and degraded startup paths do not initialize Hytale item assets/logging.
        }
        return humanizeItemId(canonicalItemId);
    }

    private String humanizeItemId(String canonicalItemId) {
        if (canonicalItemId == null || canonicalItemId.isBlank()) {
            return LocalizedText.resolve((String) null, "tamework.ui.linkedPanel.happiness.food.unknown");
        }
        String normalized = canonicalItemId;
        if (normalized.startsWith("Tw_")) {
            normalized = normalized.substring(3);
        }
        String[] rawParts = normalized.split("_");
        ArrayList<String> parts = new ArrayList<>(rawParts.length);
        for (String rawPart : rawParts) {
            if (rawPart == null || rawPart.isBlank()) {
                continue;
            }
            parts.add(rawPart);
        }
        if (parts.isEmpty()) {
            return canonicalItemId;
        }
        if (parts.size() > 1 && parts.get(0).equalsIgnoreCase("Feed")) {
            String feed = parts.remove(0);
            parts.add(feed);
        }
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                out.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return out.toString();
    }

    private String stripModifierPrefix(String label) {
        if (label == null || label.isBlank()) {
            return LocalizedText.resolve((String) null, "tamework.ui.linkedPanel.happiness.modifier.generic");
        }
        if (label.regionMatches(true, 0, "Hunger (needs disabled):", 0, "Hunger (needs disabled):".length())) {
            return label.substring("Hunger (needs disabled):".length()).trim();
        }
        if (label.regionMatches(true, 0, "Thirst (needs disabled):", 0, "Thirst (needs disabled):".length())) {
            return label.substring("Thirst (needs disabled):".length()).trim();
        }
        if (label.regionMatches(true, 0, "Hunger:", 0, "Hunger:".length())) {
            return label.substring("Hunger:".length()).trim();
        }
        if (label.regionMatches(true, 0, "Thirst:", 0, "Thirst:".length())) {
            return label.substring("Thirst:".length()).trim();
        }
        if (label.regionMatches(true, 0, "Population:", 0, "Population:".length())) {
            return label.substring("Population:".length()).trim();
        }
        return label.trim();
    }

    @Nullable
    private String sanitizeItemId(@Nullable String itemId) {
        if (itemId == null || itemId.isBlank()) {
            return null;
        }
        String sanitized = itemId.trim();
        if (sanitized.startsWith("*")) {
            sanitized = sanitized.substring(1);
        }
        int stateIndex = sanitized.indexOf("_State_");
        if (stateIndex > 0) {
            sanitized = sanitized.substring(0, stateIndex);
        }
        return sanitized.isBlank() ? null : sanitized;
    }

    @Nullable
    private static NeedsSnapshot readNpcNeedsSnapshot(Ref<EntityStore> npcRef,
                                                      Store<EntityStore> store,
                                                      ComponentType<EntityStore, TameworkNeedsComponent> needsType) {
        if (npcRef == null || !npcRef.isValid() || store == null || needsType == null) {
            return null;
        }
        TameworkNeedsComponent needs = safeGetComponent(store, npcRef, needsType);
        if (needs == null) {
            return null;
        }
        TwNeedsConfig config = NeedsConfigResolver.resolveConfig(npcRef, store, needs);
        if (!NeedsConfigResolver.isRuntimeEnabled(config)) {
            return null;
        }
        TwNeedsConfig.ValueSettings values = config.getValues();
        double hungerMin = values.getHungerMin();
        double hungerMax = values.getHungerMax();
        double thirstMin = values.getThirstMin();
        double thirstMax = values.getThirstMax();

        int roundedHungerMax = Math.max(1, Math.round((float) hungerMax));
        int roundedThirstMax = Math.max(1, Math.round((float) thirstMax));
        int roundedHunger = Math.max(
                0,
                Math.min(roundedHungerMax, Math.round((float) clamp(needs.getHunger(), hungerMin, hungerMax)))
        );
        int roundedThirst = Math.max(
                0,
                Math.min(roundedThirstMax, Math.round((float) clamp(needs.getThirst(), thirstMin, thirstMax)))
        );
        return new NeedsSnapshot(roundedHunger, roundedHungerMax, roundedThirst, roundedThirstMax);
    }

    private MountedNpcSnapshotRoleResolver.Resolution resolveSpeciesRole(
            Ref<EntityStore> npcRef,
            Store<EntityStore> store,
            NPCComponent npc,
            @Nullable String fallbackRoleId
    ) {
        String liveRoleId = firstNonBlank(
                linkPolicyService.resolveRoleId(npc),
                npcNameResolver.resolveNpcRoleId(npc),
                fallbackRoleId
        );
        return MountedNpcSnapshotRoleResolver.resolve(liveRoleId, npcRef, store);
    }

    private String firstNonBlank(String first, String second, String third) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        if (second != null && !second.isBlank()) {
            return second;
        }
        if (third != null && !third.isBlank()) {
            return third;
        }
        return null;
    }

    private static <T extends Component<EntityStore>> T safeGetComponent(Store<EntityStore> store,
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

    @Nullable
    private String normalize(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static int computePercent(double value, double min, double max) {
        if (!Double.isFinite(value) || !Double.isFinite(min) || !Double.isFinite(max) || max <= min) {
            return 0;
        }
        double ratio = (clampStatic(value, min, max) - min) / (max - min);
        return Math.max(0, Math.min(100, Math.round((float) (ratio * 100.0))));
    }

    private static double clampStatic(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static String formatSigned(double value) {
        if (!Double.isFinite(value)) {
            return "0.00";
        }
        return String.format(Locale.ROOT, "%+.2f", value);
    }

    record NpcStatusContext(UUID npcUuid,
                            String fallbackDisplayName,
                            boolean linked,
                            boolean active,
                            boolean hasHome,
                            boolean breedingEnabled,
                            String groupId,
                            String groupName,
                            String groupColorHex,
                            String cachedRoleId,
                            String cachedNameKey) {
        static NpcStatusContext empty(@Nullable UUID npcUuid) {
            return new NpcStatusContext(npcUuid, null, false, true, false, false, null, null, null, null, null);
        }
    }

    record SnapshotOptions(boolean includeHappinessBreakdown,
                           boolean includeProgressionModifierTooltip, boolean includePortrait) {
        static SnapshotOptions linkedPanel() {
            return new SnapshotOptions(true, true, true);
        }

        static SnapshotOptions compactHud() {
            return new SnapshotOptions(false, false, false);
        }
    }

    private static final class HealthSnapshot {
        private final int current;
        private final int max;

        private HealthSnapshot(int current, int max) {
            this.current = current;
            this.max = max;
        }
    }

    private static final class HappinessSnapshot {
        private final int current;
        private final int max;
        private final int targetPercent;
        private final String modifierBreakdown;

        private HappinessSnapshot(int current, int max, int targetPercent, String modifierBreakdown) {
            this.current = current;
            this.max = max;
            this.targetPercent = Math.max(0, Math.min(100, targetPercent));
            this.modifierBreakdown = modifierBreakdown;
        }
    }

    private static final class NeedsSnapshot {
        private final int hungerCurrent;
        private final int hungerMax;
        private final int thirstCurrent;
        private final int thirstMax;

        private NeedsSnapshot(int hungerCurrent, int hungerMax, int thirstCurrent, int thirstMax) {
            this.hungerCurrent = hungerCurrent;
            this.hungerMax = hungerMax;
            this.thirstCurrent = thirstCurrent;
            this.thirstMax = thirstMax;
        }
    }
}
