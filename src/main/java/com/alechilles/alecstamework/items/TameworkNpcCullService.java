package com.alechilles.alecstamework.items;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.api.HusbandryToolContext;
import com.alechilles.alecstamework.api.internal.HusbandryYieldResolver;
import com.alechilles.alecstamework.activity.ActivityRuntime;
import com.alechilles.alecstamework.companion.flow.ReleaseFlow;
import com.alechilles.alecstamework.companion.live.TameworkCompanionComponent;
import com.alechilles.alecstamework.companion.runtime.CompanionQueries;
import com.alechilles.alecstamework.config.CommandItemRegistry;
import com.alechilles.alecstamework.config.TameworkMetadataKeys;
import com.alechilles.alecstamework.config.assets.TwCommandItemConfig;
import com.alechilles.alecstamework.inventory.PlayerInventoryAccess;
import com.alechilles.alecstamework.npc.components.TameworkCommandLinksComponent;
import com.alechilles.alecstamework.npc.components.TameworkOwnerComponent;
import com.alechilles.alecstamework.npc.progression.CompanionRoleIdResolver;
import com.alechilles.alecstamework.runtime.dispatch.LeaseBoundWorldDispatcher;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.gameplay.DeathConfig;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletionStage;
import javax.annotation.Nullable;

/** Applies one authorized companion cull on the current world thread. */
public final class TameworkNpcCullService {
    private static final float CULL_DAMAGE_AMOUNT = 2.1474836E9F;
    private static final long ITEM_USE_MAX_AGE_NANOS = 120_000_000_000L;
    private static final int MAX_PENDING_ITEM_USES = 256;
    private static final ConcurrentHashMap<CullUseKey, CapturedItemUse> PENDING_ITEM_USES = new ConcurrentHashMap<>();

    enum Outcome {
        CULLED,
        QUEUED,
        DENIED,
        UNAVAILABLE
    }

    private final TameworkCullEligibility eligibility;
    private final CommandItemRegistry registry;
    private final CommandLinkMutationService linkMutationService;
    private final CullTerminalOwnerReleaseService.Port terminalOwnerRelease;

    TameworkNpcCullService(TameworkCullEligibility eligibility,
                           @Nullable CommandItemRegistry registry,
                           CommandLinkMutationService linkMutationService) {
        this(eligibility, registry, linkMutationService, (ReleaseFlow) null, null);
    }

    TameworkNpcCullService(TameworkCullEligibility eligibility,
                           @Nullable CommandItemRegistry registry,
                           CommandLinkMutationService linkMutationService,
                           @Nullable ReleaseFlow releaseFlow,
                           @Nullable CompanionQueries companions) {
        this(eligibility, registry, linkMutationService,
                CullTerminalOwnerReleaseService.from(releaseFlow, companions));
    }

    TameworkNpcCullService(TameworkCullEligibility eligibility,
                           @Nullable CommandItemRegistry registry,
                           CommandLinkMutationService linkMutationService,
                           CullTerminalOwnerReleaseService.Port terminalOwnerRelease) {
        this.eligibility = eligibility;
        this.registry = registry;
        this.linkMutationService = linkMutationService;
        this.terminalOwnerRelease = terminalOwnerRelease == null
                ? CullTerminalOwnerReleaseService.from(null, null)
                : terminalOwnerRelease;
    }

    /** Checks item-interaction eligibility while its context is still active. */
    public static boolean canCullFromItemInteraction(
            @Nullable Player player,
            @Nullable Ref<EntityStore> target,
            @Nullable ComponentAccessor<EntityStore> components,
            boolean requireOwner,
            boolean requireTamed
    ) {
        return canCullFromItemInteraction(player, target, components, requireOwner, requireTamed, null);
    }

