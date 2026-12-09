package com.alechilles.alecstamework.items;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.CommandItemRegistry;
import com.alechilles.alecstamework.config.TameworkMetadataKeys;
import com.alechilles.alecstamework.config.assets.TwCommandItemConfig;
import com.alechilles.alecstamework.config.assets.TwGlobalConfig;
import com.alechilles.alecstamework.inventory.PlayerInventoryAccess;
import com.alechilles.alecstamework.npc.TamedStateResolver;
import com.alechilles.alecstamework.npc.compat.NpcSupportAccess;
import com.alechilles.alecstamework.npc.components.TameworkCommandLinksComponent;
import com.alechilles.alecstamework.npc.components.TameworkOwnerComponent;
import com.alechilles.alecstamework.npc.components.TameworkTamedComponent;
import com.alechilles.alecstamework.npc.progression.CompanionProgressionBootstrapService;
import com.alechilles.alecstamework.ownership.OwnerMessageUtil;
import com.alechilles.alecstamework.ownership.OwnerNameUtil;
import com.alechilles.alecstamework.ownership.OwnerPopulationCapService;
import com.alechilles.alecstamework.settings.TameworkRuntimeSettings;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import org.joml.Vector3d;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.support.StateSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Spawns owned+tamed NPC batches for commands and optionally links them to the held command item.
 * Every role, managed or not, is pre-checked against the owner and group caps before its body is
 * spawned; the admission gate then checks again under the index lock when the tame is recorded.
 */
public final class NpcSpawnCommandService {
    private static final double SPAWN_RING_RADIUS_STEP = 0.9;
    private static final int SPAWN_RING_SIZE = 6;

    private final SpawnerSpawnPositionService spawnPositionService;
    private final SpawnerAttachmentService attachmentService;
    private final CommandLinkedNpcRecordStore linkedNpcRecordStore;
    private final CommandNpcNameResolver npcNameResolver;
    private final CommandLinkPolicyService linkPolicyService;
    private final NpcSpawnAttachmentResolutionService attachmentResolutionService;

    public NpcSpawnCommandService(@Nonnull Tamework plugin) {
        Objects.requireNonNull(plugin, "plugin");
        this.spawnPositionService = new SpawnerSpawnPositionService(plugin.getLogger());
        this.attachmentService = new SpawnerAttachmentService(plugin.getLogger());
        this.linkedNpcRecordStore = new CommandLinkedNpcRecordStore();
        this.npcNameResolver = new CommandNpcNameResolver();
        this.linkPolicyService = new CommandLinkPolicyService();
        this.attachmentResolutionService = new NpcSpawnAttachmentResolutionService();
    }

    public void spawnTamedOwnedBatch(@Nonnull Player player,
                                     @Nonnull Store<EntityStore> store,
                                     @Nonnull Ref<EntityStore> playerRef,
                                     @Nonnull World world,
                                     @Nonnull String roleId,
                                     int quantity,
                                     @Nullable Double spawnRadius,
                                     @Nullable Map<String, String> attachmentOverrides,
                                     @Nonnull Consumer<SpawnBatchResult> completion) {
        Objects.requireNonNull(completion, "completion");
        SpawnOwner owner = new SpawnOwner(player.getUuid(), OwnerNameUtil.resolve(player), player, playerRef);
        spawnBatch(owner, store, world, () -> spawnPositionService.resolveSpawnPosition(player, null),
                roleId, quantity, spawnRadius, attachmentOverrides, completion);
    }

