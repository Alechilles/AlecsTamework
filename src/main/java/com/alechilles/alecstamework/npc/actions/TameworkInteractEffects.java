package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.api.InteractionEffectContext;
import com.alechilles.alecstamework.api.InteractionEffectSpec;
import com.alechilles.alecstamework.api.InteractionPresetDefinition;
import com.alechilles.alecstamework.api.HusbandryOutcomeModifiers;
import com.alechilles.alecstamework.api.internal.InteractionExtensionRuntime;
import com.alechilles.alecstamework.api.internal.HusbandryYieldResolver;
import com.alechilles.alecstamework.api.internal.ItemChanges;
import com.alechilles.alecstamework.api.itemchange.ItemChangeReason;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.AddItemInventoryEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.AddItemsHandEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.BreedInteraction;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.CustomEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.CustomInteraction;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.DropItemEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.Effects;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.FloatingTextEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.HookEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.InteractionEntry;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.ModeStep;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.ModifyStatsEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.PlaySoundEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.RemoveItemsHandEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.RemoveItemsInventoryEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.SetRoleEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.SetStateEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.SetTamedEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.SpawnParticlesEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.TameInteraction;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.UiMessageEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig;
import com.alechilles.alecstamework.npc.TamedStateResolver;
import com.alechilles.alecstamework.npc.progression.CompanionHappinessService;
import com.alechilles.alecstamework.npc.progression.CompanionNeedsConsumeService;
import com.alechilles.alecstamework.npc.progression.CompanionProgressionBootstrapService;
import com.alechilles.alecstamework.output.CompanionOutputService;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.sensorinfo.InfoProvider;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Tamework interact effects. */
final class TameworkInteractEffects {
    private final ActionTameworkInteract owner;
    private final InteractionInventoryEffects inventoryEffects;
    private final InteractionPresentationEffects presentationEffects;
    private final InteractionStateEffects stateEffects;
    private final InteractionRoleChangeEffects roleChangeEffects;
    private final InteractionModeCycleEffects modeCycleEffects;
    private final InteractionMountEffects mountEffects;
    private final InteractionHookEffects hookEffects;
    private final InteractionBreedingEffects breedingEffects;
    private final InteractionOwnerContinuationEffects ownerContinuationEffects;
    private final InteractionHarvestEffects harvestEffects;
    @Nullable
    private final InteractionExtensionRuntime extensionRuntime;

    TameworkInteractEffects(ActionTameworkInteract owner,
                            @Nullable InteractionExtensionRuntime extensionRuntime) {
        this.owner = owner;
        BreedingClaimLimitPolicyService claimLimitPolicy =
                new BreedingClaimLimitPolicyService();
        this.inventoryEffects = new InteractionInventoryEffects(owner);
        this.presentationEffects = new InteractionPresentationEffects(owner);
        this.stateEffects = new InteractionStateEffects(
                new TameClaimLimitPolicyService(claimLimitPolicy)
        );
        this.roleChangeEffects = stateEffects;
        this.modeCycleEffects = new InteractionModeCycleEffects(owner, presentationEffects, stateEffects);
        this.mountEffects = new InteractionMountEffects(owner);
        this.hookEffects = new InteractionHookEffects(owner);
        this.breedingEffects = new InteractionBreedingEffects(owner, claimLimitPolicy);
        this.ownerContinuationEffects = new InteractionOwnerContinuationEffects(owner, stateEffects);
        this.harvestEffects = new InteractionHarvestEffects(owner, inventoryEffects, stateEffects);
        this.extensionRuntime = extensionRuntime;
    }

    boolean applyCustomEffects(@Nullable String interactionConfigId,
                               int interactionIndex,
                               @Nonnull InteractionEntry entry,
                               Effects effects,
                               Ref<EntityStore> npcRef,
                               Role role,
                               InfoProvider infoProvider,
                               Store<EntityStore> store,
                               Player player,
                               InteractionContextSnapshot ctx,
                               boolean harvestInteraction) {
        return applyCustomEffects(
                interactionConfigId,
                interactionIndex,
                entry,
                effects,
                npcRef,
                role,
                infoProvider,
                store,
                player,
                ctx,
                harvestInteraction,
                null
        );
    }