    /** Checks item-interaction eligibility while its context is still active. */
    public static boolean canCullFromItemInteraction(
            @Nullable Player player,
            @Nullable Ref<EntityStore> target,
            @Nullable ComponentAccessor<EntityStore> components,
            boolean requireOwner,
            boolean requireTamed,
            @Nullable HusbandryToolContext tool
    ) {
        if (player == null || target == null || !target.isValid()
                || components == null
                || components.getComponent(
                target, NPCComponent.getComponentType()) == null) {
            return false;
        }
        if (!new TameworkCullEligibility(new CommandLinkPolicyService())
                .allows(player.getUuid(), requireOwner, requireTamed,
                        target, components)) {
            return false;
        }
        return true;
    }

    /** Culls a target from a registered item interaction. */
    public static boolean cullFromItemInteraction(
            @Nullable Player player,
            @Nullable Ref<EntityStore> target,
            @Nullable Store<EntityStore> store,
            boolean requireOwner,
            boolean requireTamed
    ) {
        return cullFromItemInteraction(player, target, store, requireOwner, requireTamed, null);
    }

    /** Culls through the durable release path while retaining the item that authorized the action. */
    public static boolean cullFromItemInteraction(
            @Nullable Player player,
            @Nullable Ref<EntityStore> target,
            @Nullable Store<EntityStore> store,
            boolean requireOwner,
            boolean requireTamed,
            @Nullable HusbandryToolContext tool
    ) {
        return cullFromItemInteraction(player, target, store, requireOwner, requireTamed, tool,
                player == null ? (byte) -1 : PlayerInventoryAccess.getActiveHotbarSlot(player));
    }

    /** Culls with the item snapshot and hotbar-slot hint captured by the interaction boundary. */
    public static boolean cullFromItemInteraction(
            @Nullable Player player,
            @Nullable Ref<EntityStore> target,
            @Nullable Store<EntityStore> store,
            boolean requireOwner,
            boolean requireTamed,
            @Nullable HusbandryToolContext tool,
            byte capturedHotbarSlot
    ) {
        NPCComponent npc = store == null || target == null || !target.isValid()
                ? null : store.getComponent(target, NPCComponent.getComponentType());
        if (npc == null || !HusbandryYieldResolver.resolveCull(
                target, store, npc.getRoleName(), null, tool,
                player == null ? null : player.getUuid()).toolAuthorized()) {
            return false;
        }
        String roleId = CompanionRoleIdResolver.resolveRoleId(target, store);
        CullRewardService.PreparedOutcome preparedRewards = CullRewardService.prepareManaged(
                target, store, roleId, tool, player == null ? null : player.getUuid());
        CapturedItemUse use = CapturedItemUse.capture(
                player == null ? null : player.getUuid(), tool, capturedHotbarSlot, preparedRewards);
        CullUseKey key = CullUseKey.from(player == null ? null : player.getUuid(), target, store);
        if (key != null) {
            prunePendingItemUses();
            PENDING_ITEM_USES.put(key, use);
        }
        Tamework plugin = Tamework.getInstance();
        CommandItemFeatureHandler handler = plugin == null
                ? null : plugin.getCommandItemFeatureHandler();
        boolean accepted = handler != null && handler.cullFromItemInteraction(
                player, target, store, requireOwner, requireTamed
        );
        if (!accepted && key != null) {
            PENDING_ITEM_USES.remove(key);
        }
        return accepted;
    }

    Outcome cull(@Nullable Player player,
                 @Nullable Ref<EntityStore> target,
                 @Nullable Store<EntityStore> store,
                 boolean requireOwner,
                 boolean requireTamed) {
        return cull(player, target, store, requireOwner, requireTamed, false);
    }

