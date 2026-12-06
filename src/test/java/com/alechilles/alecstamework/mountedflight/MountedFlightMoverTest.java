package com.alechilles.alecstamework.mountedflight;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers server-side collision for the mount with a fake block world. */
class MountedFlightMoverTest {
    private static final double MAX_Y = 319.0;

    @Test
    void blockedAxisSlidesAlongTheWall() {
        BlockWorld world = new BlockWorld().floor(64).wallAtX(12, 65, 70);

        MountedFlightMover.Result moved = MountedFlightMover.move(world, 11.0, 65.0, 0.0,
                2.0, 0.0, 1.5, false, 0.0, MAX_Y);

        assertTrue(moved.x() <= 11.7 + 1.0e-6 && moved.x() > 11.6, "x " + moved.x());
        assertEquals(1.5, moved.z(), 1.0e-9);
    }

    @Test
    void groundedWalkStepsUpOneBlock() {
        BlockWorld world = new BlockWorld().floor(64).block(12, 65, 0);

        MountedFlightMover.Result moved = MountedFlightMover.move(world, 11.0, 65.0, 0.5,
                1.0, 0.0, 0.0, true, 0.0, MAX_Y);

        assertEquals(12.0, moved.x(), 1.0e-9);
        assertEquals(66.0, moved.y(), 1.0e-9);
    }

    @Test
    void flightDoesNotStepUp() {
        BlockWorld world = new BlockWorld().floor(64).block(12, 65, 0);

        MountedFlightMover.Result moved = MountedFlightMover.move(world, 11.0, 65.0, 0.5,
                1.0, 0.0, 0.0, false, 0.0, MAX_Y);

        assertTrue(moved.x() <= 11.7 + 1.0e-6, "x " + moved.x());
        assertEquals(65.0, moved.y(), 1.0e-9);
    }

    @Test
    void fallingStopsOnTheFloorAndReportsGround() {
        BlockWorld world = new BlockWorld().floor(64);

        MountedFlightMover.Result moved = MountedFlightMover.move(world, 0.5, 66.0, 0.5,
                0.0, -3.0, 0.0, false, 0.0, MAX_Y);

        assertEquals(65.0, moved.y(), 0.05);
        assertTrue(moved.y() >= 65.0);
        assertTrue(moved.onGround());
    }

    @Test
    void openAirIsNotGround() {
        BlockWorld world = new BlockWorld().floor(64);

        MountedFlightMover.Result moved = MountedFlightMover.move(world, 0.5, 80.0, 0.5,
                1.0, 0.0, 0.0, false, 0.0, MAX_Y);

        assertFalse(moved.onGround());
        assertEquals(1.5, moved.x(), 1.0e-9);
    }

    @Test
    void neverMovesIntoAnUnloadedChunk() {
        BlockWorld world = new BlockWorld().floor(64).unloadedFromX(16);

        MountedFlightMover.Result moved = MountedFlightMover.move(world, 15.0, 70.0, 0.5,
                3.0, 0.0, 0.0, false, 0.0, MAX_Y);

        assertTrue(moved.x() <= 15.7 + 1.0e-6, "x " + moved.x());
    }

    @Test
    void heightIsClamped() {
        BlockWorld world = new BlockWorld();

        MountedFlightMover.Result moved = MountedFlightMover.move(world, 0.5, MAX_Y - 0.5, 0.5,
                0.0, 4.0, 0.0, false, 0.0, MAX_Y);

        assertEquals(MAX_Y, moved.y(), 1.0e-9);
    }

    /** Blocks are unit cubes; the mount is a 0.6 wide, 1.8 tall box with its base at the position. */
    private static final class BlockWorld implements MountedFlightMover.BlockProbe {
        private static final double HALF = 0.3;
        private static final double HEIGHT = 1.8;
        private final Set<String> blocks = new HashSet<>();
        private int floorY = Integer.MIN_VALUE;
        private int unloadedFromX = Integer.MAX_VALUE;

        BlockWorld floor(int y) {
            floorY = y;
            return this;
        }

        BlockWorld block(int x, int y, int z) {
            blocks.add(x + "," + y + "," + z);
            return this;
        }

        BlockWorld wallAtX(int x, int fromY, int toY) {
            for (int y = fromY; y <= toY; y++) {
                for (int z = -4; z <= 4; z++) {
                    block(x, y, z);
                }
            }
            return this;
        }

        BlockWorld unloadedFromX(int x) {
            unloadedFromX = x;
            return this;
        }

        @Override
        public boolean isBlocked(double x, double y, double z) {
            if (x + HALF > unloadedFromX) {
                return true;
            }
            int minX = (int) Math.floor(x - HALF);
            int maxX = (int) Math.ceil(x + HALF) - 1;
            int minY = (int) Math.floor(y);
            int maxY = (int) Math.ceil(y + HEIGHT) - 1;
            int minZ = (int) Math.floor(z - HALF);
            int maxZ = (int) Math.ceil(z + HALF) - 1;
            for (int bx = minX; bx <= maxX; bx++) {
                for (int by = minY; by <= maxY; by++) {
                    for (int bz = minZ; bz <= maxZ; bz++) {
                        if (by <= floorY || blocks.contains(bx + "," + by + "," + bz)) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }

        @Override
        public boolean isInFluid(double x, double y, double z) {
            return false;
        }
    }
}
