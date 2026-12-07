package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.compat.HytaleNpcIdentity;
import com.alechilles.alecstamework.compat.HytaleBlockStateAccess;
import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.math.util.ChunkUtil;
import org.joml.Vector3d;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.collision.WorldUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.WorldChunk;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import it.unimi.dsi.fastutil.Pair;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * Resolves offspring role IDs and performs resilient spawn placement attempts.
 */
final class BreedingOffspringSpawnService {
    private static final double[][] SPAWN_POSITION_OFFSETS = new double[][] {
            { 1.35, 0.00 },
            { -1.35, 0.00 },
            { 0.00, 1.35 },
            { 0.00, -1.35 },
            { 0.95, 0.95 },
            { -0.95, 0.95 },
            { 0.95, -0.95 },
            { -0.95, -0.95 },
            { 0.60, 0.00 },
            { -0.60, 0.00 },
            { 0.00, 0.60 },
            { 0.00, -0.60 },
            { 0.00, 0.00 }
    };
    private static final double[] SPAWN_VERTICAL_OFFSETS = new double[] { 0.35, 0.75, 1.15, 0.00 };
    private static final int SAFE_VERTICAL_SCAN_STEPS = 4;
    private static final double SAFE_STAND_HEIGHT_OFFSET = 0.05;

    private final BreedingOffspringRoleResolver roleResolver;

    BreedingOffspringSpawnService(BreedingOffspringRoleResolver roleResolver) {
        this.roleResolver = roleResolver;
    }

    @Nullable
    BreedingResolvedSpawnRole resolveSpawnRole(@Nullable String baseRoleId,
                                       @Nullable TwBreedingConfig breedingConfig,
                                       int parentARoleIndex,
                                       int parentBRoleIndex,
                                       @Nullable NPCPlugin npcPlugin) {
        return resolveSpawnRole(
                baseRoleId,
                null,
                breedingConfig,
                parentARoleIndex,
                parentBRoleIndex,
                npcPlugin,
                Math.random(),
                Math.random()
        );
    }

    @Nullable
    BreedingResolvedSpawnRole resolveSpawnRole(@Nullable String baseRoleId,
                                       @Nullable TwBreedingConfig breedingConfig,
                                       int parentARoleIndex,
                                       int parentBRoleIndex,
                                       @Nullable NPCPlugin npcPlugin,
                                       double adultRoleRoll) {
        return resolveSpawnRole(
                baseRoleId,
                null,
                breedingConfig,
                parentARoleIndex,
                parentBRoleIndex,
                npcPlugin,
                adultRoleRoll,
                Math.random()
        );
    }

    @Nullable
    BreedingResolvedSpawnRole resolveSpawnRole(@Nullable String baseRoleId,
                                       @Nullable TwBreedingConfig breedingConfig,
                                       int parentARoleIndex,
                                       int parentBRoleIndex,
                                       @Nullable NPCPlugin npcPlugin,
                                       double adultRoleRoll,
                                       double genderRoll) {
        return resolveSpawnRole(
                baseRoleId,
                null,
                breedingConfig,
                parentARoleIndex,
                parentBRoleIndex,
                npcPlugin,
                adultRoleRoll,
                genderRoll
        );
    }

    @Nullable
    BreedingResolvedSpawnRole resolveSpawnRole(@Nullable String parentARoleId,
                                       @Nullable String parentBRoleId,
                                       @Nullable TwBreedingConfig breedingConfig,
                                       int parentARoleIndex,
                                       int parentBRoleIndex,
                                       @Nullable NPCPlugin npcPlugin,
                                       double adultRoleRoll,
                                       double genderRoll) {
        if (npcPlugin == null) {
            return null;
        }
        String resolvedParentARoleId = firstNonBlank(parentARoleId, resolveRoleIdFromIndex(parentARoleIndex, npcPlugin));
        String resolvedParentBRoleId = firstNonBlank(parentBRoleId, resolveRoleIdFromIndex(parentBRoleIndex, npcPlugin));
        BreedingResolvedSpawnRole fromParentRoles = resolveSpawnRoleFromParentRoleIds(
                resolvedParentARoleId,
                resolvedParentBRoleId,
                breedingConfig,
                npcPlugin,
                adultRoleRoll,
                genderRoll
        );
        if (fromParentRoles != null) {
            return fromParentRoles;
        }
        return resolveSpawnRoleFromParentRoleIds(
                resolvedParentBRoleId,
                resolvedParentARoleId,
                breedingConfig,
                npcPlugin,
                adultRoleRoll,
                genderRoll
        );
    }