    /**
     * Culls a target chosen from the command menu. A managed-cull family pays its managed
     * rewards with no tool, as a knife cull does, and publishes the cull activity; any other
     * target keeps its normal death drops.
     */
    Outcome cullFromCommandMenu(@Nullable Player player,
                                @Nullable Ref<EntityStore> target,
                                @Nullable Store<EntityStore> store,
                                boolean requireOwner,
                                boolean requireTamed) {
        if (player == null || target == null || !target.isValid() || store == null) {
            return Outcome.UNAVAILABLE;
        }
        String roleId = CompanionRoleIdResolver.resolveRoleId(target, store);
        if (!ActivityRuntime.hasManagedCullRewards(roleId)) {
            return cull(player, target, store, requireOwner, requireTamed, false);
        }
        CullRewardService.PreparedOutcome preparedRewards = CullRewardService.prepareManaged(
                target, store, roleId, null, player.getUuid());
        CullUseKey key = CullUseKey.from(player.getUuid(), target, store);
        if (key != null) {
            prunePendingItemUses();
            PENDING_ITEM_USES.put(key, CapturedItemUse.capture(
                    player.getUuid(), null, (byte) -1, preparedRewards));
        }
        Outcome outcome = cull(player, target, store, requireOwner, requireTamed, true);
        if (outcome != Outcome.CULLED && outcome != Outcome.QUEUED && key != null) {
            PENDING_ITEM_USES.remove(key);
        }
        return outcome;
    }

    /** Culls an item-interaction target after durable capacity release. */
    Outcome cullWithManagedRewards(@Nullable Player player,
                                   @Nullable Ref<EntityStore> target,
                                   @Nullable Store<EntityStore> store,
                                   boolean requireOwner,
                                   boolean requireTamed) {
        return cull(player, target, store, requireOwner, requireTamed, true);
    }

    private Outcome cull(@Nullable Player player,
                         @Nullable Ref<EntityStore> target,
                         @Nullable Store<EntityStore> store,
                         boolean requireOwner,
                         boolean requireTamed,
                         boolean managedRewards) {
        if (player == null || target == null || !target.isValid() || store == null) {
            return Outcome.UNAVAILABLE;
        }
        NPCComponent npc = store.getComponent(target, NPCComponent.getComponentType());
        if (npc == null) {
            return Outcome.UNAVAILABLE;
        }
        if (!eligibility.allows(player.getUuid(), requireOwner, requireTamed,
                target, store)) {
            return Outcome.DENIED;
        }
        UUID targetUuid = npcUuid(target, store);
        if (targetUuid == null) {
            return Outcome.UNAVAILABLE;
        }
        UUID targetOwnerUuid = targetOwnerUuid(target, store);
        // An owned target, roster member or not, has one companion record. Releasing it frees
        // its population and roster place, so there is no separate roster row to unlink.
        if (targetOwnerUuid != null) {
            World world = player.getWorld();
            UUID actorUuid = player.getUuid();
            return queueCullAfterTerminalRelease(
                    world, actorUuid, targetUuid, targetOwnerUuid,
                    managedRewards
            );
        }
        return applyCull(
                player, player.getUuid(), player.getUuid(), target, store, managedRewards, false
        );
    }

    private Outcome queueCullAfterTerminalRelease(
            @Nullable World world,
            @Nullable UUID actorUuid,
            UUID targetUuid,
            UUID targetOwnerUuid,
            boolean managedRewards
    ) {
        if (world == null || !world.isAlive() || actorUuid == null) {
            return Outcome.UNAVAILABLE;
        }
        CompletionStage<CullTerminalOwnerReleaseService.Outcome> stage =
                terminalOwnerRelease.release(targetOwnerUuid, targetUuid);
        if (stage == null) {
            return Outcome.UNAVAILABLE;
        }
        stage.whenComplete((outcome, failure) -> {
            if (failure == null
                    && (outcome == CullTerminalOwnerReleaseService.Outcome.RELEASED
                    || outcome == CullTerminalOwnerReleaseService.Outcome.NOT_TRACKED)) {
                LeaseBoundWorldDispatcher.execute(world, () -> applyDeferredCull(
                        world, actorUuid, targetOwnerUuid, targetUuid, managedRewards, true
                ));
            } else {
                CommandUiCurrentWorldDispatcher.production().dispatch(actorUuid, (playerRef, store) -> {
                    Player current = store.getComponent(playerRef, Player.getComponentType());
                    if (current != null) new com.alechilles.alecstamework.ui.TameworkUiMessageService()
                            .showKey(current, com.hypixel.hytale.protocol.packets.interface_.NotificationStyle.Warning,
                                    "tamework.ui.notifications.command.cull.unavailable");
                });
            }
        });
        return Outcome.QUEUED;
    }