    /**
     * Spawns an owned, tamed batch at {@code base} for an owner who need not be online or in this
     * world, as an admin or test command does. It runs the same steps as the player batch (owner caps,
     * the owner component write that the ownership systems register and admit, then the tamed state),
     * without a held command item to link. World thread only.
     *
     * @param ownerName the owner's name when known (an online owner), else null
     * @param ownerRef  the owner's entity in {@code store} when it is there, so the companions face and
     *                  mark it as a player's spawn does; null otherwise
     */
    public void spawnTamedOwnedBatchAt(@Nonnull UUID ownerId,
                                       @Nullable String ownerName,
                                       @Nullable Ref<EntityStore> ownerRef,
                                       @Nonnull Store<EntityStore> store,
                                       @Nonnull World world,
                                       @Nonnull Vector3d base,
                                       @Nonnull String roleId,
                                       int quantity,
                                       @Nullable Double spawnRadius,
                                       @Nullable Map<String, String> attachmentOverrides,
                                       @Nonnull Consumer<SpawnBatchResult> completion) {
        Objects.requireNonNull(completion, "completion");
        Ref<EntityStore> sameStoreOwner = ownerRef != null && ownerRef.isValid() && ownerRef.getStore() == store
                ? ownerRef : null;
        SpawnOwner owner = new SpawnOwner(ownerId, ownerName, null, sameStoreOwner);
        spawnBatch(owner, store, world, () -> new Vector3d(base),
                roleId, quantity, spawnRadius, attachmentOverrides, completion);
    }

    private void spawnBatch(SpawnOwner owner,
                            Store<EntityStore> store,
                            World world,
                            Supplier<Vector3d> base,
                            String roleId,
                            int quantity,
                            @Nullable Double spawnRadius,
                            @Nullable Map<String, String> attachmentOverrides,
                            Consumer<SpawnBatchResult> completion) {
        SpawnPreparation preparation = prepareSpawn(owner.ownerId(), base, roleId, quantity);
        if (preparation.failure() != null) {
            completion.accept(SpawnBatchResult.failure(preparation.failure()));
            return;
        }
        BatchTracker tracker = newBatchTracker(quantity, owner.player(), completion);
        for (int index = 0; index < quantity; index++) {
            if (!spawnOne(
                    owner, store, world, preparation,
                    offsetSpawnPosition(preparation.base(), index, spawnRadius),
                    attachmentOverrides, tracker
            )) {
                break;
            }
        }
        tracker.seal();
    }

    @Nonnull
    private SpawnPreparation prepareSpawn(@Nullable UUID ownerId, Supplier<Vector3d> baseSource,
                                          String roleId, int quantity) {
        if (quantity <= 0) {
            return SpawnPreparation.failure("Quantity must be greater than zero.");
        }
        NPCPlugin npcPlugin = NPCPlugin.get();
        if (npcPlugin == null) {
            return SpawnPreparation.failure("NPC plugin not available.");
        }
        int roleIndex = npcPlugin.getIndex(roleId);
        if (roleIndex < 0) {
            return SpawnPreparation.failure("Unknown role '" + roleId + "'.");
        }
        if (ownerId == null) {
            return SpawnPreparation.failure("Player UUID not available.");
        }
        Vector3d base = baseSource.get();
        return base == null
                ? SpawnPreparation.failure("Unable to resolve a spawn position.")
                : new SpawnPreparation(
                        npcPlugin, roleIndex, roleId.trim(), ownerId, base, null
                );
    }

    private boolean spawnOne(
            SpawnOwner owner,
            Store<EntityStore> store,
            World world,
            SpawnPreparation preparation,
            Vector3d position,
            @Nullable Map<String, String> attachmentOverrides,
            BatchTracker tracker
    ) {
        OwnerPopulationCapService.Decision cap =
                OwnerPopulationCapService.evaluateAcquisition(
                        store, preparation.ownerId(), preparation.roleId()
                );
        if (!cap.allowed()) {
            if (owner.player() != null) {
                OwnerMessageUtil.sendAcquisitionDenied(owner.player(), cap);
            }
            tracker.stopForPopulationCap(cap);
            return false;
        }
        Rotation3f rotation = spawnPositionService.resolveSpawnRotation(
                store, owner.ownerRef(), position
        );
        var spawned = preparation.npcPlugin().spawnEntity(
                store, preparation.roleIndex(), position, rotation, null, null
        );
        if (spawned == null || spawned.first() == null || spawned.second() == null) {
            tracker.stop("Spawn failed before completing the requested quantity.");
            return false;
        }
        AppliedSpawn applied = applySpawnedState(
                owner,
                store,
                world,
                spawned.first(),
                spawned.second(),
                attachmentOverrides
        );
        if (applied == null) {
            tracker.stop("Spawn failed while applying owned companion state.");
            return false;
        }
        tracker.applied(applied.linked(), applied.attachments(), npcUuid(spawned.first(), store));
        return true;
    }

