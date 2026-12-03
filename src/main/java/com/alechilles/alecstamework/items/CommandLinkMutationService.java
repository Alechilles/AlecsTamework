package com.alechilles.alecstamework.items;

import com.alechilles.alecstamework.access.CompanionAccess;
import com.alechilles.alecstamework.api.access.AccessAction;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.live.TameworkCompanionComponent;
import com.alechilles.alecstamework.companion.runtime.CompanionQueries;
import com.alechilles.alecstamework.config.assets.TwCommandItemConfig;
import com.alechilles.alecstamework.config.assets.TwGlobalConfig;
import com.alechilles.alecstamework.settings.TameworkRuntimeSettings;
import com.alechilles.alecstamework.npc.TamedStateResolver;
import com.alechilles.alecstamework.npc.compat.NpcSupportAccess;
import com.alechilles.alecstamework.npc.components.TameworkCommandLinksComponent;
import com.alechilles.alecstamework.ownership.LegacyTamedOwnershipBridge;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import org.joml.Vector3d;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.support.StateSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * Handles linked-NPC mutations and command-item linked-record persistence.
 */
final class CommandLinkMutationService {
    private final CommandLinkedNpcRecordStore linkedNpcRecordStore;
    private final CommandLinkPolicyService linkPolicyService;
    private final CommandNpcNameResolver npcNameResolver;
    @Nullable
    private final CommandLinkedNpcStateSnapshotService stateSnapshotService;
    @Nullable
    private final CompanionQueries companions;

    CommandLinkMutationService(CommandLinkedNpcRecordStore linkedNpcRecordStore,
                               CommandLinkPolicyService linkPolicyService,
                               CommandNpcNameResolver npcNameResolver) {
        this(linkedNpcRecordStore, linkPolicyService, npcNameResolver, null);
    }

    CommandLinkMutationService(CommandLinkedNpcRecordStore linkedNpcRecordStore,
                               CommandLinkPolicyService linkPolicyService,
                               CommandNpcNameResolver npcNameResolver,
                               @Nullable CommandLinkedNpcStateSnapshotService stateSnapshotService) {
        this(linkedNpcRecordStore, linkPolicyService, npcNameResolver, stateSnapshotService, null);
    }

    /** {@code companions} lets new and refreshed links carry the companion profile id; null skips it. */
    CommandLinkMutationService(CommandLinkedNpcRecordStore linkedNpcRecordStore,
                               CommandLinkPolicyService linkPolicyService,
                               CommandNpcNameResolver npcNameResolver,
                               @Nullable CommandLinkedNpcStateSnapshotService stateSnapshotService,
                               @Nullable CompanionQueries companions) {
        this.linkedNpcRecordStore = linkedNpcRecordStore != null ? linkedNpcRecordStore : new CommandLinkedNpcRecordStore();
        this.linkPolicyService = linkPolicyService != null ? linkPolicyService : new CommandLinkPolicyService();
        this.npcNameResolver = npcNameResolver != null ? npcNameResolver : new CommandNpcNameResolver();
        this.stateSnapshotService = stateSnapshotService;
        this.companions = companions;
    }

    LinkToggleResult tryToggleLink(Player player,
                                   Store<EntityStore> store,
                                   Ref<EntityStore> targetRef,
                                   String toolId,
                                   TwCommandItemConfig config,
                                   ItemStack workingItem) {
        return tryToggleLink(player, store, targetRef, toolId, config, workingItem, null);
    }