    private void applyDeferredCull(
            World world,
            UUID actorUuid,
            UUID targetOwnerUuid,
            UUID targetUuid,
            boolean managedRewards,
            boolean companionReleased
    ) {
        if (world.getEntityStore() == null) {
            return;
        }
        Store<EntityStore> store = world.getEntityStore().getStore();
        Ref<EntityStore> target = world.getEntityRef(targetUuid);
        NPCComponent npc = store == null || target == null || !target.isValid()
                ? null : store.getComponent(target, NPCComponent.getComponentType());
        if (npc == null || !targetUuid.equals(npcUuid(target, store))
                || !CommandGenericTargetAuthority.allowsGenericTargetMutation(
                target, store)) {
            return;
        }
        WorldPlayerResolver.ResolvedPlayer resolved =
                WorldPlayerResolver.resolve(world, actorUuid);
        Player player = resolved == null ? null : resolved.player();
        applyCull(player, actorUuid, targetOwnerUuid, target, store, managedRewards, companionReleased);
    }

    @Nullable
    private static UUID targetOwnerUuid(
            Ref<EntityStore> target,
            Store<EntityStore> store
    ) {
        ComponentType<EntityStore, TameworkOwnerComponent> ownerType =
                TameworkOwnerComponent.getComponentType();
        TameworkOwnerComponent owner = ownerType == null ? null
                : store.getComponent(target, ownerType);
        return owner == null ? null : owner.getOwnerId();
    }

    /**
     * @param actorUuid the player doing the cull; a manager with shared access may not be the owner
     * @param ownerUuid the companion's owner before the cull released it, for the activity
     */
    private Outcome applyCull(
            @Nullable Player player,
            @Nullable UUID actorUuid,
            @Nullable UUID ownerUuid,
            Ref<EntityStore> target,
            Store<EntityStore> store,
            boolean managedRewards,
            boolean companionReleased
    ) {
        ComponentType<EntityStore, DeathComponent> deathType =
                resolveDeathComponentType();
        if (deathType != null
                && store.getComponent(target, deathType) != null) {
            return Outcome.UNAVAILABLE;
        }
        DamageCause cause = DamageCause.COMMAND != null
                ? DamageCause.COMMAND : DamageCause.PHYSICAL;
        if (cause == null) {
            return Outcome.UNAVAILABLE;
        }
        NPCComponent npc = store.getComponent(target, NPCComponent.getComponentType());
        UUID targetNpcUuid = npc == null ? null : npcUuid(target, store);
        String roleId = managedRewards
                ? CompanionRoleIdResolver.resolveRoleId(target, store) : null;
        CapturedItemUse itemUse = consumeItemUse(actorUuid, target, store);
        CullRewardService.Outcome rewards = managedRewards
                ? CullRewardService.apply(itemUse.preparedRewards(), target, store, roleId)
                : CullRewardService.Outcome.unavailable();
        unlinkCommandTarget(target, store);
        removeCommandToolRecords(player, targetNpcUuid);
        if (companionReleased) {
            removeCompanionStamp(target, store);
        }
        DeathComponent.tryAddComponent(
                store,
                target,
                new Damage(Damage.NULL_SOURCE, cause, CULL_DAMAGE_AMOUNT)
        );
        DeathComponent death = deathType == null ? null
                : store.getComponent(target, deathType);
        if (rewards.domesticDropsApplied() && death != null) {
            death.setItemsLossMode(DeathConfig.ItemsLossMode.NONE);
        }
        if (rewards.domesticDropsApplied() && !rewards.itemQuantities().isEmpty()) {
            applyItemUseWear(player, itemUse, rewards.toolWearMultiplier());
        }
        if (managedRewards) {
            ActivityRuntime.publishCull(
                    UUID.randomUUID(),
                    roleId,
                    ownerUuid,
                    targetNpcUuid,
                    rewards.itemQuantities(),
                    itemUse.tool().present() ? itemUse.tool() : null,
                    itemUse.tool().present() ? itemUse.actorId() : actorUuid,
                    rewards.ageStage()
            );
        }
        return Outcome.CULLED;
    }

