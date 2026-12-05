package com.alechilles.alecstamework.avatarflight.hybrid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HybridFreelookTest {
    @Test
    void steeringFollowsTheLookUntilFreelookIsHeld() {
        HybridFreelook freelook = new HybridFreelook();
        HybridFreelook.Look look = freelook.step(false, 0.5f, 0.1f);
        assertEquals(0.5f, look.yaw());
        assertEquals(0.1f, look.pitch());
        assertFalse(look.recenter());
    }

    @Test
    void heldFreelookKeepsTheHeadingWhileTheCameraOrbits() {
        HybridFreelook freelook = new HybridFreelook();
        freelook.step(true, 0.5f, 0.1f);
        HybridFreelook.Look look = freelook.step(true, 2.5f, -0.6f);
        assertEquals(0.5f, look.yaw());
        assertEquals(0.1f, look.pitch());
        assertFalse(look.recenter());
    }

    @Test
    void releaseSendsTheCameraBackAndHoldsTheHeadingUntilItArrives() {
        HybridFreelook freelook = new HybridFreelook();
        freelook.step(true, 0.5f, 0.1f);
        freelook.step(true, 2.5f, -0.6f);

        HybridFreelook.Look released = freelook.step(false, 2.5f, -0.6f);
        assertTrue(released.recenter());
        assertEquals(0.5f, released.yaw());

        // The rider's look still points where freelook left it for a few ticks.
        HybridFreelook.Look lagging = freelook.step(false, 2.5f, -0.6f);
        assertFalse(lagging.recenter());
        assertEquals(0.5f, lagging.yaw());

        // Once the camera is back, steering follows the look again.
        freelook.step(false, 0.52f, 0.1f);
        assertEquals(1.2f, freelook.step(false, 1.2f, 0.0f).yaw());
    }

    @Test
    void heldHeadingGivesWayIfTheCameraNeverComesBack() {
        HybridFreelook freelook = new HybridFreelook();
        freelook.step(true, 0.5f, 0.0f);
        freelook.step(false, 2.5f, 0.0f);
        HybridFreelook.Look look = null;
        for (int tick = 0; tick <= HybridFreelook.SETTLE_TICKS; tick++) {
            look = freelook.step(false, 2.5f, 0.0f);
        }
        assertEquals(2.5f, look.yaw());
    }

    @Test
    void releaseWithoutLookingAroundLeavesTheCameraAlone() {
        HybridFreelook freelook = new HybridFreelook();
        freelook.step(true, 0.5f, 0.1f);
        HybridFreelook.Look look = freelook.step(false, 0.55f, 0.1f);
        assertFalse(look.recenter());
        assertEquals(0.55f, look.yaw());
    }
}
