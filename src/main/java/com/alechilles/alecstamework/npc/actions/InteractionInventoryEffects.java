package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.api.internal.ItemChanges;
import com.alechilles.alecstamework.api.itemchange.ItemChangeReason;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.AddItemInventoryEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.AddItemsHandEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.DropItemEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.ItemQuantity;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.RemoveItemsHandEffect;
import com.alechilles.alecstamework.config.assets.TwInteractionConfig.RemoveItemsInventoryEffect;
import com.alechilles.alecstamework.inventory.PlayerInventoryAccess;
import com.alechilles.alecstamework.output.CompanionOutputService;
import com.alechilles.alecstamework.api.HusbandryOutcomeModifiers;
import com.alechilles.alecstamework.api.internal.HusbandryYieldResolver;
import com.hypixel.hytale.assetstore.map.DefaultAssetMap;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.asset.type.item.config.ItemDrop;
import com.hypixel.hytale.server.core.asset.type.item.config.ItemDropList;
import com.hypixel.hytale.server.core.asset.type.item.config.container.ItemDropContainer;
import com.hypixel.hytale.server.core.entity.ItemUtils;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.Inventory;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.CombinedItemContainer;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackTransaction;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.role.Role;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/**
 * Applies inventory-related interaction effects and item drops. The caller starts the item change of the
 * {@code applyAdd} and {@code applyRemove} methods.
 */
final class InteractionInventoryEffects {
    private final ActionTameworkInteract owner;

    // Builds inventory effects for interaction entries.
    InteractionInventoryEffects(ActionTameworkInteract owner) {
        this.owner = owner;
    }

    // Removes items from the player's active hotbar slot.
    boolean applyRemoveItemsHand(RemoveItemsHandEffect effect,
                                 Role role,
                                 InteractionContextSnapshot ctx,
                                 Player player) {
        if (effect == null || player == null) {
            return false;
        }
        String[] allowedItems = resolveHandItems(effect, role, ctx);
        if (allowedItems != null && allowedItems.length > 0 && !owner.isHeldItemInList(allowedItems, ctx)) {
            return false;
        }
        int quantity = effect.getQuantity() != null ? effect.getQuantity() : 1;
        return InteractionItemConsumption.removeHeldItemQuantity(player, quantity);
    }

    // Adds items to the player's active hotbar slot when possible.
    boolean applyAddItemsHand(AddItemsHandEffect effect,
                              Role role,
                              InteractionContextSnapshot ctx,
                              Player player) {
        if (effect == null || player == null) {
            return false;
        }
        ItemQuantity[] items = resolveItemQuantities(effect.getItems(), effect.getItemsParam(), role, ctx);
        if (items == null || items.length == 0) {
            return false;
        }
        Inventory inventory = player.getInventory();
        if (inventory == null) {
            return false;
        }
        ItemContainer hotbar = PlayerInventoryAccess.getHotbar(player);
        CombinedItemContainer combined = resolveInventoryContainer(player);
        byte activeSlot = PlayerInventoryAccess.getActiveHotbarSlot(player);
        if (activeSlot < 0) {
            return false;
        }
        boolean applied = false;
        for (ItemQuantity item : items) {
            if (item == null || item.getItem() == null || item.getItem().isBlank()) {
                continue;
            }
            int quantity = item.getQuantity() != null ? item.getQuantity() : 1;
            if (quantity <= 0) {
                continue;
            }
            boolean placed = tryAddToHotbarSlot(hotbar, activeSlot, item.getItem(), quantity);
            if (!placed && combined != null) {
                ItemStackTransaction transaction = combined.addItemStack(new ItemStack(item.getItem(), quantity));
                if (transaction != null) {
                    ItemStack remainder = transaction.getRemainder();
                    if (remainder == null || remainder.isEmpty()) {
                        placed = true;
                    }
                }
            }
            applied |= placed;
        }
        return applied;
    }

