package com.alechilles.alecstamework.avatarflight.hybrid;

import javax.annotation.Nonnull;

/**
 * Moves the hybrid mount's collision box through blocks on the server. Each axis moves on its own
 * so a blocked move slides along walls; a blocked axis stops at the wall. A grounded horizontal
 * move may step up one block. The probe reports unloaded chunks as blocked, so the mount never
 * moves into one.
 */
final class HybridFlightMover {
    /** Longest move per collision check, kept under half a block so thin walls are not skipped. */
    private static final double MAX_SUBSTEP = 0.45;
    private static final double STEP_HEIGHT = 1.0;
    private static final double STEP_INCREMENT = 0.25;
    private static final double GROUND_PROBE = 0.05;
    private static final double FLUID_PROBE_HEIGHT = 0.2;
    private static final int CONTACT_ITERATIONS = 6;
    /** Moves longer than this in one tick are treated as invalid and ignored. */
    private static final double MAX_TICK_DISTANCE = 16.0;

    private HybridFlightMover() {
    }

    /** Collision queries for the mount's box placed with its base at a position. */
    interface BlockProbe {
        /** True when the box overlaps a solid block or an unloaded chunk. */
        boolean isBlocked(double x, double y, double z);

        /** True when the block at the position holds fluid. */
        boolean isInFluid(double x, double y, double z);
    }

    record Result(double x, double y, double z, boolean onGround, boolean inFluid) {
    }

    /**
     * Moves from (x, y, z) by (dx, dy, dz), clamping Y to [minY, maxY]. {@code canStepUp} allows a
     * blocked horizontal move to climb up to one block, for grounded walking.
     */
    @Nonnull
    static Result move(@Nonnull BlockProbe probe,
                       double x, double y, double z,
                       double dx, double dy, double dz,
                       boolean canStepUp,
                       double minY, double maxY) {
        if (!finite(x, y, z)) {
            return new Result(x, y, z, false, false);
        }
        if (!finite(dx, dy, dz) || Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > MAX_TICK_DISTANCE) {
            dx = 0.0;
            dy = 0.0;
            dz = 0.0;
        }
        double largest = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        int steps = Math.max(1, (int) Math.ceil(largest / MAX_SUBSTEP));
        double sx = dx / steps;
        double sy = dy / steps;
        double sz = dz / steps;
        boolean blockedDown = false;
        for (int i = 0; i < steps; i++) {
            double[] pos = {x, y, z};
            moveHorizontal(probe, pos, 0, sx, canStepUp);
            moveHorizontal(probe, pos, 2, sz, canStepUp);
            if (sy != 0.0) {
                double target = clamp(pos[1] + sy, minY, maxY);
                if (!reachAlong(probe, pos, 1, target - pos[1]) && sy < 0.0) {
                    blockedDown = true;
                }
            }
            x = pos[0];
            y = clamp(pos[1], minY, maxY);
            z = pos[2];
        }
        boolean onGround = blockedDown || probe.isBlocked(x, y - GROUND_PROBE, z) || y <= minY;
        boolean inFluid = probe.isInFluid(x, y + FLUID_PROBE_HEIGHT, z);
        return new Result(x, y, z, onGround, inFluid);
    }

    private static void moveHorizontal(BlockProbe probe, double[] pos, int axis, double delta, boolean canStepUp) {
        if (delta == 0.0) {
            return;
        }
        double start = pos[axis];
        if (reachAlong(probe, pos, axis, delta) || !canStepUp) {
            return;
        }
        // Blocked: try climbing the obstacle in small increments, as low as it allows.
        for (double rise = STEP_INCREMENT; rise <= STEP_HEIGHT + 1.0e-9; rise += STEP_INCREMENT) {
            double[] up = {pos[0], pos[1] + rise, pos[2]};
            if (probe.isBlocked(up[0], up[1], up[2])) {
                return;
            }
            up[axis] = start + delta;
            if (!probe.isBlocked(up[0], up[1], up[2])) {
                pos[0] = up[0];
                pos[1] = up[1];
                pos[2] = up[2];
                return;
            }
        }
    }

    /**
     * Moves pos along one axis by delta, or as far as the probe allows. Returns true when the whole
     * move fit. A start that is already blocked may still move to a free target.
     */
    private static boolean reachAlong(BlockProbe probe, double[] pos, int axis, double delta) {
        double start = pos[axis];
        pos[axis] = start + delta;
        if (delta == 0.0 || !probe.isBlocked(pos[0], pos[1], pos[2])) {
            return true;
        }
        double free = 0.0;
        double blocked = 1.0;
        for (int i = 0; i < CONTACT_ITERATIONS; i++) {
            double mid = (free + blocked) * 0.5;
            pos[axis] = start + delta * mid;
            if (probe.isBlocked(pos[0], pos[1], pos[2])) {
                blocked = mid;
            } else {
                free = mid;
            }
        }
        pos[axis] = start + delta * free;
        return false;
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : (value > max ? max : value);
    }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }
}