    @Nullable
    private static ComponentType<EntityStore, DeathComponent>
            resolveDeathComponentType() {
        try {
            return DeathComponent.getComponentType();
        } catch (NullPointerException unavailableComponentRegistry) {
            return null;
        }
    }

    @Nullable
    private static CapturedItemUse consumeItemUse(@Nullable UUID actorUuid,
                                                   @Nullable Ref<EntityStore> target,
                                                   @Nullable Store<EntityStore> store) {
        CullUseKey key = CullUseKey.from(actorUuid, target, store);
        CapturedItemUse use = key == null ? null : PENDING_ITEM_USES.remove(key);
        return use == null ? CapturedItemUse.empty() : use;
    }

    private static void applyItemUseWear(@Nullable Player player,
                                         @Nullable CapturedItemUse use,
                                         double multiplier) {
        if (player == null || use == null || !use.tool().present() || use.hotbarSlot() < 0
                || !Double.isFinite(multiplier) || multiplier <= 0.0) {
            return;
        }
        ItemContainer hotbar = PlayerInventoryAccess.getHotbar(player);
        if (hotbar == null) {
            return;
        }
        short slot = findMatchingHotbarSlot(hotbar, use);
        if (slot < 0) {
            return;
        }
        ItemStack current = hotbar.getItemStack(slot);
        hotbar.setItemStackForSlot(slot, current.withIncreasedDurability(-multiplier));
    }

    /** Clears bounded item-use state when the Tamework runtime unloads. */
    public static void clearPendingItemUses() {
        PENDING_ITEM_USES.clear();
    }

    private static void prunePendingItemUses() {
        long now = System.nanoTime();
        PENDING_ITEM_USES.entrySet().removeIf(entry -> entry.getValue().expired(now));
        if (PENDING_ITEM_USES.size() > MAX_PENDING_ITEM_USES) {
            int surplus = PENDING_ITEM_USES.size() - MAX_PENDING_ITEM_USES;
            for (CullUseKey key : PENDING_ITEM_USES.keySet()) {
                if (surplus-- <= 0) {
                    break;
                }
                PENDING_ITEM_USES.remove(key);
            }
        }
    }

    private static String fingerprint(ItemStack stack) {
        return stack.getItemId() + "\u001f" + stack.getMaxDurability() + "\u001f"
                + (stack.getMetadata() == null ? "" : stack.getMetadata().toJson());
    }

    private static String fingerprint(HusbandryToolContext tool) {
        return tool == null ? "" : tool.itemId() + "\u001f" + tool.maxDurability() + "\u001f"
                + (tool.metadata() == null ? "" : tool.metadata().toJson());
    }

    private static short findMatchingHotbarSlot(ItemContainer hotbar, CapturedItemUse use) {
        if (use.hotbarSlot() >= 0 && use.hotbarSlot() < hotbar.getCapacity()) {
            ItemStack current = hotbar.getItemStack(use.hotbarSlot());
            if (matchesCapturedTool(current, use)) {
                return use.hotbarSlot();
            }
        }
        for (short slot = 0; slot < hotbar.getCapacity(); slot++) {
            ItemStack current = hotbar.getItemStack(slot);
            if (matchesCapturedTool(current, use)) {
                return slot;
            }
        }
        return -1;
    }

    private static boolean matchesCapturedTool(@Nullable ItemStack current, CapturedItemUse use) {
        return current != null && !current.isEmpty() && current.getMaxDurability() > 0.0
                && use.fingerprint().equals(fingerprint(current));
    }

    private record CullUseKey(UUID playerId, UUID targetId) {
        @Nullable
        static CullUseKey from(@Nullable UUID playerId,
                               @Nullable Ref<EntityStore> target,
                               @Nullable ComponentAccessor<EntityStore> components) {
            if (playerId == null || target == null || components == null || !target.isValid()) {
                return null;
            }
            NPCComponent npc = components.getComponent(target, NPCComponent.getComponentType());
            UUID targetId = npc == null ? null : npcUuid(target, components);
            return targetId == null ? null : new CullUseKey(playerId, targetId);
        }
    }