    // Removes items from the player's inventory container.
    boolean applyRemoveItemsInventory(RemoveItemsInventoryEffect effect,
                                      Role role,
                                      InteractionContextSnapshot ctx,
                                      Player player) {
        if (effect == null || player == null) {
            return false;
        }
        ItemQuantity[] items = resolveItemQuantities(effect.getItems(), effect.getItemsParam(), role, ctx);
        if (items == null || items.length == 0) {
            return false;
        }
        CombinedItemContainer container = resolveInventoryContainer(player);
        if (container == null) {
            return false;
        }
        boolean applied = false;
        for (ItemQuantity item : items) {
            if (item == null || item.getItem() == null || item.getItem().isBlank()) {
                continue;
            }
            int quantity = item.getQuantity() != null ? item.getQuantity() : 1;
            if (quantity <= 0) {
                continue;
            }
            ItemStackTransaction transaction = container.removeItemStack(new ItemStack(item.getItem(), quantity));
            if (transaction != null) {
                ItemStack remainder = transaction.getRemainder();
                if (remainder == null || remainder.isEmpty()) {
                    applied = true;
                }
            }
        }
        return applied;
    }

    // Adds items into the player's inventory container.
    boolean applyAddItemInventory(AddItemInventoryEffect effect,
                                  Role role,
                                  InteractionContextSnapshot ctx,
                                  Player player) {
        if (effect == null || player == null) {
            return false;
        }
        ItemQuantity[] items = resolveItemQuantities(effect.getItems(), effect.getItemsParam(), role, ctx);
        if (items == null || items.length == 0) {
            return false;
        }
        CombinedItemContainer container = resolveInventoryContainer(player);
        if (container == null) {
            return false;
        }
        boolean applied = false;
        for (ItemQuantity item : items) {
            if (item == null || item.getItem() == null || item.getItem().isBlank()) {
                continue;
            }
            int quantity = item.getQuantity() != null ? item.getQuantity() : 1;
            if (quantity <= 0) {
                continue;
            }
            ItemStackTransaction transaction = container.addItemStack(new ItemStack(item.getItem(), quantity));
            if (transaction != null) {
                ItemStack remainder = transaction.getRemainder();
                if (remainder == null || remainder.isEmpty()) {
                    applied = true;
                } else if (handleAddRemainder(player, remainder)) {
                    applied = true;
                }
            }
        }
        return applied;
    }

    private boolean handleAddRemainder(Player player, ItemStack remainder) {
        return false;
    }

    /** Turns one held container into its filled form, for the harvest of an animal of {@code roleId}. */
    boolean replaceHeldItem(Player player,
                            String roleId,
                            InteractionContextSnapshot ctx,
                            String expectedItemId,
                            String replacementItemId) {
        if (player == null
                || ctx == null
                || expectedItemId == null
                || expectedItemId.isBlank()
                || replacementItemId == null
                || replacementItemId.isBlank()) {
            return false;
        }
        ItemStack active = ctx.activeItem;
        String activeItemId = active != null && !active.isEmpty() ? active.getItemId() : ctx.activeItemId;
        if (active == null
                || active.isEmpty()
                || activeItemId == null
                || !expectedItemId.equalsIgnoreCase(activeItemId)) {
            return false;
        }
        ItemContainer hotbar = PlayerInventoryAccess.getHotbar(player);
        byte activeSlot = PlayerInventoryAccess.getActiveHotbarSlot(player);
        if (hotbar == null || activeSlot < 0) {
            return false;
        }
        int activeQuantity = active.getQuantity();
        if (activeQuantity <= 1) {
            try (ItemChanges.Scope change = ItemChanges.starting(ItemChangeReason.ANIMAL_PRODUCT, roleId)) {
                hotbar.setItemStackForSlot((short) activeSlot, new ItemStack(replacementItemId, 1));
            }
            return true;
        }
        short remainderSlot = findEmptyHotbarSlot(hotbar, activeSlot);
        if (remainderSlot < 0) {
            return false;
        }
        // The second write takes the whole stack away, so the rest that moves aside here cancels that out.
        try (ItemChanges.Scope change = ItemChanges.givingBack(ItemChangeReason.ANIMAL_PRODUCT, roleId)) {
            hotbar.setItemStackForSlot(remainderSlot, cloneWithQuantity(active, activeQuantity - 1));
        }
        try (ItemChanges.Scope change = ItemChanges.starting(ItemChangeReason.ANIMAL_PRODUCT, roleId)) {
            hotbar.setItemStackForSlot((short) activeSlot, new ItemStack(replacementItemId, 1));
        }
        return true;
    }