    boolean applyCustomEffects(@Nullable String interactionConfigId,
                               int interactionIndex,
                               @Nonnull InteractionEntry entry,
                               Effects effects,
                               Ref<EntityStore> npcRef,
                               Role role,
                               InfoProvider infoProvider,
                               Store<EntityStore> store,
                               Player player,
                               InteractionContextSnapshot ctx,
                               boolean harvestInteraction,
                               @Nullable Consumer<String> appliedRoleObserver) {
        return applyCustomEffectsInternal(
                interactionConfigId,
                interactionIndex,
                entry,
                effects,
                npcRef,
                role,
                infoProvider,
                store,
                player,
                ctx,
                harvestInteraction,
                appliedRoleObserver,
                null
        );
    }

    HarvestCustomEffectsOutcome applyHarvestCustomEffects(
            @Nullable String interactionConfigId,
            int interactionIndex,
            @Nonnull InteractionEntry entry,
            Effects effects,
            Ref<EntityStore> npcRef,
            Role role,
            InfoProvider infoProvider,
            Store<EntityStore> store,
            Player player,
            InteractionContextSnapshot ctx
    ) {
        LinkedHashMap<String, Integer> itemQuantities = new LinkedHashMap<>();
        boolean applied = applyCustomEffectsInternal(
                interactionConfigId,
                interactionIndex,
                entry,
                effects,
                npcRef,
                role,
                infoProvider,
                store,
                player,
                ctx,
                true,
                null,
                itemQuantities
        );
        return new HarvestCustomEffectsOutcome(applied, itemQuantities);
    }

    private boolean applyCustomEffectsInternal(@Nullable String interactionConfigId,
                                               int interactionIndex,
                                               @Nonnull InteractionEntry entry,
                                               Effects effects,
                                               Ref<EntityStore> npcRef,
                                               Role role,
                                               InfoProvider infoProvider,
                                               Store<EntityStore> store,
                                               Player player,
                                               InteractionContextSnapshot ctx,
                                               boolean harvestInteraction,
                                               @Nullable Consumer<String> appliedRoleObserver,
                                               @Nullable Map<String, Integer> harvestItemQuantities) {
        InteractionOwnerContinuationEffects.OwnerEffectAttempt ownerAttempt =
                ownerContinuationEffects.applyOwnerEffect(
                        effects,
                        npcRef,
                        store,
                        player,
                        role,
                        resolveSetRoleId(effects, role, ctx),
                        (liveNpcRef, liveStore, livePlayer, liveRole, liveContext) ->
                        applyCustomEffectsWithoutOwner(
                                interactionConfigId,
                                interactionIndex,
                                entry,
                                effects,
                                liveNpcRef,
                                liveRole,
                                infoProvider,
                                liveStore,
                                livePlayer,
                                liveContext,
                                harvestInteraction,
                                appliedRoleObserver,
                                harvestItemQuantities
                        )
                );
        if (ownerAttempt.present()) {
            return ownerAttempt.applied();
        }
        return applyCustomEffectsWithoutOwner(
                interactionConfigId,
                interactionIndex,
                entry,
                effects,
                npcRef,
                role,
                infoProvider,
                store,
                player,
                ctx,
                harvestInteraction,
                appliedRoleObserver,
                harvestItemQuantities
        );
    }