    @Nullable
    private static UUID npcUuid(Ref<EntityStore> target, ComponentAccessor<EntityStore> components) {
        UUIDComponent uuid = components.getComponent(target, UUIDComponent.getComponentType());
        return uuid == null ? null : uuid.getUuid();
    }

    private record CapturedItemUse(UUID actorId, HusbandryToolContext tool, byte hotbarSlot,
                                   String fingerprint, CullRewardService.PreparedOutcome preparedRewards,
                                   long startedAtNanos) {
        static CapturedItemUse capture(@Nullable UUID actorId, @Nullable HusbandryToolContext tool,
                                       byte hotbarSlot,
                                       @Nullable CullRewardService.PreparedOutcome preparedRewards) {
            HusbandryToolContext safe = tool == null
                    ? new HusbandryToolContext(null, 0, 0.0, 0.0, null) : tool;
            return new CapturedItemUse(actorId, safe, hotbarSlot,
                    TameworkNpcCullService.fingerprint(safe),
                    preparedRewards == null ? CullRewardService.PreparedOutcome.unavailable() : preparedRewards,
                    System.nanoTime());
        }

        static CapturedItemUse empty() {
            return new CapturedItemUse(null, new HusbandryToolContext(null, 0, 0.0, 0.0, null),
                    (byte) -1, "", CullRewardService.PreparedOutcome.unavailable(), 0L);
        }

        boolean expired(long now) {
            return startedAtNanos > 0L && now - startedAtNanos > ITEM_USE_MAX_AGE_NANOS;
        }
    }

    /**
     * Removes the link component before death systems observe the target.
     *
     * <p>An empty link component still marks an NPC as a persistent command
     * companion. Removing it prevents culling from creating a revivable
     * dormant profile.</p>
     */
    /**
     * A culled companion's record is already RELEASED and its body unregistered, so the body is
     * no longer a companion. Removing the stamp lets the cull death drop items: revivable drop
     * suppression keys on the stamp and stays for real deaths (spec 8.6). World thread only.
     */
    private static void removeCompanionStamp(Ref<EntityStore> target,
                                             Store<EntityStore> store) {
        ComponentType<EntityStore, TameworkCompanionComponent> stampType =
                TameworkCompanionComponent.getComponentType();
        if (stampType != null && store.getComponent(target, stampType) != null) {
            store.removeComponent(target, stampType);
        }
    }

    private void unlinkCommandTarget(Ref<EntityStore> target,
                                     Store<EntityStore> store) {
        ComponentType<EntityStore, TameworkCommandLinksComponent> linksType =
                TameworkCommandLinksComponent.getComponentType();
        if (linksType == null || store.getComponent(target, linksType) == null) {
            return;
        }
        store.removeComponent(target, linksType);
    }

    private void removeCommandToolRecords(@Nullable Player player,
                                          @Nullable UUID npcUuid) {
        if (player == null || registry == null || npcUuid == null
                || linkMutationService == null) {
            return;
        }
        ItemContainer hotbar = PlayerInventoryAccess.getHotbar(player);
        if (hotbar == null) {
            return;
        }
        short capacity = hotbar.getCapacity();
        for (short slot = 0; slot < capacity; slot++) {
            ItemStack stack = hotbar.getItemStack(slot);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            String toolId = stack.getFromMetadataOrNull(
                    TameworkMetadataKeys.COMMAND_TOOL_ID,
                    Codec.STRING
            );
            if (toolId == null || toolId.isBlank()) {
                continue;
            }
            TwCommandItemConfig config = registry.get(stack.getItemId());
            if (!CommandGenericTargetAuthority.allowsGenericCullRepair(
                    stack, config)) {
                continue;
            }
            ItemStack updated = linkMutationService.removeLinkedNpcRecord(stack, npcUuid);
            if (updated != stack) {
                hotbar.setItemStackForSlot(slot, updated);
            }
        }
    }
}