    @Nullable
    Pair<Ref<EntityStore>, NPCComponent> spawnWithFallback(@Nullable NPCPlugin npcPlugin,
                                                         @Nullable Store<EntityStore> store,
                                                         int roleIndex,
                                                         @Nullable Vector3d spawnPosition,
                                                         @Nullable Rotation3f spawnRotation) {
        return spawnWithFallback(
                npcPlugin,
                store,
                roleIndex,
                spawnPosition,
                spawnRotation,
                null
        );
    }

    @Nullable
    Pair<Ref<EntityStore>, NPCComponent> spawnWithFallback(
            @Nullable NPCPlugin npcPlugin,
            @Nullable Store<EntityStore> store,
            int roleIndex,
            @Nullable Vector3d spawnPosition,
            @Nullable Rotation3f spawnRotation,
            @Nullable UUID plannedUuid
    ) {
        if (npcPlugin == null || store == null || roleIndex < 0 || spawnPosition == null || spawnRotation == null) {
            return null;
        }
        for (double yOffset : SPAWN_VERTICAL_OFFSETS) {
            for (double[] offset : SPAWN_POSITION_OFFSETS) {
                Vector3d candidate = new Vector3d(
                        spawnPosition.x + offset[0],
                        spawnPosition.y + yOffset,
                        spawnPosition.z + offset[1]
                );
                Vector3d safeCandidate = resolveSafeSpawnCandidate(candidate, store);
                if (safeCandidate == null) {
                    continue;
                }
                Pair<Ref<EntityStore>, NPCComponent> spawned = trySpawnAtPosition(
                        npcPlugin,
                        store,
                        roleIndex,
                        safeCandidate,
                        spawnRotation,
                        plannedUuid
                );
                if (spawned != null) {
                    return spawned;
                }
            }
        }
        return null;
    }

    @Nullable
    private BreedingResolvedSpawnRole resolveSpawnRoleFromParentRoleIds(@Nullable String parentARoleId,
                                                                @Nullable String parentBRoleId,
                                                                @Nullable TwBreedingConfig breedingConfig,
                                                                @Nullable NPCPlugin npcPlugin,
                                                                double adultRoleRoll,
                                                                double genderRoll) {
        boolean hasParentA = parentARoleId != null && !parentARoleId.isBlank();
        boolean hasParentB = parentBRoleId != null && !parentBRoleId.isBlank();
        if ((!hasParentA && !hasParentB) || npcPlugin == null) {
            return null;
        }
        BreedingOffspringRoleResolver.OffspringRoleSelection selection =
                roleResolver.selectOffspringRole(
                        parentARoleId,
                        parentBRoleId,
                        breedingConfig,
                        npcPlugin,
                        Math.random(),
                        Math.random(),
                        adultRoleRoll,
                        genderRoll
                );
        if (selection == null || selection.roleId() == null || selection.roleId().isBlank()) {
            return null;
        }
        int roleIndex = npcPlugin.getIndex(selection.roleId());
        if (roleIndex < 0) {
            return null;
        }
        return new BreedingResolvedSpawnRole(
                selection.roleId(),
                roleIndex,
                selection.adultRoleId(),
                selection.gender(),
                selection.lifecycleFamily()
        );
    }