    LinkToggleResult tryToggleLink(Player player,
                                   Store<EntityStore> store,
                                   Ref<EntityStore> targetRef,
                                   String toolId,
                                   TwCommandItemConfig config,
                                   ItemStack workingItem,
                                   @Nullable DeferredLinkHandler deferredHandler) {
        if (!usesItemMetadataSelection(config)) {
            return LinkToggleResult.notToggled();
        }
        if (!CommandGenericTargetAuthority.allowsGenericTargetMutation(
                targetRef, store)) {
            return LinkToggleResult.notToggled();
        }
        NPCComponent npc = store.getComponent(targetRef, NPCComponent.getComponentType());
        if (npc == null) {
            return LinkToggleResult.notToggled();
        }
        UUID playerId = player.getUuid();
        if (playerId == null) {
            return LinkToggleResult.notToggled();
        }
        boolean requireOwner = true;
        LegacyTamedOwnershipBridge.ClaimResult ownerBridgeResult =
                requireOwner && deferredHandler != null
                        ? LegacyTamedOwnershipBridge.claimForPlayerIfEligible(
                                targetRef,
                                store,
                                player,
                                context -> {
                                    if (context.player() != null && deferredHandler != null) {
                                        deferredHandler.onOwnershipApplied(
                                                context.player(),
                                                context.store(),
                                                context.npcRef()
                                        );
                                    }
                                }
                        )
                        : LegacyTamedOwnershipBridge.resolveOwner(targetRef, store);
        if (ownerBridgeResult.isScheduled()) {
            return LinkToggleResult.pending();
        }
        UUID ownerId = ownerBridgeResult.getOwnerId();
        // The link is a record on the player's own item; the companion's links component and
        // its owner are not written here, so a player with COMMAND access changes nothing of the owner's.
        if (requireOwner && !CompanionAccess.allows(ownerId, playerId, targetRef, store, AccessAction.COMMAND)) {
            return LinkToggleResult.notToggled();
        }
        if (config.isRequireTamed() && !TamedStateResolver.isTamed(targetRef, store)) {
            return LinkToggleResult.notToggled();
        }
        boolean tamed = TamedStateResolver.isTamed(targetRef, store);
        if (!linkPolicyService.isRoleAllowed(linkPolicyService.resolveRoleId(npc), config, tamed)) {
            return LinkToggleResult.roleNotAllowed();
        }
        UUID npcUuid = npcUuid(targetRef, store);
        if (npcUuid == null || workingItem == null || workingItem.isEmpty()) {
            return LinkToggleResult.notToggled();
        }
        LinkedNpcRecord existing = linkedNpcRecordStore.find(
                linkedNpcRecordStore.read(workingItem), npcUuid);
        boolean active = existing == null || !existing.active;
        if (active && !canActivateLinkedNpc(workingItem, npcUuid, config)) {
            return LinkToggleResult.selectionLimitReached();
        }
        ItemStack updatedItem;
        if (existing != null) {
            updatedItem = linkedNpcRecordStore.setActive(workingItem, npcUuid, active);
        } else {
            TransformComponent transform = store.getComponent(targetRef, TransformComponent.getComponentType());
            Vector3d lastKnown = transform != null ? new Vector3d(transform.getPosition()) : null;
            TameworkCommandLinksComponent links = store.getComponent(
                    targetRef, TameworkCommandLinksComponent.getComponentType());
            Vector3d homePosition = links != null && links.hasHome()
                    ? links.getHomePosition() : null;
            updatedItem = linkedNpcRecordStore.upsert(
                    workingItem,
                    resolveProfileId(targetRef, store, npcUuid),
                    npcUuid,
                    lastKnown,
                    resolveWorldName(store, player.getWorld()),
                    homePosition,
                    npcNameResolver.resolveNpcDisplayNameFromComponents(targetRef, store),
                    npcNameResolver.resolveNpcNameKey(npc),
                    resolveCachedRoleId(npc),
                    true,
                    resolveCachedCommandState(targetRef, npc, store)
            );
        }
        if (updatedItem == workingItem) {
            return LinkToggleResult.notToggled();
        }
        if (stateSnapshotService != null) {
            stateSnapshotService.refreshFromEntity(targetRef, store);
        }
        String name = npcNameResolver.resolveNpcDisplayName(targetRef, store, npc);
        return new LinkToggleResult(true, active, active, name, updatedItem);
    }

    boolean unlinkLoadedNpcFromTool(Player player, UUID npcUuid, String toolId) {
        if (player == null || npcUuid == null || toolId == null || toolId.isBlank()) {
            return false;
        }
        World world = player.getWorld();
        if (world == null) {
            return false;
        }
        Ref<EntityStore> npcRef = world.getEntityRef(npcUuid);
        if (npcRef == null || !npcRef.isValid()) {
            return false;
        }
        Store<EntityStore> store = world.getEntityStore().getStore();
        if (store == null) {
            return false;
        }
        TameworkCommandLinksComponent links = store.getComponent(npcRef, TameworkCommandLinksComponent.getComponentType());
        if (links == null || !links.containsToolId(toolId)) {
            return false;
        }
        UUID owner = links.getOwnerId();
        if (resolveLinkingRequireOwner() && owner != null
                && !CompanionAccess.allows(owner, player.getUuid(), npcRef, store, AccessAction.COMMAND)) {
            return false;
        }
        store.putComponent(npcRef, TameworkCommandLinksComponent.getComponentType(), links.withToolIdRemoved(toolId));
        return true;
    }

    LinkedNpcRecord findLinkedNpcRecord(List<LinkedNpcRecord> records, UUID npcUuid) {
        return linkedNpcRecordStore.find(records, npcUuid);
    }