    private boolean applyCustomEffectsWithoutOwner(@Nullable String interactionConfigId,
                                                   int interactionIndex,
                                                   @Nonnull InteractionEntry entry,
                                                   Effects effects,
                                                   Ref<EntityStore> npcRef,
                                                   Role role,
                                                   InfoProvider infoProvider,
                                                   Store<EntityStore> store,
                                                   Player player,
                                                   InteractionContextSnapshot ctx,
                                                   boolean harvestInteraction,
                                                   @Nullable Consumer<String> appliedRoleObserver,
                                                   @Nullable Map<String, Integer> harvestItemQuantities) {
        boolean applied = false;
        if (entry instanceof CustomInteraction customInteraction) {
            applied |= applyPresetEffects(
                    interactionConfigId,
                    interactionIndex,
                    customInteraction,
                    npcRef,
                    role,
                    infoProvider,
                    store,
                    player,
                    ctx,
                    harvestInteraction
            );
        }
        if (effects == null) {
            return applied;
        }
        SetRoleEffect setRole = effects.getSetRole();
        if (setRole != null) {
            applied |= applySetRole(
                    setRole, npcRef, role, store, ctx, appliedRoleObserver);
        }
        SetTamedEffect setTamed = effects.getSetTamed();
        if (setTamed != null) {
            applied |= stateEffects.applySetTamed(setTamed, npcRef, store);
        }
        ModifyStatsEffect modifyStats = effects.getModifyStats();
        if (modifyStats != null) {
            applied |= stateEffects.applyModifyStats(modifyStats, npcRef, store);
        }
        SetStateEffect setState = effects.getSetState();
        if (setState != null) {
            applied |= stateEffects.applySetState(setState, npcRef, role, store);
        }
        // A harvest may take a container for its product; every other interaction spends items on the animal.
        ItemChangeReason spentOn = harvestInteraction
                ? ItemChangeReason.ANIMAL_PRODUCT : ItemChangeReason.ANIMAL_CARE;
        String animalRoleId = role == null ? null : role.getRoleName();
        RemoveItemsHandEffect removeItemsHand = effects.getRemoveItemsHand();
        if (removeItemsHand != null) {
            try (ItemChanges.Scope change = ItemChanges.starting(spentOn, animalRoleId)) {
                applied |= inventoryEffects.applyRemoveItemsHand(removeItemsHand, role, ctx, player);
            }
        }
        AddItemsHandEffect addItemsHand = effects.getAddItemsHand();
        if (addItemsHand != null) {
            try (ItemChanges.Scope change = ItemChanges.starting(ItemChangeReason.ANIMAL_PRODUCT, animalRoleId)) {
                applied |= inventoryEffects.applyAddItemsHand(addItemsHand, role, ctx, player);
            }
        }
        RemoveItemsInventoryEffect removeItemsInventory = effects.getRemoveItemsInventory();
        if (removeItemsInventory != null) {
            try (ItemChanges.Scope change = ItemChanges.starting(spentOn, animalRoleId)) {
                applied |= inventoryEffects.applyRemoveItemsInventory(removeItemsInventory, role, ctx, player);
            }
        }
        AddItemInventoryEffect addItemInventory = effects.getAddItemInventory();
        if (addItemInventory != null) {
            try (ItemChanges.Scope change = ItemChanges.starting(ItemChangeReason.ANIMAL_PRODUCT, animalRoleId)) {
                applied |= inventoryEffects.applyAddItemInventory(addItemInventory, role, ctx, player);
            }
        }
        if (Boolean.TRUE.equals(effects.getMount())) {
            applied |= mountEffects.applyMount(npcRef, role, infoProvider, store);
        }
        PlaySoundEffect playSound = effects.getPlaySound();
        if (playSound != null) {
            applied |= presentationEffects.applyPlaySound(playSound, npcRef, store, player);
        }
        SpawnParticlesEffect spawnParticles = effects.getSpawnParticles();
        if (spawnParticles != null) {
            try {
                applied |= presentationEffects.applySpawnParticles(spawnParticles, npcRef, role, store, player, ctx);
            } catch (RuntimeException | LinkageError ex) {
                logNonFatalEffectFailure("spawnParticles", ex);
            }
        }
        DropItemEffect dropItem = effects.getDropItem();
        if (dropItem != null) {
            InteractionInventoryEffects.DropItemOutcome dropOutcome =
                    inventoryEffects.applyDropItem(dropItem, npcRef, role, store, harvestInteraction);
            boolean dropped = dropOutcome.applied();
            applied |= dropped;
            if (dropped && harvestInteraction && harvestItemQuantities != null) {
                mergeQuantities(harvestItemQuantities, dropOutcome.itemQuantities());
            }
        }
        HookEffect hookEffect = effects.getTriggerNpcHook();
        if (hookEffect != null) {
            applied |= hookEffects.applyTriggerNpcHook(hookEffect, npcRef, store, player);
        }
        FloatingTextEffect floatingText = effects.getShowFloatingText();
        if (floatingText != null) {
            applied |= presentationEffects.applyFloatingText(floatingText, npcRef, store, player);
        }
        UiMessageEffect uiMessage = effects.getShowUiMessage();
        if (uiMessage != null) {
            applied |= presentationEffects.applyUiMessage(uiMessage, player);
        }
        applied |= applyConfiguredCustomEffects(
                interactionConfigId,
                interactionIndex,
                effects.getCustom(),
                npcRef,
                role,
                infoProvider,
                store,
                player,
                ctx,
                harvestInteraction
        );
        return applied;
    }

