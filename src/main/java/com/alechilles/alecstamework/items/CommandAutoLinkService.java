package com.alechilles.alecstamework.items;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.CommandItemRegistry;
import com.alechilles.alecstamework.config.TameworkMetadataKeys;
import com.alechilles.alecstamework.config.assets.TwCommandItemConfig;
import com.alechilles.alecstamework.npc.components.TameworkCommandLinksComponent;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.Inventory;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.inventory.container.CombinedItemContainer;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import org.joml.Vector3d;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Auto-links newly tamed companions to the first applicable command tool in a player's inventory.
 */
public final class CommandAutoLinkService {
    private final CommandItemRegistry registry;
    private final CommandPanelPreferenceService panelPreferenceService;
    private final CommandLinkMutationService linkMutationService;
    private final CommandNpcNameResolver nameResolver;
    private final CommandLinkPolicyService policyService;
    private final CommandItemDisplayResolver displayResolver;

    CommandAutoLinkService(CommandItemRegistry registry,
                           CommandPanelPreferenceService panelPreferenceService,
                           CommandLinkMutationService linkMutationService) {
        this(registry, panelPreferenceService, linkMutationService, null, null, null);
    }

    CommandAutoLinkService(CommandItemRegistry registry,
                           CommandPanelPreferenceService panelPreferenceService,
                           CommandLinkMutationService linkMutationService,
                           CommandNpcNameResolver nameResolver,
                           CommandLinkPolicyService policyService,
                           CommandItemDisplayResolver displayResolver) {
        this.registry = registry;
        this.panelPreferenceService = panelPreferenceService != null
                ? panelPreferenceService
                : new CommandPanelPreferenceService();
        this.linkMutationService = linkMutationService != null
                ? linkMutationService
                : new CommandLinkMutationService(null, null, null);
        this.nameResolver = nameResolver != null ? nameResolver : new CommandNpcNameResolver();
        this.policyService = policyService != null ? policyService : new CommandLinkPolicyService();
        this.displayResolver = displayResolver != null ? displayResolver : new CommandItemDisplayResolver();
    }

    public static CommandAutoLinkResult autoLinkNewlyTamedNpc(@Nullable Player player,
                                                              @Nullable Ref<EntityStore> npcRef,
                                                              @Nullable Store<EntityStore> store) {
        Tamework plugin = Tamework.getInstance();
        CommandItemRegistry registry = plugin != null ? plugin.getCommandItemRegistry() : null;
        if (registry == null) {
            return CommandAutoLinkResult.skipped(null);
        }
        return new CommandAutoLinkService(registry, new CommandPanelPreferenceService(), new CommandLinkMutationService(
                new CommandLinkedNpcRecordStore(),
                new CommandLinkPolicyService(),
                new CommandNpcNameResolver(),
                null,
                plugin.getCompanionQueries()
        )).autoLinkNewlyTamedNpcInternal(player, npcRef, store);
    }

    public static void autoLinkNpcToPreferredTool(@Nullable Player player,
                                                  @Nullable Ref<EntityStore> npcRef,
                                                  @Nullable Store<EntityStore> store,
                                                  @Nullable String preferredToolId) {
        Tamework plugin = Tamework.getInstance();
        CommandItemRegistry registry = plugin != null ? plugin.getCommandItemRegistry() : null;
        if (registry == null) {
            return;
        }
        new CommandAutoLinkService(registry, new CommandPanelPreferenceService(), new CommandLinkMutationService(
                new CommandLinkedNpcRecordStore(),
                new CommandLinkPolicyService(),
                new CommandNpcNameResolver(),
                null,
                plugin.getCompanionQueries()
        )).autoLinkNpcToPreferredToolInternal(player, npcRef, store, preferredToolId);
    }

    private CommandAutoLinkResult autoLinkNewlyTamedNpcInternal(@Nullable Player player,
                                                                @Nullable Ref<EntityStore> npcRef,
                                                                @Nullable Store<EntityStore> store) {
        String animalName = resolveAnimalDisplayName(npcRef, store);
        if (player == null || npcRef == null || !npcRef.isValid() || store == null) {
            return CommandAutoLinkResult.skipped(animalName);
        }
        Inventory inventory = player.getInventory();
        if (inventory == null) {
            return missingToolResult(player, npcRef, store, animalName);
        }
        CombinedItemContainer combined = inventory.getCombinedBackpackStorageHotbarFirst();
        if (combined == null || combined.getCapacity() <= 0) {
            return missingToolResult(player, npcRef, store, animalName);
        }
        List<ToolCandidate> toolCandidates = resolveToolCandidates(combined);
        if (toolCandidates.isEmpty()) {
            return missingToolResult(player, npcRef, store, animalName);
        }
        for (ToolCandidate candidate : toolCandidates) {
            if (candidate != null && tryLinkCandidate(player, store, npcRef, candidate)) {
                return CommandAutoLinkResult.linked(
                        animalName,
                        displayResolver.resolveItemDisplayName(player, candidate.stack().getItemId())
                );
            }
        }
        return CommandAutoLinkResult.failed(animalName);
    }