    ItemStack upsertLinkedNpcRecord(ItemStack stack,
                                    UUID npcUuid,
                                    Vector3d position,
                                    String lastKnownWorldName,
                                    Vector3d homePosition,
                                    String cachedDisplayName,
                                    String cachedNameKey,
                                    String cachedRoleId) {
        return linkedNpcRecordStore.upsert(
                stack,
                missingProfileId(linkedNpcRecordStore.read(stack), npcUuid)
                        ? resolveProfileId(null, null, npcUuid) : null,
                npcUuid,
                position,
                lastKnownWorldName,
                homePosition,
                cachedDisplayName,
                cachedNameKey,
                cachedRoleId,
                null,
                null
        );
    }

    /**
     * The companion profile of a linked NPC, so a dead or lost companion can still be matched
     * from item metadata: its stamp, or its index record when the stamp is not applied yet (a
     * tame and auto-link in the same tick). Null without either. World thread when a ref is given.
     */
    @Nullable
    private String resolveProfileId(@Nullable Ref<EntityStore> ref, @Nullable Store<EntityStore> store,
                                    @Nullable UUID npcUuid) {
        ComponentType<EntityStore, TameworkCompanionComponent> stampType =
                TameworkCompanionComponent.getComponentType();
        TameworkCompanionComponent stamp = ref == null || !ref.isValid() || store == null || stampType == null
                ? null : store.getComponent(ref, stampType);
        if (stamp != null && stamp.getProfileId() != null) {
            return stamp.getProfileId().toString();
        }
        CompanionRecord record = companions == null || npcUuid == null ? null : companions.byNpcUuid(npcUuid);
        return record == null ? null : record.profileId().toString();
    }

    @Nullable
    private static UUID npcUuid(@Nullable Ref<EntityStore> ref, Store<EntityStore> store) {
        if (ref == null || !ref.isValid()) {
            return null;
        }
        UUIDComponent uuid = store.getComponent(ref, UUIDComponent.getComponentType());
        return uuid == null ? null : uuid.getUuid();
    }

    /** A refresh fills in a missing profile id but never replaces the one an item record already has. */
    private boolean missingProfileId(List<LinkedNpcRecord> records, UUID npcUuid) {
        LinkedNpcRecord existing = linkedNpcRecordStore.find(records, npcUuid);
        return existing == null || existing.profileId == null;
    }

    ItemStack refreshLinkedNpcPositions(ItemStack stack, List<Candidate> recipients, Store<EntityStore> store) {
        return refreshLinkedNpcPositions(stack, recipients, store, Map.of());
    }

    ItemStack refreshLinkedNpcPositions(ItemStack stack,
                                        List<Candidate> recipients,
                                        Store<EntityStore> store,
                                        Map<UUID, String> commandStateOverrides) {
        if (stack == null || stack.isEmpty() || recipients == null || recipients.isEmpty() || store == null) {
            return stack;
        }
        Map<UUID, String> stateOverrides = commandStateOverrides != null
                ? commandStateOverrides : Map.of();
        ItemStack updated = stack;
        List<LinkedNpcRecord> known = linkedNpcRecordStore.read(stack);
        for (Candidate candidate : recipients) {
            UUID npcUuid = candidate == null || candidate.npc == null ? null : npcUuid(candidate.ref, store);
            if (npcUuid == null) {
                continue;
            }
            if (!CommandGenericTargetAuthority.allowsGenericTargetMutation(
                    candidate.ref, store)) {
                continue;
            }
            TransformComponent transform = store.getComponent(candidate.ref, TransformComponent.getComponentType());
            Vector3d position = transform != null ? new Vector3d(transform.getPosition()) : null;
            String worldName = resolveWorldName(store, null);
            TameworkCommandLinksComponent links = store.getComponent(candidate.ref, TameworkCommandLinksComponent.getComponentType());
            Vector3d homePosition = links != null && links.hasHome() ? links.getHomePosition() : null;
            String commandState = stateOverrides.get(npcUuid);
            updated = linkedNpcRecordStore.upsert(
                    updated,
                    missingProfileId(known, npcUuid)
                            ? resolveProfileId(candidate.ref, store, npcUuid) : null,
                    npcUuid,
                    position,
                    worldName,
                    homePosition,
                    npcNameResolver.resolveNpcDisplayNameFromComponents(candidate.ref, store),
                    npcNameResolver.resolveNpcNameKey(candidate.npc),
                    resolveCachedRoleId(candidate.npc),
                    null,
                    commandState != null
                            ? commandState
                            : resolveCachedCommandState(candidate.ref, candidate.npc, store)
            );
            if (stateSnapshotService != null) {
                stateSnapshotService.refreshFromEntity(candidate.ref, store);
            }
        }
        return updated;
    }