    @Nullable
    private static UUID npcUuid(Ref<EntityStore> npcRef, Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid()) {
            return null;
        }
        UUIDComponent uuid = store.getComponent(npcRef, UUIDComponent.getComponentType());
        return uuid == null ? null : uuid.getUuid();
    }

    @Nullable
    private AppliedSpawn applySpawnedState(
            SpawnOwner owner,
            Store<EntityStore> store,
            World world,
            Ref<EntityStore> npcRef,
            NPCComponent npc,
            @Nullable Map<String, String> attachmentOverrides
    ) {
        var ownerType = TameworkOwnerComponent.getComponentType();
        if (ownerType == null) {
            npc.setToDespawn();
            return null;
        }
        store.putComponent(
                npcRef,
                ownerType,
                new TameworkOwnerComponent(owner.ownerId(), owner.ownerName())
        );
        AttachmentResolution resolution =
                resolveAttachmentOverrides(npcRef, store, attachmentOverrides);
        applyPostAdmissionState(store, world, owner.ownerRef(), npcRef, npc, resolution);
        if (store.getComponent(npcRef, ownerType) == null) {
            // The admission gate refused the tame and stripped the owner; it has told the owner why.
            npc.setToDespawn();
            return null;
        }
        if (owner.player() == null) {
            return new AppliedSpawn(false, resolution);
        }
        AutoLinkContext autoLink = resolveHeldCommandItem(owner.player());
        boolean linked = linkHeldCommandItem(
                autoLink, owner.player(), store, npcRef, npc
        );
        if (autoLink != null && autoLink.changed
                && !updateHeldItem(autoLink)) {
            linked = false;
        }
        return new AppliedSpawn(linked, resolution);
    }

    @Nonnull
    private static Vector3d offsetSpawnPosition(
            Vector3d base, int spawnIndex, @Nullable Double spawnRadius
    ) {
        if (spawnIndex <= 0) {
            return new Vector3d(base);
        }
        int ring = (spawnIndex - 1) / SPAWN_RING_SIZE + 1;
        int ringSlot = (spawnIndex - 1) % SPAWN_RING_SIZE;
        double radius = spawnRadius == null
                ? ring * SPAWN_RING_RADIUS_STEP
                : Math.min(spawnRadius, Math.max(
                        SPAWN_RING_RADIUS_STEP, ring * SPAWN_RING_RADIUS_STEP
                ));
        double angle = (Math.PI * 2.0 * ringSlot) / SPAWN_RING_SIZE;
        return new Vector3d(
                base.x + Math.cos(angle) * radius,
                base.y,
                base.z + Math.sin(angle) * radius
        );
    }

    @Nullable
    AttachmentResolution resolveAttachmentOverrides(@Nonnull Ref<EntityStore> npcRef,
                                                    @Nonnull Store<EntityStore> store,
                                                    @Nullable Map<String, String> requestedSelections) {
        NpcSpawnAttachmentResolutionService.Resolution resolution =
                attachmentResolutionService.resolve(npcRef, store, requestedSelections);
        return resolution == null ? null : new AttachmentResolution(
                resolution.applied(), resolution.invalid()
        );
    }

    /** {@code masterRef} is the owner's entity in this store, or null when the owner is not here. */
    void applyPostAdmissionState(Store<EntityStore> store,
                                 World world,
                                 @Nullable Ref<EntityStore> masterRef,
                                 Ref<EntityStore> npcRef,
                                 NPCComponent npc,
                                 @Nullable AttachmentResolution attachmentResolution) {
        if (TameworkTamedComponent.getComponentType() != null) {
            store.putComponent(npcRef, TameworkTamedComponent.getComponentType(), new TameworkTamedComponent(true));
        }
        CompanionProgressionBootstrapService.ensureProgressionComponents(npcRef, store);
        if (attachmentResolution != null && !attachmentResolution.appliedSelections.isEmpty()) {
            attachmentService.applyAttachments(attachmentResolution.appliedSelections, npcRef, npc, store);
        }
        if (masterRef != null && npc.getRole() != null) {
            npc.getRole().setMarkedTarget(npcRef, store, "MasterTarget", masterRef);
        }
    }

    @Nullable
    private AutoLinkContext resolveHeldCommandItem(@Nullable Player player) {
        if (player == null) {
            return null;
        }
        Tamework plugin = Tamework.getInstance();
        CommandItemRegistry registry = plugin != null ? plugin.getCommandItemRegistry() : null;
        if (registry == null) {
            return null;
        }

        ItemContainer hotbar = PlayerInventoryAccess.getHotbar(player);
        if (hotbar == null) {
            return null;
        }
        byte activeSlot = PlayerInventoryAccess.getActiveHotbarSlot(player);
        if (activeSlot < 0) {
            return null;
        }

        ItemStack heldStack = hotbar.getItemStack((short) activeSlot);
        if (heldStack == null || heldStack.isEmpty()) {
            return null;
        }
        ItemStack originalStack = heldStack;

        TwCommandItemConfig config = registry.get(heldStack.getItemId());
        if (config == null || config.usesBondedCompanionRoster()
                || !config.isEnabled() || !config.isLinkEnabled()) {
            return null;
        }

        String toolId = heldStack.getFromMetadataOrNull(TameworkMetadataKeys.COMMAND_TOOL_ID, Codec.STRING);
        boolean changed = false;
        if (toolId == null || toolId.isBlank()) {
            toolId = UUID.randomUUID().toString();
            heldStack = heldStack.withMetadata(TameworkMetadataKeys.COMMAND_TOOL_ID, Codec.STRING, toolId);
            changed = true;
        }
        if (toolId.isBlank()) {
            return null;
        }

        return new AutoLinkContext(
                heldStack,
                originalStack,
                hotbar,
                (short) activeSlot,
                toolId,
                config,
                changed
        );
    }

    boolean linkHeldCommandItem(@Nullable AutoLinkContext context,
                               Player player,
                               Store<EntityStore> store,
                               Ref<EntityStore> npcRef,
                               NPCComponent npc) {
        if (context == null || npcRef == null || !npcRef.isValid() || npc == null) {
            return false;
        }
        String roleId = linkPolicyService.resolveRoleId(npc);
        if (!linkPolicyService.isRoleAllowed(roleId, context.config)) {
            return false;
        }
        if (context.config.isRequireTamed() && !TamedStateResolver.isTamed(npcRef, store)) {
            return false;
        }

        UUID ownerUuid = player.getUuid();
        boolean requireOwner = resolveLinkingRequireOwner();
        TameworkCommandLinksComponent current = store.getComponent(npcRef, TameworkCommandLinksComponent.getComponentType());
        if (current == null) {
            current = new TameworkCommandLinksComponent(ownerUuid, new String[0]);
        }
        if (requireOwner && current.getOwnerId() != null && !current.getOwnerId().equals(ownerUuid)) {
            return false;
        }

        TameworkCommandLinksComponent updated = current.containsToolId(context.toolId)
                ? current
                : current.withToolIdAdded(context.toolId);
        updated.setOwnerId(ownerUuid);
        store.putComponent(npcRef, TameworkCommandLinksComponent.getComponentType(), updated);

        UUID npcUuid = npcUuid(npcRef, store);
        if (npcUuid == null) {
            return false;
        }
        TransformComponent transform = store.getComponent(npcRef, TransformComponent.getComponentType());
        Vector3d lastKnown = transform != null ? new Vector3d(transform.getPosition()) : null;
        boolean activate = shouldActivateOnLink(context.stack, context.config);
        context.stack = linkedNpcRecordStore.upsert(
                context.stack,
                npcUuid,
                lastKnown,
                resolveWorldName(player),
                updated.hasHome() ? updated.getHomePosition() : null,
                npcNameResolver.resolveNpcDisplayNameFromComponents(npcRef, store),
                npcNameResolver.resolveNpcNameKey(npc),
                roleId,
                activate,
                resolveCachedCommandState(npc, npcRef, store)
        );
        context.changed = true;
        return true;
    }

    private boolean shouldActivateOnLink(ItemStack stack, TwCommandItemConfig config) {
        int maxActive = config != null ? Math.max(0, config.getMaxActive()) : 0;
        if (maxActive <= 0) {
            return true;
        }
        List<LinkedNpcRecord> records = linkedNpcRecordStore.read(stack);
        int activeCount = 0;
        for (LinkedNpcRecord record : records) {
            if (record != null && record.active) {
                activeCount++;
            }
        }
        return activeCount < maxActive;
    }

    @Nullable
    private String resolveWorldName(Player player) {
        World world = player != null ? player.getWorld() : null;
        if (world == null || world.getName() == null || world.getName().isBlank()) {
            return null;
        }
        return world.getName();
    }

    private boolean resolveLinkingRequireOwner() {
        TwGlobalConfig config = TwGlobalConfig.resolveActive();
        TwGlobalConfig resolved = config != null ? config : TwGlobalConfig.defaultConfig();
        return TameworkRuntimeSettings.linkingRequiresOwner(resolved.isOwnershipLinkingRequiresOwner());
    }

    @Nullable
    private String resolveCachedCommandState(NPCComponent npc,
                                             Ref<EntityStore> npcRef,
                                             Store<EntityStore> store) {
        if (npc == null || npc.getRole() == null || npcRef == null || store == null) {
            return null;
        }
        StateSupport stateSupport = NpcSupportAccess.state(npc.getRole(), npcRef, store);
        if (stateSupport == null) {
            return null;
        }
        String stateName = stateSupport.getStateName();
        return (stateName != null && !stateName.isBlank()) ? stateName : null;
    }

    private boolean updateHeldItem(AutoLinkContext context) {
        if (context == null || !Objects.equals(
                context.hotbar.getItemStack(context.slot),
                context.originalStack
        )) {
            return false;
        }
        context.hotbar.setItemStackForSlot(context.slot, context.stack);
        return true;
    }

    static final class AutoLinkContext {
        private ItemStack stack;
        private final ItemStack originalStack;
        private final ItemContainer hotbar;
        private final short slot;
        private final String toolId;
        private final TwCommandItemConfig config;
        private boolean changed;

        private AutoLinkContext(ItemStack stack,
                                ItemStack originalStack,
                                ItemContainer hotbar,
                                short slot,
                                String toolId,
                                TwCommandItemConfig config,
                                boolean changed) {
            this.stack = stack;
            this.originalStack = originalStack;
            this.hotbar = hotbar;
            this.slot = slot;
            this.toolId = toolId;
            this.config = config;
            this.changed = changed;
        }
    }

    BatchTracker newBatchTracker(int requestedCount,
                                 @Nullable Player player,
                                 Consumer<SpawnBatchResult> completion) {
        return new BatchTracker(
                requestedCount,
                resolveHeldCommandItem(player) != null,
                completion
        );
    }

    /** Collects the results of one batch. The whole batch runs on the caller's world thread. */
    final class BatchTracker {
        private final int requestedCount;
        private final boolean hadHeldCommandItem;
        private final Consumer<SpawnBatchResult> completion;
        private int spawnedCount;
        private int linkedCount;
        @Nullable
        private String stoppedReason;
        @Nullable
        private AttachmentResolution attachmentResolution;
        @Nullable
        private OwnerPopulationCapService.Decision populationDecision;
        private final List<UUID> spawnedNpcIds = new ArrayList<>();

        private BatchTracker(int requestedCount,
                             boolean hadHeldCommandItem,
                             Consumer<SpawnBatchResult> completion) {
            this.requestedCount = requestedCount;
            this.hadHeldCommandItem = hadHeldCommandItem;
            this.completion = completion;
        }

        void stop(@Nonnull String reason) {
            if (stoppedReason == null) {
                stoppedReason = reason;
            }
        }

        void stopForPopulationCap(@Nonnull OwnerPopulationCapService.Decision decision) {
            if (stoppedReason == null) {
                stoppedReason = "Owner population cap reached.";
                populationDecision = decision;
            }
        }

        void applied(boolean linked, @Nullable AttachmentResolution resolution, @Nullable UUID npcId) {
            if (attachmentResolution == null && resolution != null) {
                attachmentResolution = resolution;
            }
            if (npcId != null) {
                spawnedNpcIds.add(npcId);
            }
            spawnedCount++;
            if (linked) {
                linkedCount++;
            }
        }

        void seal() {
            completion.accept(new SpawnBatchResult(
                    null,
                    requestedCount,
                    spawnedCount,
                    linkedCount,
                    hadHeldCommandItem,
                    stoppedReason,
                    attachmentResolution == null ? null : attachmentResolution.appliedSelections,
                    attachmentResolution == null ? List.of() : attachmentResolution.invalidSelections,
                    spawnedNpcIds,
                    populationDecision
            ));
        }
    }

    public static final class SpawnBatchResult {
        @Nullable
        private final String failureMessage;
        private final int requestedCount;
        private final int spawnedCount;
        private final int linkedCount;
        private final boolean hadHeldCommandItem;
        @Nullable
        private final String stoppedReason;
        @Nullable
        private final Map<String, String> appliedAttachments;
        @Nonnull
        private final List<String> invalidAttachments;
        @Nonnull
        private final List<UUID> spawnedNpcIds;
        @Nullable
        private final OwnerPopulationCapService.Decision populationDecision;

        SpawnBatchResult(@Nullable String failureMessage,
                                 int requestedCount,
                                 int spawnedCount,
                                 int linkedCount,
                                 boolean hadHeldCommandItem,
                                 @Nullable String stoppedReason,
                                 @Nullable Map<String, String> appliedAttachments,
                                 @Nullable List<String> invalidAttachments,
                                 @Nullable List<UUID> spawnedNpcIds,
                                 @Nullable OwnerPopulationCapService.Decision populationDecision) {
            this.populationDecision = populationDecision;
            this.failureMessage = failureMessage;
            this.requestedCount = requestedCount;
            this.spawnedCount = spawnedCount;
            this.linkedCount = linkedCount;
            this.hadHeldCommandItem = hadHeldCommandItem;
            this.stoppedReason = stoppedReason;
            this.appliedAttachments = appliedAttachments;
            this.invalidAttachments = invalidAttachments != null ? List.copyOf(invalidAttachments) : List.of();
            this.spawnedNpcIds = spawnedNpcIds != null ? List.copyOf(spawnedNpcIds) : List.of();
        }

        @Nonnull
        static SpawnBatchResult failure(@Nonnull String failureMessage) {
            return new SpawnBatchResult(failureMessage, 0, 0, 0, false, null, null, List.of(), List.of(), null);
        }

        /** The population pre-check's refusal that stopped the batch, or null when it did not stop there. */
        @Nullable
        public OwnerPopulationCapService.Decision getPopulationDecision() {
            return populationDecision;
        }

        /** The UUIDs of the NPCs this batch spawned and kept, in spawn order. */
        @Nonnull
        public List<UUID> getSpawnedNpcIds() {
            return spawnedNpcIds;
        }

        @Nullable
        public String getFailureMessage() {
            return failureMessage;
        }

        /** Provides a presentation key for a known command failure without changing the raw result contract. */
        @Nullable
        public String getFailureMessageKey() {
            return presentationKey(failureMessage);
        }

        public int getRequestedCount() {
            return requestedCount;
        }

        public int getSpawnedCount() {
            return spawnedCount;
        }

        public int getLinkedCount() {
            return linkedCount;
        }

        public boolean hadHeldCommandItem() {
            return hadHeldCommandItem;
        }

        @Nullable
        public String getStoppedReason() {
            return stoppedReason;
        }

        /** Provides a presentation key for a known stop reason without changing the raw result contract. */
        @Nullable
        public String getStoppedReasonKey() {
            return presentationKey(stoppedReason);
        }

        @Nullable
        public Map<String, String> getAppliedAttachments() {
            return appliedAttachments;
        }

        @Nonnull
        public List<String> getInvalidAttachments() {
            return invalidAttachments;
        }

        @Nullable
        private static String presentationKey(@Nullable String reason) {
            if (reason == null || reason.isBlank()) {
                return null;
            }
            if (reason.startsWith("Unknown role '")) {
                return "tamework.commands.npcSpawnTamed.result.failure.unknownRole";
            }
            return switch (reason) {
                case "Quantity must be greater than zero." ->
                        "tamework.commands.npcSpawnTamed.result.failure.quantity";
                case "NPC plugin not available." ->
                        "tamework.commands.npcSpawnTamed.result.failure.npcPlugin";
                case "Player UUID not available." ->
                        "tamework.commands.npcSpawnTamed.result.failure.player";
                case "Unable to resolve a spawn position." ->
                        "tamework.commands.npcSpawnTamed.result.failure.position";
                case "Owner population cap reached." ->
                        "tamework.commands.npcSpawnTamed.result.stopped.populationCap";
                case "Spawn failed before completing the requested quantity." ->
                        "tamework.commands.npcSpawnTamed.result.stopped.spawnFailed";
                case "Spawn failed while applying owned companion state." ->
                        "tamework.commands.npcSpawnTamed.result.stopped.applyState";
                default -> null;
            };
        }
    }

    static final class AttachmentResolution {
        private final Map<String, String> appliedSelections;
        private final List<String> invalidSelections;

        private AttachmentResolution(Map<String, String> appliedSelections, List<String> invalidSelections) {
            this.appliedSelections = appliedSelections != null ? Map.copyOf(appliedSelections) : Map.of();
            this.invalidSelections = invalidSelections != null ? List.copyOf(invalidSelections) : List.of();
        }
    }

    private record SpawnPreparation(
            @Nullable NPCPlugin npcPlugin,
            int roleIndex,
            @Nullable String roleId,
            @Nullable UUID ownerId,
            @Nullable Vector3d base,
            @Nullable String failure
    ) {
        @Nonnull
        private static SpawnPreparation failure(@Nonnull String reason) {
            return new SpawnPreparation(
                    null, -1, null, null, null, reason
            );
        }
    }

    /**
     * Who a batch is spawned for. {@code player} is the online player who ran it (null for an admin
     * spawn for any owner); {@code ownerRef} is the owner's entity in the spawn store, or null.
     */
    private record SpawnOwner(
            @Nullable UUID ownerId,
            @Nullable String ownerName,
            @Nullable Player player,
            @Nullable Ref<EntityStore> ownerRef
    ) {
    }

    private record AppliedSpawn(
            boolean linked,
            @Nullable AttachmentResolution attachments
    ) {
    }
}