    @Nullable
    private Pair<Ref<EntityStore>, NPCComponent> trySpawnAtPosition(@Nullable NPCPlugin npcPlugin,
                                                                  @Nullable Store<EntityStore> store,
                                                                  int roleIndex,
                                                                  @Nullable Vector3d candidate,
                                                                  @Nullable Rotation3f spawnRotation,
                                                                  @Nullable UUID plannedUuid) {
        if (npcPlugin == null || store == null || roleIndex < 0 || candidate == null || spawnRotation == null) {
            return null;
        }
        Pair<Ref<EntityStore>, NPCComponent> spawned;
        try {
            spawned = plannedUuid == null
                    ? npcPlugin.spawnEntity(
                            store,
                            roleIndex,
                            candidate,
                            spawnRotation,
                            null,
                            null
                    )
                    : npcPlugin.spawnEntity(
                            store,
                            roleIndex,
                            candidate,
                            spawnRotation,
                            null,
                            (npc, holder, callbackStore) -> installPlannedUuid(
                                    npc, holder, plannedUuid
                            ),
                            null
                    );
        } catch (RuntimeException failure) {
            return null;
        }
        if (spawned == null || spawned.first() == null || spawned.second() == null) {
            return null;
        }
        if (plannedUuid != null
                && !matchesPlannedUuid(store, spawned, plannedUuid)) {
            spawned.second().setToDespawn();
            return null;
        }
        return spawned;
    }

    private static void installPlannedUuid(
            NPCComponent npc,
            Holder<EntityStore> holder,
            UUID plannedUuid
    ) {
        ComponentType<EntityStore, UUIDComponent> type =
                UUIDComponent.getComponentType();
        if (type == null) {
            throw new IllegalStateException(
                    "UUIDComponent type is not registered"
            );
        }
        holder.putComponent(type, new UUIDComponent(plannedUuid));
        HytaleNpcIdentity.setLegacyUuid(holder, plannedUuid);
    }

    private static boolean matchesPlannedUuid(
            Store<EntityStore> store,
            Pair<Ref<EntityStore>, NPCComponent> spawned,
            UUID plannedUuid
    ) {
        ComponentType<EntityStore, UUIDComponent> type =
                UUIDComponent.getComponentType();
        UUIDComponent component = type == null
                ? null : store.getComponent(spawned.first(), type);
        return component != null
                && plannedUuid.equals(component.getUuid())
                && plannedUuid.equals(HytaleNpcIdentity.getUuid(spawned.first()));
    }

    @Nullable
    private Vector3d resolveSafeSpawnCandidate(@Nullable Vector3d candidate,
                                               @Nullable Store<EntityStore> store) {
        if (candidate == null || store == null) {
            return candidate;
        }
        World world = resolveWorld(store);
        if (world == null || world.getChunkStore() == null) {
            return candidate;
        }
        ChunkStore chunkStore = world.getChunkStore();
        Store<ChunkStore> chunkStoreStore = chunkStore != null ? chunkStore.getStore() : null;
        if (chunkStoreStore == null) {
            return candidate;
        }

        int blockX = (int) Math.floor(candidate.x);
        int blockY = (int) Math.floor(candidate.y);
        int blockZ = (int) Math.floor(candidate.z);
        Map<Long, WorldChunk> chunkCache = new HashMap<>();
        for (int step = 0; step <= SAFE_VERTICAL_SCAN_STEPS; step++) {
            int upY = blockY + step;
            if (canStandAt(chunkStore, chunkStoreStore, blockX, upY, blockZ, chunkCache)) {
                return new Vector3d(candidate.x, upY + SAFE_STAND_HEIGHT_OFFSET, candidate.z);
            }
            if (step == 0) {
                continue;
            }
            int downY = blockY - step;
            if (canStandAt(chunkStore, chunkStoreStore, blockX, downY, blockZ, chunkCache)) {
                return new Vector3d(candidate.x, downY + SAFE_STAND_HEIGHT_OFFSET, candidate.z);
            }
        }
        return null;
    }

