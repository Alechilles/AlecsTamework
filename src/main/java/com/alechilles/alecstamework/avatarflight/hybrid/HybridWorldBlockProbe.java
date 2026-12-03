package com.alechilles.alecstamework.avatarflight.hybrid;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.math.shape.Box;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.modules.collision.CollisionModule;
import com.hypixel.hytale.server.core.modules.collision.CollisionResult;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.section.FluidSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;

/**
 * World collision for the hybrid mover. Uses the engine's position check, which treats unloaded
 * chunks as solid. Create one per tick on the world thread; it holds no live entity state.
 */
final class HybridWorldBlockProbe implements HybridFlightMover.BlockProbe {
    /** Smallest half-width kept for a mount whose model box is tiny or missing. */
    private static final double MIN_HALF_WIDTH = 0.2;
    /** Shrinks the box a little so a mount touching a wall can still turn and slide. */
    private static final double SKIN = 0.05;
    private static final double DEFAULT_HEIGHT = 1.8;

    private final World world;
    private final CollisionModule collision;
    private final Box box;
    private final CollisionResult result = new CollisionResult();
    private final Vector3d scratch = new Vector3d();

    private HybridWorldBlockProbe(@Nonnull World world, @Nonnull CollisionModule collision, @Nonnull Box box) {
        this.world = world;
        this.collision = collision;
        this.box = box;
    }

    /** Returns null when the collision module is unavailable. */
    @Nullable
    static HybridWorldBlockProbe create(@Nonnull World world, @Nullable Box modelBox) {
        CollisionModule collision = CollisionModule.get();
        return collision == null ? null : new HybridWorldBlockProbe(world, collision, collider(modelBox));
    }

    /**
     * A square box under the model's own box. The model box turns with the body, so a long mount
     * would stick on walls while turning; the square uses the smaller horizontal half-width.
     */
    @Nonnull
    static Box collider(@Nullable Box modelBox) {
        if (modelBox == null || modelBox.min == null || modelBox.max == null) {
            return new Box(-MIN_HALF_WIDTH, 0.0, -MIN_HALF_WIDTH, MIN_HALF_WIDTH, DEFAULT_HEIGHT, MIN_HALF_WIDTH);
        }
        double halfX = Math.min(-modelBox.min.x, modelBox.max.x);
        double halfZ = Math.min(-modelBox.min.z, modelBox.max.z);
        double half = Math.max(MIN_HALF_WIDTH, Math.min(halfX, halfZ) - SKIN);
        double minY = Double.isFinite(modelBox.min.y) ? Math.max(0.0, modelBox.min.y) : 0.0;
        double maxY = Double.isFinite(modelBox.max.y) && modelBox.max.y - SKIN > minY + 0.1
                ? modelBox.max.y - SKIN : minY + DEFAULT_HEIGHT;
        if (!Double.isFinite(half)) {
            half = MIN_HALF_WIDTH;
        }
        return new Box(-half, minY, -half, half, maxY, half);
    }

    @Override
    public boolean isBlocked(double x, double y, double z) {
        scratch.set(x, y, z);
        return collision.validatePosition(world, box, scratch, result) == CollisionModule.VALIDATE_INVALID;
    }

    @Override
    public boolean isInFluid(double x, double y, double z) {
        ChunkStore chunkStore = world.getChunkStore();
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);
        if (by < 0 || by > ChunkUtil.HEIGHT_MINUS_1) {
            return false;
        }
        Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReferenceAtBlock(bx, by, bz);
        if (sectionRef == null || !sectionRef.isValid()) {
            return false;
        }
        FluidSection section = chunkStore.getStore().getComponent(sectionRef, FluidSection.getComponentType());
        return section != null && section.getFluidId(bx, by, bz) != 0;
    }
}
