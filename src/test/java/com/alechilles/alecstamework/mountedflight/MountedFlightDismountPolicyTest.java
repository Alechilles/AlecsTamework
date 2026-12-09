package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightMountingSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression coverage for separating voluntary dismount from crouch launch charging. */
class MountedFlightDismountPolicyTest {
    private final MountedFlightMountingSettings settings = new MountedFlightMountingSettings();

    @Test
    void groundedBackAndCrouchCompletesAfterConfiguredHold() {
        MountedFlightDismountPolicy.Decision started = MountedFlightDismountPolicy.evaluate(
                1_000L, 0L, true, true, -1.0, 0.25, settings);
        MountedFlightDismountPolicy.Decision completed = MountedFlightDismountPolicy.evaluate(
                1_750L, started.holdStartedAtMs(), true, true, -1.0, 0.25, settings);

        assertTrue(started.suppressLaunch());
        assertFalse(started.complete());
        assertEquals(1_000L, started.holdStartedAtMs());
        assertTrue(completed.complete());
    }

    @Test
    void crouchWithoutBackwardIntentRemainsAvailableForLaunch() {
        MountedFlightDismountPolicy.Decision decision = MountedFlightDismountPolicy.evaluate(
                1_000L, 0L, true, true, 0.0, 0.25, settings);

        assertFalse(decision.suppressLaunch());
        assertFalse(decision.complete());
        assertEquals(0L, decision.holdStartedAtMs());
    }

    @Test
    void airborneRequestCancelsGroundedHold() {
        MountedFlightDismountPolicy.Decision decision = MountedFlightDismountPolicy.evaluate(
                1_500L, 1_000L, false, true, -1.0, 0.25, settings);

        assertFalse(decision.suppressLaunch());
        assertEquals(0L, decision.holdStartedAtMs());
    }
}