    @Nullable
    private World resolveWorld(@Nullable Store<EntityStore> store) {
        if (store == null || store.getExternalData() == null) {
            return null;
        }
        return store.getExternalData().getWorld();
    }

    private boolean canStandAt(ChunkStore chunkStore,
                               Store<ChunkStore> chunkStoreStore,
                               int blockX,
                               int blockY,
                               int blockZ,
                               Map<Long, WorldChunk> chunkCache) {
        WorldChunk feetChunk = resolveWorldChunk(chunkStore, chunkStoreStore, blockX, blockZ, chunkCache);
        WorldChunk headChunk = resolveWorldChunk(chunkStore, chunkStoreStore, blockX, blockZ, chunkCache);
        WorldChunk groundChunk = resolveWorldChunk(chunkStore, chunkStoreStore, blockX, blockZ, chunkCache);
        if (feetChunk == null || headChunk == null || groundChunk == null) {
            return false;
        }

        int feetFluid = HytaleBlockStateAccess.fluidIdAt(chunkStoreStore, feetChunk, blockX, blockY, blockZ);
        int headFluid = HytaleBlockStateAccess.fluidIdAt(chunkStoreStore, headChunk, blockX, blockY + 1, blockZ);
        int groundFluid = HytaleBlockStateAccess.fluidIdAt(chunkStoreStore, groundChunk, blockX, blockY - 1, blockZ);
        if (feetFluid != 0 || headFluid != 0) {
            return false;
        }

        int feetBlockId = HytaleBlockStateAccess.blockIdAt(chunkStoreStore, feetChunk, blockX, blockY, blockZ);
        int headBlockId = HytaleBlockStateAccess.blockIdAt(chunkStoreStore, headChunk, blockX, blockY + 1, blockZ);
        int groundBlockId = HytaleBlockStateAccess.blockIdAt(chunkStoreStore, groundChunk, blockX, blockY - 1, blockZ);
        if (isSolidBlock(feetBlockId, feetFluid) || isSolidBlock(headBlockId, headFluid)) {
            return false;
        }
        return isSolidBlock(groundBlockId, groundFluid);
    }

    @Nullable
    private WorldChunk resolveWorldChunk(ChunkStore chunkStore,
                                         Store<ChunkStore> chunkStoreStore,
                                         int blockX,
                                         int blockZ,
                                         Map<Long, WorldChunk> chunkCache) {
        long chunkIndex = ChunkUtil.indexChunkFromBlock(blockX, blockZ);
        if (chunkCache.containsKey(chunkIndex)) {
            return chunkCache.get(chunkIndex);
        }
        Ref<ChunkStore> chunkRef = chunkStore.getChunkReference(chunkIndex);
        if (chunkRef == null || !chunkRef.isValid()) {
            chunkCache.put(chunkIndex, null);
            return null;
        }
        WorldChunk worldChunk = chunkStoreStore.getComponent(chunkRef, WorldChunk.getComponentType());
        chunkCache.put(chunkIndex, worldChunk);
        return worldChunk;
    }

    private boolean isSolidBlock(int blockId, int fluidId) {
        if (blockId <= 0) {
            return false;
        }
        BlockType blockType = BlockType.getAssetMap().getAsset(blockId);
        if (blockType == null || blockType == BlockType.UNKNOWN) {
            return false;
        }
        return WorldUtil.isSolidOnlyBlock(blockType, fluidId);
    }

    @Nullable
    private String resolveRoleIdFromIndex(int roleIndex, @Nullable NPCPlugin npcPlugin) {
        if (npcPlugin == null || roleIndex < 0) {
            return null;
        }
        String roleId = npcPlugin.getName(roleIndex);
        if (roleId == null || roleId.isBlank()) {
            return null;
        }
        return roleId;
    }

    @Nullable
    private static String firstNonBlank(@Nullable String first, @Nullable String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second != null && !second.isBlank() ? second : null;
    }

}