    private void autoLinkNpcToPreferredToolInternal(@Nullable Player player,
                                                    @Nullable Ref<EntityStore> npcRef,
                                                    @Nullable Store<EntityStore> store,
                                                    @Nullable String preferredToolId) {
        if (preferredToolId == null || preferredToolId.isBlank()) {
            autoLinkNewlyTamedNpcInternal(player, npcRef, store);
            return;
        }
        if (player == null || npcRef == null || !npcRef.isValid() || store == null) {
            return;
        }
        Inventory inventory = player.getInventory();
        if (inventory == null) {
            return;
        }
        CombinedItemContainer combined = inventory.getCombinedBackpackStorageHotbarFirst();
        if (combined == null || combined.getCapacity() <= 0) {
            return;
        }
        List<ToolCandidate> toolCandidates = resolveToolCandidates(combined);
        if (toolCandidates.isEmpty()) {
            return;
        }
        for (ToolCandidate candidate : toolCandidates) {
            if (candidate == null) {
                continue;
            }
            String candidateToolId = candidate.toolId();
            if (candidateToolId == null || !preferredToolId.equals(candidateToolId)) {
                continue;
            }
            syncPreferredCandidate(player, store, npcRef, candidate, preferredToolId);
            break;
        }
    }

    private boolean syncPreferredCandidate(@Nonnull Player player,
                                           @Nonnull Store<EntityStore> store,
                                           @Nonnull Ref<EntityStore> npcRef,
                                           @Nonnull ToolCandidate candidate,
                                           @Nonnull String preferredToolId) {
        TameworkCommandLinksComponent links = store.getComponent(npcRef, TameworkCommandLinksComponent.getComponentType());
        if (links == null || !links.containsToolId(preferredToolId)) {
            return tryLinkCandidate(player, store, npcRef, candidate);
        }
        if (!CommandGenericTargetAuthority.allowsGenericTargetMutation(
                npcRef, store)) {
            return false;
        }
        ItemStack stack = candidate.container().getItemStack(candidate.slot());
        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        UUIDComponent npcUuid = store.getComponent(npcRef, UUIDComponent.getComponentType());
        if (stack == null || stack.isEmpty() || npc == null || npcUuid == null || npcUuid.getUuid() == null) {
            return false;
        }
        TransformComponent transform = store.getComponent(npcRef, TransformComponent.getComponentType());
        Vector3d lastKnown = transform != null ? new Vector3d(transform.getPosition()) : null;
        Vector3d homePosition = links.hasHome() ? links.getHomePosition() : null;
        String displayName = nameResolver.resolveNpcDisplayNameFromComponents(npcRef, store);
        String nameKey = nameResolver.resolveNpcNameKey(npc);
        String roleId = policyService.resolveRoleId(npc);
        ItemStack updated = linkMutationService.upsertLinkedNpcRecord(
                stack,
                npcUuid.getUuid(),
                lastKnown,
                linkMutationService.resolveWorldName(store, player.getWorld()),
                homePosition,
                displayName,
                nameKey,
                roleId
        );
        if (updated == null || updated == stack) {
            return false;
        }
        candidate.container().setItemStackForSlot(candidate.slot(), updated);
        return true;
    }

    private List<ToolCandidate> resolveToolCandidates(CombinedItemContainer combined) {
        ArrayList<ToolCandidate> candidates = new ArrayList<>();
        for (short slot = 0; slot < combined.getCapacity(); slot++) {
            ItemStack stack = combined.getItemStack(slot);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            TwCommandItemConfig config = registry != null ? registry.get(stack.getItemId()) : null;
            if (config == null || config.usesBondedCompanionRoster() || config.usesOwnerCommandFamilyRoster()) {
                continue;
            }
            if (!config.isEnabled()) {
                continue;
            }
            if (!panelPreferenceService.resolveAutoLinkEnabled(stack)) {
                continue;
            }
            String toolId = stack.getFromMetadataOrNull(TameworkMetadataKeys.COMMAND_TOOL_ID, Codec.STRING);
            candidates.add(new ToolCandidate(combined, slot, stack, toolId, config));
        }
        return candidates;
    }

