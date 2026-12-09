package com.alechilles.alecstamework.mountedflight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MountedFlightFreelookTest {
    @Test
    void steeringFollowsTheLookUntilFreelookIsHeld() {
        MountedFlightFreelook freelook = new MountedFlightFreelook();
        MountedFlightFreelook.Look look = freelook.step(false, 0.5f, 0.1f);
        assertEquals(0.5f, look.yaw());
        assertEquals(0.1f, look.pitch());
        assertFalse(look.recenter());
    }

    @Test
    void heldFreelookKeepsTheHeadingWhileTheCameraOrbits() {
        MountedFlightFreelook freelook = new MountedFlightFreelook();
        freelook.step(true, 0.5f, 0.1f);
        MountedFlightFreelook.Look look = freelook.step(true, 2.5f, -0.6f);
        assertEquals(0.5f, look.yaw());
        assertEquals(0.1f, look.pitch());
        assertFalse(look.recenter());
    }

    @Test
    void releaseSendsTheCameraBackAndHoldsTheHeadingUntilItArrives() {
        MountedFlightFreelook freelook = new MountedFlightFreelook();
        freelook.step(true, 0.5f, 0.1f);
        freelook.step(true, 2.5f, -0.6f);

        MountedFlightFreelook.Look released = freelook.step(false, 2.5f, -0.6f);
        assertTrue(released.recenter());
        assertEquals(0.5f, released.yaw());

        // The rider's look still points where freelook left it for a few ticks.
        MountedFlightFreelook.Look lagging = freelook.step(false, 2.5f, -0.6f);
        assertFalse(lagging.recenter());
        assertEquals(0.5f, lagging.yaw());

        // Once the camera is back, steering follows the look again.
        freelook.step(false, 0.52f, 0.1f);
        assertEquals(1.2f, freelook.step(false, 1.2f, 0.0f).yaw());
    }

    @Test
    void heldHeadingGivesWayIfTheCameraNeverComesBack() {
        MountedFlightFreelook freelook = new MountedFlightFreelook();
        freelook.step(true, 0.5f, 0.0f);
        freelook.step(false, 2.5f, 0.0f);
        MountedFlightFreelook.Look look = null;
        for (int tick = 0; tick <= MountedFlightFreelook.SETTLE_TICKS; tick++) {
            look = freelook.step(false, 2.5f, 0.0f);
        }
        assertEquals(2.5f, look.yaw());
    }

    @Test
    void releaseWithoutLookingAroundLeavesTheCameraAlone() {
        MountedFlightFreelook freelook = new MountedFlightFreelook();
        freelook.step(true, 0.5f, 0.1f);
        MountedFlightFreelook.Look look = freelook.step(false, 0.55f, 0.1f);
        assertFalse(look.recenter());
        assertEquals(0.55f, look.yaw());
    }
}