    // Drops items from the NPC into the world based on drop config.
    DropItemOutcome applyDropItem(DropItemEffect effect,
                                  Ref<EntityStore> npcRef,
                                  Role role,
                                  Store<EntityStore> store,
                                  boolean harvestInteraction) {
        if (effect == null || npcRef == null || store == null) {
            return DropItemOutcome.empty();
        }
        List<ItemStack> drops = resolveDropItems(effect);
        if (drops.isEmpty()) {
            return DropItemOutcome.empty();
        }
        DropItemOutcome output;
        if (harvestInteraction) {
            HusbandryHarvestUseContext.CapturedUse toolUse = HusbandryHarvestUseContext.current(npcRef, store);
            HusbandryYieldResolver.BatchRoll batch = new HusbandryYieldResolver.BatchRoll(
                    ThreadLocalRandom.current()::nextDouble, toolUse.batchCopies());
            CompanionOutputService.FinalizedOutput finalized = CompanionOutputService.finalizeExpectedQuantity(
                    drops,
                    stack -> {
                        HusbandryOutcomeModifiers modifiers = HusbandryYieldResolver.resolveHarvest(
                                npcRef, store, role == null ? null : role.getRoleName(), stack.getItemId(),
                                toolUse.tool(), toolUse.actorId());
                        return modifiers.toolAuthorized()
                                ? (1.0 + HusbandryYieldResolver.harvestYieldBonus(
                                        npcRef, store, stack.getItemId(), modifiers,
                                        CompanionHarvestBonusService.expectedDropDuplicateYieldBonus(
                                                npcRef, store, role)))
                                        * batch.copies(modifiers) - 1.0
                                : -1.0;
                    },
                    ThreadLocalRandom.current()::nextDouble);
            finalized = HusbandryYieldResolver.applyHarvestConversions(
                    finalized, npcRef, store, role == null ? null : role.getRoleName(),
                    toolUse.tool(), toolUse.actorId(), ThreadLocalRandom.current()::nextDouble);
            output = new DropItemOutcome(!finalized.itemStacks().isEmpty(), finalized.itemStacks(),
                    finalized.itemQuantities());
        } else {
            output = finalizeDropOutput(drops, 0);
        }
        float throwSpeed = effect.getThrowSpeed() != null ? effect.getThrowSpeed().floatValue() : 0.0f;
        boolean applied = false;
        for (ItemStack stack : output.itemStacks()) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            ItemChanges.dropping(ItemChangeReason.ANIMAL_PRODUCT, role == null ? null : role.getRoleName(), stack);
            if (throwSpeed > 0.0f) {
                ItemUtils.throwItem(npcRef, stack, throwSpeed, store);
            } else {
                ItemUtils.dropItem(npcRef, stack, store);
            }
            applied = true;
        }
        return output.withApplied(applied);
    }

    /** Finalizes loose output once so the materialized stacks and activity receipt stay aligned. */
    static DropItemOutcome finalizeDropOutput(List<ItemStack> baseDrops, int bonusCopies) {
        CompanionOutputService.FinalizedOutput output =
                CompanionOutputService.finalizeDrops(baseDrops, bonusCopies);
        return new DropItemOutcome(
                !output.itemStacks().isEmpty(),
                output.itemStacks(),
                output.itemQuantities()
        );
    }

    /**
     * Adds an animal's product, or a spare container for it, and returns the committed quantity.
     * {@code givingBack} says that an earlier removal for the same animal took these items.
     */
    int addOutputCopies(Player player, boolean givingBack, String roleId, String itemId, int copies) {
        if (player == null || itemId == null || itemId.isBlank() || copies <= 0) {
            return 0;
        }
        CombinedItemContainer container = resolveInventoryContainer(player);
        if (container == null) {
            return 0;
        }
        ItemStackTransaction transaction;
        try (ItemChanges.Scope change = givingBack
                ? ItemChanges.givingBack(ItemChangeReason.ANIMAL_PRODUCT, roleId)
                : ItemChanges.starting(ItemChangeReason.ANIMAL_PRODUCT, roleId)) {
            transaction = container.addItemStack(new ItemStack(itemId, copies));
        }
        if (transaction == null) {
            return 0;
        }
        ItemStack remainder = transaction.getRemainder();
        if (remainder == null || remainder.isEmpty()) {
            return copies;
        }
        return Math.max(0, copies - Math.max(0, remainder.getQuantity()));
    }

    /** Removes committed output items before a successful auto-process conversion adds its replacement. */
    int removeOutputCopies(Player player, String roleId, String itemId, int copies) {
        if (player == null || itemId == null || itemId.isBlank() || copies <= 0) {
            return 0;
        }
        CombinedItemContainer container = resolveInventoryContainer(player);
        if (container == null) {
            return 0;
        }
        ItemStackTransaction transaction;
        try (ItemChanges.Scope change = ItemChanges.starting(ItemChangeReason.ANIMAL_PRODUCT, roleId)) {
            transaction = container.removeItemStack(new ItemStack(itemId, copies));
        }
        if (transaction == null) {
            return 0;
        }
        ItemStack remainder = transaction.getRemainder();
        return remainder == null || remainder.isEmpty()
                ? copies : Math.max(0, copies - Math.max(0, remainder.getQuantity()));
    }

    private String resolveProductId(List<ItemStack> drops) {
        if (drops == null) {
            return null;
        }
        for (ItemStack drop : drops) {
            if (drop != null && !drop.isEmpty()
                    && drop.getItemId() != null && !drop.getItemId().isBlank()) {
                return drop.getItemId();
            }
        }
        return null;
    }

    private ItemStack cloneWithQuantity(ItemStack stack, int quantity) {
        if (stack == null || stack.isEmpty() || quantity <= 0) {
            return null;
        }
        return new ItemStack(
                stack.getItemId(),
                quantity,
                stack.getDurability(),
                stack.getMaxDurability(),
                stack.getMetadata()
        );
    }

    // Resolves the combined inventory container for a player.
    private CombinedItemContainer resolveInventoryContainer(Player player) {
        if (player == null) {
            return null;
        }
        Inventory inventory = player.getInventory();
        if (inventory == null) {
            return null;
        }
        return inventory.getCombinedBackpackStorageHotbar();
    }

    private boolean tryAddToHotbarSlot(ItemContainer hotbar,
                                       byte slot,
                                       String itemId,
                                       int quantity) {
        if (hotbar == null || itemId == null || itemId.isBlank() || quantity <= 0) {
            return false;
        }
        short slotIndex = slot < 0 ? 0 : (short) slot;
        ItemStack existing = hotbar.getItemStack(slotIndex);
        if (existing == null || existing.isEmpty()) {
            hotbar.setItemStackForSlot(slotIndex, new ItemStack(itemId, quantity));
            return true;
        }
        String existingId = existing.getItemId();
        if (existingId != null && existingId.equalsIgnoreCase(itemId)) {
            int newQuantity = existing.getQuantity() + quantity;
            ItemStack merged = new ItemStack(
                    existingId,
                    newQuantity,
                    existing.getDurability(),
                    existing.getMaxDurability(),
                    existing.getMetadata()
            );
            hotbar.setItemStackForSlot(slotIndex, merged);
            return true;
        }
        return false;
    }

    private short findEmptyHotbarSlot(ItemContainer hotbar, byte activeSlot) {
        if (hotbar == null) {
            return -1;
        }
        short capacity = hotbar.getCapacity();
        for (short slot = 0; slot < capacity; slot++) {
            if (slot == activeSlot) {
                continue;
            }
            ItemStack stack = hotbar.getItemStack(slot);
            if (stack == null || stack.isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

    private String[] resolveHandItems(RemoveItemsHandEffect effect,
                                      Role role,
                                      InteractionContextSnapshot ctx) {
        if (effect == null || owner == null) {
            return null;
        }
        String itemsParam = effect.getItemsParam();
        if (itemsParam != null && !itemsParam.isBlank()) {
            String[] rawValues = owner.getRoleStringArrayParam(role, ctx, itemsParam);
            String[] resolved = InteractionItemParser.parseItemIdsFromParam(rawValues);
            if (resolved != null && resolved.length > 0) {
                return resolved;
            }
        }
        return effect.getItems();
    }

    private ItemQuantity[] resolveItemQuantities(ItemQuantity[] configured,
                                                 String itemsParam,
                                                 Role role,
                                                 InteractionContextSnapshot ctx) {
        if (owner != null && itemsParam != null && !itemsParam.isBlank()) {
            String[] rawValues = owner.getRoleStringArrayParam(role, ctx, itemsParam);
            ItemQuantity[] resolved = InteractionItemParser.parseItemQuantitiesFromParam(rawValues);
            if (resolved != null && resolved.length > 0) {
                return resolved;
            }
        }
        return configured;
    }

    // Builds the list of item drops for a drop effect.
    private List<ItemStack> resolveDropItems(DropItemEffect effect) {
        List<ItemStack> drops = new ArrayList<>();
        if (effect == null) {
            return drops;
        }
        Random random = ThreadLocalRandom.current();
        String dropListId = effect.getDropList();
        if (dropListId != null && !dropListId.isBlank()) {
            DefaultAssetMap<String, ItemDropList> assetMap = ItemDropList.getAssetMap();
            ItemDropList dropList = assetMap != null ? assetMap.getAssetMap().get(dropListId) : null;
            if (dropList == null) {
                logDebug("DropItem effect: drop list not found: " + dropListId);
            } else {
                ItemDropContainer container = dropList.getContainer();
                if (container != null) {
                    List<ItemDrop> roll = new ArrayList<>();
                    container.populateDrops(roll, random::nextDouble, null);
                    for (ItemDrop drop : roll) {
                        if (drop == null || drop.getItemId() == null || drop.getItemId().isBlank()) {
                            continue;
                        }
                        int quantity = drop.getRandomQuantity(random);
                        if (quantity <= 0) {
                            continue;
                        }
                        if (drop.getMetadata() != null) {
                            drops.add(new ItemStack(drop.getItemId(), quantity, drop.getMetadata()));
                        } else {
                            drops.add(new ItemStack(drop.getItemId(), quantity));
                        }
                    }
                }
            }
        }
        if (!drops.isEmpty()) {
            return drops;
        }
        String itemId = effect.getItem();
        if (itemId == null || itemId.isBlank()) {
            return drops;
        }
        int quantity = resolveDropQuantity(effect, random);
        if (quantity > 0) {
            drops.add(new ItemStack(itemId, quantity));
        }
        return drops;
    }

    // Picks a quantity within the configured bounds.
    private int resolveDropQuantity(DropItemEffect effect, Random random) {
        int min = effect.getQuantityMin() != null ? effect.getQuantityMin() : 1;
        int max = effect.getQuantityMax() != null ? effect.getQuantityMax() : min;
        if (min < 1) {
            min = 1;
        }
        if (max < min) {
            max = min;
        }
        if (min == max) {
            return min;
        }
        return min + random.nextInt(max - min + 1);
    }

    // Emits a debug log entry when available.
    private void logDebug(String message) {
        Tamework instance = Tamework.getInstance();
        if (instance != null && instance.getLogger() != null) {
            instance.getLogger().at(Level.FINE).log(message);
        }
    }

    record DropItemOutcome(boolean applied,
                           List<ItemStack> itemStacks,
                           Map<String, Integer> itemQuantities) {
        DropItemOutcome {
            itemStacks = List.copyOf(itemStacks == null ? List.of() : itemStacks);
            itemQuantities = Map.copyOf(itemQuantities == null ? Map.of() : itemQuantities);
        }

        static DropItemOutcome empty() {
            return new DropItemOutcome(false, List.of(), Map.of());
        }

        DropItemOutcome withApplied(boolean applied) {
            return new DropItemOutcome(applied, itemStacks, itemQuantities);
        }
    }
}