    boolean applyStartTaming(Ref<EntityStore> npcRef,
                             Store<EntityStore> store,
                             Player player,
                             @Nullable String targetRoleId,
                             @Nullable InteractionStateEffects.TameAppliedContinuation continuation) {
        return ownerContinuationEffects.applyStartTaming(npcRef, store, player, targetRoleId, continuation);
    }

    /** The role a SetRole effect in {@code effects} sets, or null when there is none. */
    @Nullable
    String resolveSetRoleId(@Nullable Effects effects, @Nullable Role role, @Nullable InteractionContextSnapshot ctx) {
        SetRoleEffect setRole = effects == null ? null : effects.getSetRole();
        if (setRole == null) {
            return null;
        }
        String roleId = resolveRoleId(setRole.getRole(), setRole.getRoleParam(), role, ctx);
        return roleId == null || roleId.isBlank() ? null : roleId;
    }

    Role resolveLiveRole(Ref<EntityStore> npcRef,
                         Store<EntityStore> store,
                         @Nullable Role fallback) {
        return ownerContinuationEffects.resolveLiveRole(npcRef, store, fallback);
    }

    InteractionContextSnapshot refreshContext(@Nullable Player player, @Nullable Role role) {
        return ownerContinuationEffects.refreshContext(player, role);
    }

    /** Selects and applies the target's own Harvest interaction for a non-recursive chain proc. */
    boolean executeNeutralChainHarvest(
            Ref<EntityStore> npcRef,
            Role role,
            InfoProvider infoProvider,
            Store<EntityStore> store,
            Ref<EntityStore> playerRef,
            Player player
    ) {
        return owner.executeNeutralChainHarvest(npcRef, role, infoProvider, store, playerRef, player);
    }

    boolean applyTameRoleChange(TameInteraction interaction,
                                Ref<EntityStore> npcRef,
                                Role role,
                                Store<EntityStore> store,
                                InteractionContextSnapshot ctx) {
        String roleId = resolveTameRoleId(interaction, role, ctx);
        if (roleId == null || roleId.isBlank()) {
            return false;
        }
        boolean changed = roleChangeEffects.applySetRole(roleId, false, npcRef, role, store);
        if (changed) {
            CompanionProgressionBootstrapService.ensureProgressionComponents(npcRef, store, roleId);
        }
        return changed;
    }

    /**
     * Moves a tamed NPC back onto its tame role when it still runs a role that names a different one.
     *
     * <p>Releases before the life-stage fix could switch a tamed animal back to its wild role. Only a
     * {@code RoleParam} is trusted here, because it is the current role's own statement of what it
     * becomes when tamed; a literal {@code Role} can sit in a config shared with later tamed roles.
     *
     * @return true when a role change was requested
     */
    boolean repairTamedRole(@Nullable TwInteractionConfig config,
                            Ref<EntityStore> npcRef,
                            @Nullable Role role,
                            Store<EntityStore> store,
                            @Nullable InteractionContextSnapshot ctx) {
        if (config == null || role == null || !TamedStateResolver.isTamed(npcRef, store)) {
            return false;
        }
        for (InteractionEntry entry : config.getInteractions()) {
            if (!(entry instanceof TameInteraction tame) || !entry.isEnabled()) {
                continue;
            }
            String roleParam = tame.getRoleParam();
            if (roleParam == null || roleParam.isBlank()) {
                continue;
            }
            String tameRoleId = owner.getRoleStringParam(role, ctx, roleParam);
            if (tameRoleId == null || tameRoleId.isBlank() || tameRoleId.equalsIgnoreCase(role.getRoleName())) {
                continue;
            }
            if (roleChangeEffects.applySetRole(tameRoleId, false, npcRef, role, store)) {
                Tamework plugin = Tamework.getInstance();
                if (plugin != null && plugin.getLogger() != null) {
                    plugin.getLogger().at(Level.INFO).log(
                            "Tamed NPC was still in role %s; moved it to its tame role %s.",
                            role.getRoleName(), tameRoleId);
                }
                return true;
            }
        }
        return false;
    }

    @Nullable
    String resolveTameRoleId(
            @Nullable TameInteraction interaction,
            @Nullable Role role,
            @Nullable InteractionContextSnapshot ctx
    ) {
        return interaction == null
                ? null
                : resolveRoleId(
                        interaction.getRole(), interaction.getRoleParam(), role, ctx);
    }

