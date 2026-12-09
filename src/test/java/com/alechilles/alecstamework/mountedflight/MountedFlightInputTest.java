package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.protocol.InputActionTrigger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers how mounted flight input actions become mounted-flight input, with the launch charge on the ascend key. */
class MountedFlightInputTest {
    private static final TwMountedFlightConfig CONFIG = TwMountedFlightConfig.defaultConfig();

    @Test
    void forwardAndBackSetTheAxisAndCancelWhenBothHeld() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();

        press(input, MountedFlightInput.FORWARD_ACTION, 1_000L);
        assertEquals(1.0, input.getForwardAxis());
        press(input, MountedFlightInput.BACK_ACTION, 1_010L);
        assertEquals(0.0, input.getForwardAxis());
        release(input, MountedFlightInput.FORWARD_ACTION, 1_020L);
        assertEquals(-1.0, input.getForwardAxis());
        release(input, MountedFlightInput.BACK_ACTION, 1_030L);
        assertEquals(0.0, input.getForwardAxis());
        assertEquals(1_030L, input.getLastInputAtMs());
    }

    @Test
    void ascendJumpsAndSprintQueuesOneBoostPerPress() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        input.setOnGround(false);

        press(input, MountedFlightInput.ASCEND_ACTION, 1_000L);
        press(input, MountedFlightInput.SPRINT_ACTION, 1_000L);

        assertTrue(input.isJumping());
        assertTrue(input.isSprinting());
        assertTrue(input.consumeSprintBoost(1_000L, 500L));
        MountedFlightInput.applyHeld(input, CONFIG, false, 1_033L);
        assertFalse(input.consumeSprintBoost(1_033L, 500L));
    }

    @Test
    void airborneDescendCrouches() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        input.setOnGround(false);

        press(input, MountedFlightInput.DESCEND_ACTION, 1_000L);

        assertTrue(input.isCrouching());
        assertFalse(input.isLaunchCharging());
    }

    @Test
    void groundedAscendHoldChargesLaunchAndReleaseQueuesItWithoutAHop() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        input.setOnGround(true);

        // The descend key does not charge the launch.
        press(input, MountedFlightInput.DESCEND_ACTION, 950L);
        assertFalse(input.isLaunchCharging());
        release(input, MountedFlightInput.DESCEND_ACTION, 960L);

        press(input, MountedFlightInput.ASCEND_ACTION, 1_000L);
        assertTrue(input.isLaunchCharging());
        assertFalse(input.isJumping());
        // Still short enough to be a hop, so the mount may keep walking.
        assertFalse(MountedFlightInput.chargeLocksWalk(input, CONFIG, 1_200L));

        MountedFlightInput.applyHeld(input, CONFIG, true, 1_500L);
        assertTrue(input.isLaunchCharging());
        assertTrue(MountedFlightInput.chargeLocksWalk(input, CONFIG, 1_500L));

        release(input, MountedFlightInput.ASCEND_ACTION, 1_800L);
        assertFalse(input.isLaunchCharging());
        assertNotEquals(0L, input.getLaunchReleasedAtMs());
        assertEquals(800L, input.getLaunchHoldMs());
        assertFalse(input.consumeHop(1_800L, 250L));
    }

    @Test
    void shortGroundedAscendPressHopsOnce() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        input.setOnGround(true);

        press(input, MountedFlightInput.ASCEND_ACTION, 1_000L);
        assertFalse(input.consumeHop(1_000L, 250L));
        release(input, MountedFlightInput.ASCEND_ACTION, 1_120L);

        assertTrue(input.consumeHop(1_130L, 250L));
        assertFalse(input.consumeHop(1_160L, 250L));
    }

    @Test
    void backPressAsksForOneAirbrakeCueAndHoldingOrReleasingAsksForNoMore() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        input.setOnGround(false);

        press(input, MountedFlightInput.BACK_ACTION, 1_000L);

        assertTrue(input.consumeBrakePress(1_030L, 250L));
        assertFalse(input.consumeBrakePress(1_060L, 250L));
        release(input, MountedFlightInput.BACK_ACTION, 1_100L);
        assertFalse(input.consumeBrakePress(1_130L, 250L));
    }

    @Test
    void airborneAscendPressDoesNotHop() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        input.setOnGround(false);

        press(input, MountedFlightInput.ASCEND_ACTION, 1_000L);
        release(input, MountedFlightInput.ASCEND_ACTION, 1_120L);

        assertFalse(input.consumeHop(1_130L, 250L));
    }

    @Test
    void withoutAChargedLaunchTheGroundedPressItselfHops() {
        assertTrue(MountedFlightInput.isHopRequest(InputActionTrigger.Started, true, false, -1L, 500.0));
        assertFalse(MountedFlightInput.isHopRequest(InputActionTrigger.Completed, true, false, -1L, 500.0));
        assertFalse(MountedFlightInput.isHopRequest(InputActionTrigger.Started, false, false, -1L, 500.0));
    }

    @Test
    void canceledActionReleasesTheKey() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();

        press(input, MountedFlightInput.FORWARD_ACTION, 1_000L);
        MountedFlightInput.onAction(input, CONFIG, MountedFlightInput.FORWARD_ACTION,
                InputActionTrigger.Canceled, 1_100L);

        assertEquals(0.0, input.getForwardAxis());
    }

    @Test
    void heldKeyKeepsInputFreshButNoKeyLetsItGoStale() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        press(input, MountedFlightInput.FORWARD_ACTION, 1_000L);

        MountedFlightInput.applyHeld(input, CONFIG, true, 5_000L);
        assertFalse(input.isStale(5_000L, 250L));

        release(input, MountedFlightInput.FORWARD_ACTION, 5_100L);
        MountedFlightInput.applyHeld(input, CONFIG, true, 9_000L);
        assertTrue(input.isStale(9_000L, 250L));
    }

    @Test
    void leftAndRightSetTheStrafeAxisAndCancelWhenBothHeld() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();

        press(input, MountedFlightInput.RIGHT_ACTION, 1_000L);
        assertEquals(1.0, input.getStrafeAxis());
        press(input, MountedFlightInput.LEFT_ACTION, 1_010L);
        assertEquals(0.0, input.getStrafeAxis());
        release(input, MountedFlightInput.RIGHT_ACTION, 1_020L);
        assertEquals(-1.0, input.getStrafeAxis());
    }

    @Test
    void flightGlidesOnWithoutAKeyUntilItStops() {
        assertEquals(1.0, MountedFlightInput.flightForwardAxis(0, true, 6.0));
        assertEquals(0.0, MountedFlightInput.flightForwardAxis(0, true, 0.1));
        // Drifting backward with no key is not a wish to keep backing up.
        assertEquals(0.0, MountedFlightInput.flightForwardAxis(0, true, -2.0));
    }

    @Test
    void backKeyBrakesAGlideAndGroundedWalkNeedsAKey() {
        assertEquals(-1.0, MountedFlightInput.flightForwardAxis(MountedFlightInput.BACK, true, 6.0));
        assertEquals(0.0, MountedFlightInput.flightForwardAxis(0, false, 6.0));
        assertEquals(1.0, MountedFlightInput.flightForwardAxis(MountedFlightInput.FORWARD, false, 0.0));
    }

    @Test
    void dismountNeedsAFreshPressAfterTheMountingPress() {
        long mountedAt = 10_000L;
        assertTrue(MountedFlightInput.isDismountRequest(
                MountedFlightInput.DISMOUNT_ACTION, InputActionTrigger.Started, mountedAt, mountedAt + 2_000L));
        // The interact press that mounted also starts this action.
        assertFalse(MountedFlightInput.isDismountRequest(
                MountedFlightInput.DISMOUNT_ACTION, InputActionTrigger.Started, mountedAt, mountedAt + 100L));
        assertFalse(MountedFlightInput.isDismountRequest(
                MountedFlightInput.DISMOUNT_ACTION, InputActionTrigger.Completed, mountedAt, mountedAt + 2_000L));
        assertFalse(MountedFlightInput.isDismountRequest(
                MountedFlightInput.FORWARD_ACTION, InputActionTrigger.Started, mountedAt, mountedAt + 2_000L));
    }

    @Test
    void groundedMountRunsByDefaultAndWalksWhileTheWalkKeyIsHeld() {
        var handling = CONFIG.getHandling();

        MountedFlightInput.GroundGait plain = MountedFlightInput.groundGait(MountedFlightInput.FORWARD, false, handling);
        assertEquals(1.0, plain.speedMultiplier());
        assertTrue(plain.run());

        MountedFlightInput.GroundGait sprint = MountedFlightInput.groundGait(
                MountedFlightInput.FORWARD | MountedFlightInput.SPRINT, false, handling);
        assertEquals(handling.getGroundSprintMultiplier(), sprint.speedMultiplier());
        assertTrue(sprint.run());

        // The walk key wins over sprint.
        MountedFlightInput.GroundGait stroll = MountedFlightInput.groundGait(
                MountedFlightInput.FORWARD | MountedFlightInput.WALK | MountedFlightInput.SPRINT, false, handling);
        assertEquals(handling.getGroundWalkMultiplier(), stroll.speedMultiplier());
        assertFalse(stroll.run());

        MountedFlightInput.GroundGait backing = MountedFlightInput.groundGait(
                MountedFlightInput.BACK | MountedFlightInput.SPRINT, true, handling);
        assertEquals(handling.getGroundBackwardMultiplier(), backing.speedMultiplier());
        assertFalse(backing.run());
    }

    @Test
    void viewKeySwitchesTheViewOncePerPressAndHoldsNoKey() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();

        press(input, MountedFlightInput.VIEW_ACTION, 1_000L);
        assertTrue(input.isRiderView());
        release(input, MountedFlightInput.VIEW_ACTION, 1_100L);
        assertTrue(input.isRiderView());
        assertEquals(0, input.getHeldKeys());

        press(input, MountedFlightInput.VIEW_ACTION, 1_200L);
        assertFalse(input.isRiderView());
    }

    @Test
    void riderViewSitsAboveTheSeatUnlessTheConfigNamesAHeight() {
        assertEquals(3.2 + MountedFlightInput.RIDER_EYE_ABOVE_SEAT, MountedFlightInput.riderViewHeight(0.0, 3.2));
        assertEquals(6.0, MountedFlightInput.riderViewHeight(6.0, 3.2));
    }

    @Test
    void unrelatedActionChangesNothing() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();

        MountedFlightInput.onAction(input, CONFIG, "Other_Mod_Action", InputActionTrigger.Started, 1_000L);

        assertEquals(0, input.getHeldKeys());
        assertEquals(0L, input.getLastInputAtMs());
    }

    private static void press(MountedFlightInputComponent input, String action, long now) {
        MountedFlightInput.onAction(input, CONFIG, action, InputActionTrigger.Started, now);
    }

    private static void release(MountedFlightInputComponent input, String action, long now) {
        MountedFlightInput.onAction(input, CONFIG, action, InputActionTrigger.Completed, now);
    }

    @Test
    void boostPressQueuesOneBoostAndHoldsNoKey() {
        MountedFlightInputComponent input = new MountedFlightInputComponent();
        MountedFlightInput.onAction(input, CONFIG, MountedFlightInput.BOOST_ACTION,
                InputActionTrigger.Started, 1_000L);
        MountedFlightInput.onAction(input, CONFIG, MountedFlightInput.BOOST_ACTION,
                InputActionTrigger.Completed, 1_050L);
        assertEquals(0, input.getHeldKeys());
        assertTrue(input.consumeReinsBoost(1_100L, 500L));
        assertFalse(input.consumeReinsBoost(1_100L, 500L));
    }

    @Test
    void freelookIsHeldLikeAnyOtherKeyAndMovesNothing() {
        int held = MountedFlightInput.update(0, MountedFlightInput.keyFor(MountedFlightInput.FREELOOK_ACTION),
                InputActionTrigger.Started);
        assertTrue(MountedFlightInput.freelookHeld(held));
        assertEquals(0.0, MountedFlightInput.forwardAxis(held));
        assertEquals(0.0, MountedFlightInput.strafeAxis(held));
        assertFalse(MountedFlightInput.freelookHeld(MountedFlightInput.update(held,
                MountedFlightInput.FREELOOK, InputActionTrigger.Canceled)));
    }

    @Test
    void abilityKeysAskForTheirSlotOnceForEachPress() {
        assertEquals(MountedFlightCombatAbilitySlot.ABILITY_2, MountedFlightInput.abilityRequest(
                MountedFlightInput.ABILITY2_ACTION, InputActionTrigger.Started));
        assertEquals(MountedFlightCombatAbilitySlot.ABILITY_3, MountedFlightInput.abilityRequest(
                MountedFlightInput.ABILITY3_ACTION, InputActionTrigger.Started));
        assertEquals(null, MountedFlightInput.abilityRequest(
                MountedFlightInput.ABILITY2_ACTION, InputActionTrigger.Completed));
        assertEquals(null, MountedFlightInput.abilityRequest(
                MountedFlightInput.BOOST_ACTION, InputActionTrigger.Started));
    }

    @Test
    void descentStopsSinkingWhenItsKeyIsReleased() {
        // Released: the sink from the descent is dropped.
        assertEquals(0.0, MountedFlightInput.verticalSpeedAfterDescent(true, false, -7.0));
        // Still held: the descent carries on.
        assertEquals(-7.0, MountedFlightInput.verticalSpeedAfterDescent(true, true, -7.0));
        // A glide or dive that was never a key descent keeps its own sink.
        assertEquals(-3.0, MountedFlightInput.verticalSpeedAfterDescent(false, false, -3.0));
    }
}