    String resolveWorldName(Store<EntityStore> store, @Nullable World fallbackWorld) {
        World world = store != null && store.getExternalData() != null
                ? store.getExternalData().getWorld()
                : fallbackWorld;
        if (world == null || world.getName() == null || world.getName().isBlank()) {
            return null;
        }
        return world.getName();
    }

    private String resolveCachedRoleId(NPCComponent npc) {
        String roleId = linkPolicyService.resolveRoleId(npc);
        if (roleId != null && !roleId.isBlank()) {
            return roleId;
        }
        return npcNameResolver.resolveNpcRoleId(npc);
    }

    private String resolveCachedCommandState(Ref<EntityStore> npcRef,
                                             NPCComponent npc,
                                             Store<EntityStore> store) {
        if (npc == null || npc.getRole() == null) {
            return null;
        }
        StateSupport stateSupport = NpcSupportAccess.state(npc.getRole(), npcRef, store);
        if (stateSupport == null) {
            return null;
        }
        String stateName = stateSupport.getStateName();
        return (stateName != null && !stateName.isBlank()) ? stateName : null;
    }

    private boolean resolveLinkingRequireOwner() {
        return resolveLinkingRequireOwner(TwGlobalConfig.resolveActive());
    }

    static boolean resolveLinkingRequireOwner(@Nullable TwGlobalConfig globalConfig) {
        TwGlobalConfig resolved = globalConfig != null ? globalConfig : TwGlobalConfig.defaultConfig();
        return TameworkRuntimeSettings.linkingRequiresOwner(resolved.isOwnershipLinkingRequiresOwner());
    }

    ItemStack removeLinkedNpcRecord(ItemStack stack, UUID npcUuid) {
        return linkedNpcRecordStore.remove(stack, npcUuid);
    }

    ActiveToggleResult toggleLinkedNpcActive(ItemStack stack,
                                             UUID npcUuid,
                                             TwCommandItemConfig config) {
        return toggleLinkedNpcActive(stack, npcUuid, config, null);
    }

    /**
     * Toggles an item-local selection, creating a record from a server-resolved
     * owned row when the companion has never been selected by this item.
     */
    ActiveToggleResult toggleLinkedNpcActive(ItemStack stack,
                                             UUID npcUuid,
                                             TwCommandItemConfig config,
                                             @Nullable LinkedNpcRecord ownedRecord) {
        if (stack == null || stack.isEmpty() || npcUuid == null) {
            return ActiveToggleResult.notToggled(stack);
        }
        List<LinkedNpcRecord> records = linkedNpcRecordStore.read(stack);
        LinkedNpcRecord record = linkedNpcRecordStore.find(records, npcUuid);
        if (record == null && ownedRecord != null && ownedRecord.profileId != null) {
            for (int index = 0; index < records.size(); index++) {
                var previous = records.get(index);
                if (!ownedRecord.profileId.equals(previous.profileId)) continue;
                var repaired = new ArrayList<>(records);
                record = ownedRecord.withActive(previous.active).withBreedingEnabled(previous.breedingEnabled);
                repaired.set(index, record);
                stack = linkedNpcRecordStore.write(stack, repaired);
                records = repaired;
                break;
            }
        }
        if (record == null) {
            if (ownedRecord == null || ownedRecord.npcUuid == null
                    || !npcUuid.equals(ownedRecord.npcUuid)) {
                return ActiveToggleResult.notToggled(stack);
            }
            if (!linkPolicyService.isRoleAllowed(ownedRecord.cachedRoleId, config, true)) {
                return ActiveToggleResult.notToggled(stack);
            }
            if (!canActivateLinkedNpc(stack, npcUuid, config)) {
                return ActiveToggleResult.maxActiveReached(stack);
            }
            ArrayList<LinkedNpcRecord> updatedRecords = new ArrayList<>(records);
            updatedRecords.add(ownedRecord.withActive(true));
            ItemStack updated = linkedNpcRecordStore.write(stack, updatedRecords);
            return updated == stack
                    ? ActiveToggleResult.notToggled(stack)
                    : new ActiveToggleResult(updated, true, true);
        }
        boolean nextActive = !record.active;
        if (nextActive && !linkPolicyService.isRoleAllowed(
                ownedRecord == null ? record.cachedRoleId : ownedRecord.cachedRoleId, config, true)) {
            return ActiveToggleResult.notToggled(stack);
        }
        if (nextActive && !canActivateLinkedNpc(stack, npcUuid, config)) {
            return ActiveToggleResult.maxActiveReached(stack);
        }
        ItemStack updated = linkedNpcRecordStore.setActive(stack, npcUuid, nextActive);
        if (updated == stack) {
            return ActiveToggleResult.notToggled(stack);
        }
        return new ActiveToggleResult(updated, true, nextActive);
    }