    private boolean applySetRole(SetRoleEffect effect,
                                 Ref<EntityStore> npcRef,
                                 Role role,
                                 Store<EntityStore> store,
                                 InteractionContextSnapshot ctx) {
        return applySetRole(effect, npcRef, role, store, ctx, null);
    }

    private boolean applySetRole(SetRoleEffect effect,
                                 Ref<EntityStore> npcRef,
                                 Role role,
                                 Store<EntityStore> store,
                                 InteractionContextSnapshot ctx,
                                 @Nullable Consumer<String> appliedRoleObserver) {
        if (effect == null) {
            return false;
        }
        String roleId = resolveRoleId(effect.getRole(), effect.getRoleParam(), role, ctx);
        if (roleId == null || roleId.isBlank()) {
            return false;
        }
        boolean applied = roleChangeEffects.applySetRole(
                roleId, effect.getChangeAppearance(), npcRef, role, store);
        if (applied && appliedRoleObserver != null) {
            appliedRoleObserver.accept(roleId);
        }
        return applied;
    }

    private static void mergeQuantities(Map<String, Integer> target,
                                        Map<String, Integer> additions) {
        if (target == null || additions == null) {
            return;
        }
        for (Map.Entry<String, Integer> entry : additions.entrySet()) {
            String itemId = entry.getKey();
            Integer quantity = entry.getValue();
            if (itemId == null || itemId.isBlank() || quantity == null || quantity <= 0) {
                continue;
            }
            target.merge(itemId, quantity, (left, right) ->
                    (int) Math.min(Integer.MAX_VALUE, (long) left + right));
        }
    }

    private String resolveRoleId(String roleId, String roleParam, Role role, InteractionContextSnapshot ctx) {
        if (roleParam != null && !roleParam.isBlank()) {
            String resolved = owner.getRoleStringParam(role, ctx, roleParam);
            if (resolved != null && !resolved.isBlank()) {
                return resolved;
            }
        }
        return roleId;
    }

    boolean applyFeeding(Ref<EntityStore> npcRef,
                         Store<EntityStore> store,
                         double healAmount,
                         Player player,
                         InteractionContextSnapshot ctx) {
        if (healAmount > 0) {
            stateEffects.applyHeal(npcRef, store, healAmount);
            presentationEffects.showFeedingCombatText(npcRef, store, player, healAmount);
        }
        String heldItemId = ctx != null ? ctx.activeItemId : null;
        CompanionNeedsConsumeService.applyFeedInteractionRefill(
                npcRef,
                store,
                null,
                heldItemId
        );
        CompanionHappinessService.reconcileWithFeedEffects(
                npcRef,
                store,
                null,
                true,
                heldItemId,
                null
        );
        return true;
    }

    boolean applyStartHarvest(Ref<EntityStore> npcRef, Role role, Store<EntityStore> store) {
        return harvestEffects.applyStartHarvest(npcRef, role, store);
    }

    boolean isHarvestCooldownReady(Ref<EntityStore> npcRef,
                                   Role role,
                                   Store<EntityStore> store,
                                   InteractionContextSnapshot ctx) {
        return harvestEffects.isCooldownReady(npcRef, role, store, ctx);
    }

    boolean ensureHarvestCooldownAfterState(Ref<EntityStore> npcRef,
                                            Role role,
                                            Store<EntityStore> store,
                                            InteractionContextSnapshot ctx) {
        return harvestEffects.ensureCooldownAfterState(npcRef, role, store, ctx);
    }

    void logHarvestExecution(String stage,
                             @Nullable String interactionConfigId,
                             int interactionIndex,
                             Role role,
                             InteractionContextSnapshot ctx) {
        harvestEffects.logExecution(stage, interactionConfigId, interactionIndex, role, ctx);
    }

    void logMountExecution(String stage,
                           @Nullable String interactionConfigId,
                           int interactionIndex,
                           Role role,
                           InteractionContextSnapshot ctx) {
        logMountDebug("TameworkMount debug: execution"
                + " stage=" + stage
                + " config=" + text(interactionConfigId)
                + " index=" + interactionIndex
                + " role=" + roleName(role)
                + " held=" + heldItem(ctx));
    }