    private boolean tryLinkCandidate(@Nonnull Player player,
                                     @Nonnull Store<EntityStore> store,
                                     @Nonnull Ref<EntityStore> npcRef,
                                     @Nonnull ToolCandidate candidate) {
        ItemStack stack = candidate.container().getItemStack(candidate.slot());
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        TwCommandItemConfig config = registry != null ? registry.get(stack.getItemId()) : candidate.config();
        if (config == null || !config.isEnabled()) {
            return false;
        }
        ToolResolution resolution = ensureToolId(stack, candidate.toolId());
        if (resolution.changed()) {
            candidate.container().setItemStackForSlot(candidate.slot(), resolution.stack());
            stack = resolution.stack();
        }
        LinkToggleResult result = linkMutationService.tryToggleLink(
                player,
                store,
                npcRef,
                resolution.toolId(),
                config,
                stack,
                (livePlayer, liveStore, liveTarget) -> {
                    ItemStack current = candidate.container().getItemStack(candidate.slot());
                    if (current == null || current.isEmpty()) {
                        return;
                    }
                    String currentToolId = current.getFromMetadataOrNull(
                            TameworkMetadataKeys.COMMAND_TOOL_ID,
                            Codec.STRING
                    );
                    if (!resolution.toolId().equals(currentToolId)) {
                        return;
                    }
                    LinkToggleResult deferred = linkMutationService.tryToggleLink(
                            livePlayer,
                            liveStore,
                            liveTarget,
                            resolution.toolId(),
                            config,
                            current,
                            null
                    );
                    if (deferred.toggled && deferred.linked && deferred.updatedItem != null) {
                        candidate.container().setItemStackForSlot(
                                candidate.slot(),
                                deferred.updatedItem
                        );
                    }
                }
        );
        if (result != null && result.pending) {
            return false;
        }
        if (result == null || !result.toggled || !result.linked || result.updatedItem == null) {
            return false;
        }
        candidate.container().setItemStackForSlot(candidate.slot(), result.updatedItem);
        return true;
    }

    private CommandAutoLinkResult missingToolResult(@Nullable Player player,
                                                    @Nullable Ref<EntityStore> npcRef,
                                                    @Nullable Store<EntityStore> store,
                                                    @Nullable String animalName) {
        ApplicableToolDisplay missing = resolveFirstApplicableToolDisplay(player, npcRef, store);
        return CommandAutoLinkResult.noApplicableTool(
                animalName,
                missing.commandItemName(),
                missing.craftingStationName()
        );
    }

    private ApplicableToolDisplay resolveFirstApplicableToolDisplay(@Nullable Player player,
                                                                    @Nullable Ref<EntityStore> npcRef,
                                                                    @Nullable Store<EntityStore> store) {
        if (registry == null) {
            return new ApplicableToolDisplay(
                    displayResolver.resolveItemDisplayName(player, null),
                    displayResolver.resolveCraftingStationDisplayName(player)
            );
        }
        String roleId = resolveRoleId(npcRef, store);
        for (TwCommandItemConfig config : registry.snapshot().values()) {
            if (config == null || config.usesBondedCompanionRoster() || config.usesOwnerCommandFamilyRoster()
                    || !config.isEnabled() || !config.isLinkEnabled()) {
                continue;
            }
            if (!policyService.isRoleAllowed(roleId, config, true)) {
                continue;
            }
            return new ApplicableToolDisplay(
                    displayResolver.resolveItemDisplayName(player, firstItemId(config)),
                    displayResolver.resolveCraftingStationDisplayName(player)
            );
        }
        return new ApplicableToolDisplay(
                displayResolver.resolveItemDisplayName(player, null),
                displayResolver.resolveCraftingStationDisplayName(player)
        );
    }

    @Nullable
    private String resolveAnimalDisplayName(@Nullable Ref<EntityStore> npcRef, @Nullable Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        return nameResolver.resolveNpcDisplayNameFromComponents(npcRef, store);
    }

    @Nullable
    private String resolveRoleId(@Nullable Ref<EntityStore> npcRef, @Nullable Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        return policyService.resolveRoleId(npc);
    }

    @Nullable
    private static String firstItemId(@Nullable TwCommandItemConfig config) {
        if (config == null || config.getItemIds() == null) {
            return null;
        }
        for (String itemId : config.getItemIds()) {
            if (itemId != null && !itemId.isBlank()) {
                return itemId;
            }
        }
        return null;
    }

    private ToolResolution ensureToolId(@Nonnull ItemStack stack, @Nullable String toolId) {
        if (toolId != null && !toolId.isBlank()) {
            return new ToolResolution(stack, toolId, false);
        }
        String generated = UUID.randomUUID().toString();
        return new ToolResolution(
                stack.withMetadata(TameworkMetadataKeys.COMMAND_TOOL_ID, Codec.STRING, generated),
                generated,
                true
        );
    }

    private record ToolCandidate(@Nonnull CombinedItemContainer container,
                                 short slot,
                                 @Nonnull ItemStack stack,
                                 @Nullable String toolId,
                                 @Nonnull TwCommandItemConfig config) {
    }

    private record ToolResolution(@Nonnull ItemStack stack,
                                  @Nonnull String toolId,
                                  boolean changed) {
    }

    private record ApplicableToolDisplay(@Nonnull String commandItemName,
                                         @Nonnull String craftingStationName) {
    }
}