    BreedingToggleResult toggleLinkedNpcBreeding(ItemStack stack,
                                                  UUID npcUuid) {
        if (stack == null || stack.isEmpty() || npcUuid == null) {
            return BreedingToggleResult.notToggled(stack);
        }
        List<LinkedNpcRecord> records = linkedNpcRecordStore.read(stack);
        LinkedNpcRecord record = linkedNpcRecordStore.find(records, npcUuid);
        if (record == null) {
            return BreedingToggleResult.notToggled(stack);
        }
        boolean nextEnabled = !record.breedingEnabled;
        ItemStack updated = linkedNpcRecordStore.setBreedingEnabled(stack, npcUuid, nextEnabled);
        if (updated == stack) {
            return BreedingToggleResult.notToggled(stack);
        }
        return new BreedingToggleResult(updated, true, nextEnabled);
    }

    ItemStack setLinkedNpcGroup(ItemStack stack, UUID npcUuid, String groupId) {
        return linkedNpcRecordStore.setGroup(stack, npcUuid, groupId);
    }

    ItemStack setLinkedNpcBreedingEnabled(ItemStack stack, UUID npcUuid, boolean breedingEnabled) {
        return linkedNpcRecordStore.setBreedingEnabled(stack, npcUuid, breedingEnabled);
    }

    List<LinkedNpcRecord> readLinkedNpcRecords(ItemStack stack) {
        return linkedNpcRecordStore.read(stack);
    }

    ItemStack writeLinkedNpcRecords(ItemStack stack, List<LinkedNpcRecord> records) {
        return linkedNpcRecordStore.write(stack, records);
    }

    private boolean canActivateLinkedNpc(ItemStack stack,
                                         UUID targetNpcUuid,
                                         TwCommandItemConfig config) {
        int maxActive = config != null ? Math.max(0, config.getMaxActive()) : 0;
        if (maxActive <= 0) {
            return true;
        }
        return countActiveLinkedRecords(stack, targetNpcUuid) < maxActive;
    }

    private int countActiveLinkedRecords(ItemStack stack, UUID excludedNpcUuid) {
        List<LinkedNpcRecord> records = linkedNpcRecordStore.read(stack);
        if (records.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (LinkedNpcRecord record : records) {
            if (record == null || record.npcUuid == null || !record.active) {
                continue;
            }
            if (excludedNpcUuid != null && excludedNpcUuid.equals(record.npcUuid)) {
                continue;
            }
            count++;
        }
        return count;
    }

    private boolean usesItemMetadataSelection(@Nullable TwCommandItemConfig config) {
        return config != null
                && config.getRosterStorage() == TwCommandItemConfig.RosterStorage.ItemMetadata;
    }

    @FunctionalInterface
    interface DeferredLinkHandler {
        void onOwnershipApplied(Player player,
                                Store<EntityStore> store,
                                Ref<EntityStore> targetRef);
    }

    static final class ActiveToggleResult {
        final ItemStack updatedItem;
        final boolean toggled;
        final boolean active;
        final boolean blockedByMaxActive;

        private ActiveToggleResult(ItemStack updatedItem, boolean toggled, boolean active, boolean blockedByMaxActive) {
            this.updatedItem = updatedItem;
            this.toggled = toggled;
            this.active = active;
            this.blockedByMaxActive = blockedByMaxActive;
        }

        private ActiveToggleResult(ItemStack updatedItem, boolean toggled, boolean active) {
            this(updatedItem, toggled, active, false);
        }

        static ActiveToggleResult notToggled(ItemStack stack) {
            return new ActiveToggleResult(stack, false, false);
        }

        static ActiveToggleResult maxActiveReached(ItemStack stack) {
            return new ActiveToggleResult(stack, false, false, true);
        }
    }

    static final class BreedingToggleResult {
        final ItemStack updatedItem;
        final boolean toggled;
        final boolean breedingEnabled;

        private BreedingToggleResult(ItemStack updatedItem, boolean toggled, boolean breedingEnabled) {
            this.updatedItem = updatedItem;
            this.toggled = toggled;
            this.breedingEnabled = breedingEnabled;
        }

        static BreedingToggleResult notToggled(ItemStack stack) {
            return new BreedingToggleResult(stack, false, false);
        }
    }
}