    HarvestContainerOutcome applyHarvestContainerTransform(Ref<EntityStore> npcRef,
                                                           Store<EntityStore> store,
                                                           Role role,
                                                           Player player,
                                                           InteractionContextSnapshot ctx,
                                                           HusbandryHarvestUseContext.CapturedUse toolUse) {
        HarvestContainerOutcome outcome = harvestEffects.applyContainerTransform(
                npcRef, store, role, player, ctx);
        if (outcome.result != HarvestContainerResult.APPLIED
                || outcome.itemQuantities.isEmpty()) {
            return outcome;
        }
        String productId = outcome.itemQuantities.keySet().iterator().next();
        int baseQuantity = outcome.itemQuantities.getOrDefault(productId, 0);
        HusbandryOutcomeModifiers modifiers = HusbandryYieldResolver.resolveHarvest(
                npcRef, store, role == null ? null : role.getRoleName(), productId,
                toolUse == null ? null : toolUse.tool(), player == null ? null : player.getUuid());
        double bonus = modifiers.toolAuthorized()
                ? (1.0 + HusbandryYieldResolver.harvestYieldBonus(
                        npcRef, store, productId, modifiers,
                        CompanionHarvestBonusService.expectedDropDuplicateYieldBonus(npcRef, store, role)))
                        * (toolUse != null && toolUse.batchCopies() > 0 ? toolUse.batchCopies()
                                : HusbandryYieldResolver.rollBatchCopies(modifiers, ThreadLocalRandom.current()::nextDouble))
                        - 1.0
                : 0.0;
        int requestedCopies = Math.max(0, CompanionOutputService.resolveExpectedQuantity(
                baseQuantity, bonus, ThreadLocalRandom.current()::nextDouble) - baseQuantity);
        // Every extra copy fills another empty container of the kind just used - never one from nothing.
        String emptyContainer = ctx == null ? null : ctx.activeItemId;
        String animalRoleId = role == null ? null : role.getRoleName();
        int spare = takeEmptyContainers(player, animalRoleId, emptyContainer, requestedCopies);
        int committedCopies = inventoryEffects.addOutputCopies(
                player, false, animalRoleId, productId, spare);
        if (committedCopies < spare) {
            inventoryEffects.addOutputCopies(player, true, animalRoleId,
                    emptyContainer, spare - committedCopies);
        }
        if (committedCopies < requestedCopies && !outcome.preserveCooldown) {
            // No spare container for the rest: the animal stays ready to be harvested again instead.
            CompanionHarvestBonusService.markCooldownSkip(npcRef, store);
            outcome = outcome.withPreserveCooldown();
        }
        int resolvedQuantity = Math.max(0, baseQuantity + committedCopies);
        CompanionOutputService.FinalizedOutput converted = HusbandryYieldResolver.applyHarvestConversions(
                CompanionOutputService.finalizeQuantities(Map.of(productId, resolvedQuantity)),
                npcRef, store, role == null ? null : role.getRoleName(),
                toolUse == null ? null : toolUse.tool(),
                player == null ? null : player.getUuid(), ThreadLocalRandom.current()::nextDouble);
        int convertedInput = Math.max(0, resolvedQuantity
                - converted.itemQuantities().getOrDefault(productId, 0));
        LinkedHashMap<String, Integer> convertedOutputs = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : converted.itemQuantities().entrySet()) {
            String itemId = entry.getKey();
            int quantity = entry.getValue() == null ? 0 : entry.getValue();
            if (quantity <= 0 || itemId.equalsIgnoreCase(productId)) {
                continue;
            }
            convertedOutputs.put(itemId, quantity);
        }
        LinkedHashMap<String, Integer> addedOutputs = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : convertedOutputs.entrySet()) {
            int committed = inventoryEffects.addOutputCopies(
                    player, false, animalRoleId, entry.getKey(), entry.getValue());
            if (committed != entry.getValue()) {
                if (committed > 0) {
                    inventoryEffects.removeOutputCopies(player, animalRoleId, entry.getKey(), committed);
                }
                rollbackConvertedOutputs(player, animalRoleId, addedOutputs);
                return outcome.withOutputCopies(productId, committedCopies);
            }
            addedOutputs.put(entry.getKey(), committed);
        }
        int removedInput = inventoryEffects.removeOutputCopies(player, animalRoleId, productId, convertedInput);
        if (removedInput != convertedInput) {
            rollbackConvertedOutputs(player, animalRoleId, addedOutputs);
            return outcome.withOutputCopies(productId, committedCopies);
        }
        LinkedHashMap<String, Integer> committedQuantities = new LinkedHashMap<>(addedOutputs);
        int remaining = converted.itemQuantities().getOrDefault(productId, 0);
        if (remaining > 0) {
            committedQuantities.put(productId, remaining);
        }
        return outcome.withItemQuantities(committedQuantities);
    }

    /** Takes up to {@code wanted} of {@code itemId} from the player's inventory; returns how many it took. */
    private int takeEmptyContainers(Player player, String roleId, String itemId, int wanted) {
        if (itemId == null || itemId.isBlank()) {
            return 0;
        }
        int taken = 0;
        while (taken < wanted && inventoryEffects.removeOutputCopies(player, roleId, itemId, 1) == 1) {
            taken++;
        }
        return taken;
    }

    private void rollbackConvertedOutputs(Player player, String roleId, Map<String, Integer> addedOutputs) {
        for (Map.Entry<String, Integer> entry : addedOutputs.entrySet()) {
            inventoryEffects.removeOutputCopies(player, roleId, entry.getKey(), entry.getValue());
        }
    }

    // Mounts the interacting player using the mount helper.
    boolean applyMount(Ref<EntityStore> npcRef,
                       Role role,
                       InfoProvider infoProvider,
                       Store<EntityStore> store) {
        return mountEffects.applyMount(npcRef, role, infoProvider, store);
    }

    // Cycles the NPC's mode using the shared mode-cycle helper.
    boolean applyToggleMode(ModeStep[] cycle,
                            boolean showFloatingText,
                            boolean showUiMessage,
                            Ref<EntityStore> npcRef,
                            Role role,
                            Store<EntityStore> store,
                            Player player,
                            int requestedStepIndex) {
        return modeCycleEffects.applyToggleMode(cycle, showFloatingText, showUiMessage, npcRef, role, store, player,
                requestedStepIndex);
    }

    List<InteractionModeCycleEffects.CardModeStep> describeModes(ModeStep[] cycle, Ref<EntityStore> npcRef, Role role,
                                                                 Store<EntityStore> store) {
        return modeCycleEffects.describeModes(cycle, npcRef, role, store);
    }

    BreedingInteractionOutcome applyStartBreeding(
            BreedInteraction interaction,
            Ref<EntityStore> npcRef,
            Role role,
            Store<EntityStore> store,
            Player player
    ) {
        return breedingEffects.applyStartBreeding(interaction, npcRef, role, store, player);
    }

    private boolean applyPresetEffects(@Nullable String interactionConfigId,
                                       int interactionIndex,
                                       @Nullable CustomInteraction interaction,
                                       Ref<EntityStore> npcRef,
                                       Role role,
                                       InfoProvider infoProvider,
                                       Store<EntityStore> store,
                                       Player player,
                                       InteractionContextSnapshot ctx,
                                       boolean harvestInteraction) {
        if (interaction == null
                || extensionRuntime == null
                || interaction.getPresetId() == null
                || interaction.getPresetId().isBlank()) {
            return false;
        }
        Optional<InteractionPresetDefinition> preset = extensionRuntime.resolvePreset(interaction.getPresetId());
        if (preset.isEmpty()) {
            return false;
        }
        InteractionEffectContext runtimeContext = buildEffectContext(
                interactionConfigId,
                interactionIndex,
                npcRef,
                role,
                infoProvider,
                store,
                player,
                ctx,
                harvestInteraction
        );
        if (runtimeContext == null) {
            return false;
        }
        boolean applied = false;
        for (InteractionEffectSpec effectSpec : preset.get().effects()) {
            applied |= extensionRuntime.applyEffect(effectSpec, runtimeContext);
        }
        return applied;
    }

    private boolean applyConfiguredCustomEffects(@Nullable String interactionConfigId,
                                                 int interactionIndex,
                                                 @Nullable CustomEffect[] customEffects,
                                                 Ref<EntityStore> npcRef,
                                                 Role role,
                                                 InfoProvider infoProvider,
                                                 Store<EntityStore> store,
                                                 Player player,
                                                 InteractionContextSnapshot ctx,
                                                 boolean harvestInteraction) {
        if (extensionRuntime == null || customEffects == null || customEffects.length == 0) {
            return false;
        }
        InteractionEffectContext runtimeContext = buildEffectContext(
                interactionConfigId,
                interactionIndex,
                npcRef,
                role,
                infoProvider,
                store,
                player,
                ctx,
                harvestInteraction
        );
        if (runtimeContext == null) {
            return false;
        }
        boolean applied = false;
        for (CustomEffect customEffect : customEffects) {
            if (customEffect == null) {
                continue;
            }
            InteractionEffectSpec spec = new InteractionEffectSpec(
                    customEffect.getId(),
                    customEffect.getParam(),
                    toValues(customEffect.getValues()),
                    customEffect.getJsonPayload()
            );
            applied |= extensionRuntime.applyEffect(spec, runtimeContext);
        }
        return applied;
    }

    @Nullable
    private InteractionEffectContext buildEffectContext(@Nullable String interactionConfigId,
                                                        int interactionIndex,
                                                        Ref<EntityStore> npcRef,
                                                        Role role,
                                                        InfoProvider infoProvider,
                                                        Store<EntityStore> store,
                                                        Player player,
                                                        InteractionContextSnapshot ctx,
                                                        boolean harvestInteraction) {
        if (npcRef == null || role == null || store == null) {
            return null;
        }
        return new InteractionEffectContext(
                interactionConfigId,
                interactionIndex,
                npcRef,
                role,
                infoProvider,
                store,
                player,
                ctx != null ? ctx.playerId : null,
                ctx != null ? ctx.activeItemId : null,
                harvestInteraction
        );
    }

    private List<String> toValues(@Nullable String[] values) {
        if (values == null || values.length == 0) {
            return List.of();
        }
        return Arrays.stream(values)
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .toList();
    }

    // Logs and suppresses non-fatal custom effect failures to avoid world-thread crashes.
    private void logNonFatalEffectFailure(String effectName, Throwable error) {
        String message = "TameworkInteract: " + effectName
                + " effect failed; skipping effect to keep interaction flow alive.";
        Tamework instance = Tamework.getInstance();
        if (instance != null && instance.getLogger() != null) {
            if (error == null) {
                instance.getLogger().at(Level.WARNING).log(message);
            } else {
                instance.getLogger().at(Level.WARNING).withCause(error).log(message);
            }
            return;
        }
        owner.logUnsupported(message);
    }

    private void logMountDebug(String message) {
        Tamework instance = Tamework.getInstance();
        if (instance != null && instance.isDebugRideEnabled() && instance.getLogger() != null) {
            instance.getLogger().at(Level.INFO).log(message);
        }
    }

    private static String roleName(@Nullable Role role) {
        String roleName = role != null ? role.getRoleName() : null;
        return roleName != null && !roleName.isBlank() ? roleName : "<null>";
    }

    private static String heldItem(@Nullable InteractionContextSnapshot ctx) {
        return text(ctx != null ? ctx.activeItemId : null);
    }

    private static String text(@Nullable String value) {
        return value != null && !value.isBlank() ? value : "<null>";
    }

    record HarvestCustomEffectsOutcome(boolean applied,
                                       Map<String, Integer> itemQuantities) {
        HarvestCustomEffectsOutcome {
            itemQuantities = Map.copyOf(
                    itemQuantities == null ? Map.of() : itemQuantities);
        }
    }

    enum HarvestContainerResult {
        NOT_CONFIGURED,
        APPLIED,
        FAILED
    }

    static final class HarvestContainerOutcome {
        final HarvestContainerResult result;
        final boolean preserveCooldown;
        final Map<String, Integer> itemQuantities;

        HarvestContainerOutcome(HarvestContainerResult result, boolean preserveCooldown) {
            this(result, preserveCooldown, Map.of());
        }

        HarvestContainerOutcome(HarvestContainerResult result,
                                boolean preserveCooldown,
                                Map<String, Integer> itemQuantities) {
            this.result = result;
            this.preserveCooldown = preserveCooldown;
            this.itemQuantities = Map.copyOf(itemQuantities);
        }

        HarvestContainerOutcome withOutputCopies(String productId, int copies) {
            if (productId == null || productId.isBlank() || copies <= 0) {
                return this;
            }
            LinkedHashMap<String, Integer> quantities = new LinkedHashMap<>(itemQuantities);
            quantities.merge(productId, copies, Integer::sum);
            return new HarvestContainerOutcome(result, preserveCooldown, quantities);
        }

        HarvestContainerOutcome withItemQuantities(Map<String, Integer> quantities) {
            return new HarvestContainerOutcome(result, preserveCooldown, quantities);
        }

        HarvestContainerOutcome withPreserveCooldown() {
            return new HarvestContainerOutcome(result, true, itemQuantities);
        }
    }

}
