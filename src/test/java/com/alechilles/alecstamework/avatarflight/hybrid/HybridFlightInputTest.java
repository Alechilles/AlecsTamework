package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.avatarflight.AvatarFlightInputComponent;
import com.alechilles.alecstamework.config.assets.AvatarFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import com.hypixel.hytale.protocol.InputActionTrigger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers how hybrid flight input actions become avatar-flight input, with the launch charge on the ascend key. */
class HybridFlightInputTest {
    private static final TwAvatarFlightConfig CONFIG = TwAvatarFlightConfig.defaultConfig();

    @Test
    void forwardAndBackSetTheAxisAndCancelWhenBothHeld() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        press(input, HybridFlightInput.FORWARD_ACTION, 1_000L);
        assertEquals(1.0, input.getForwardAxis());
        press(input, HybridFlightInput.BACK_ACTION, 1_010L);
        assertEquals(0.0, input.getForwardAxis());
        release(input, HybridFlightInput.FORWARD_ACTION, 1_020L);
        assertEquals(-1.0, input.getForwardAxis());
        release(input, HybridFlightInput.BACK_ACTION, 1_030L);
        assertEquals(0.0, input.getForwardAxis());
        assertEquals(1_030L, input.getLastInputAtMs());
    }

    @Test
    void ascendJumpsAndSprintQueuesOneBoostPerPress() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();
        input.setOnGround(false, 900L);

        press(input, HybridFlightInput.ASCEND_ACTION, 1_000L);
        press(input, HybridFlightInput.SPRINT_ACTION, 1_000L);

        assertTrue(input.isJumping());
        assertTrue(input.isSprinting());
        assertTrue(input.consumeSprintBoost(1_000L, 500L));
        HybridFlightInput.applyHeld(input, CONFIG, false, 1_033L);
        assertFalse(input.consumeSprintBoost(1_033L, 500L));
    }

    @Test
    void airborneDescendCrouches() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();
        input.setOnGround(false, 900L);

        press(input, HybridFlightInput.DESCEND_ACTION, 1_000L);

        assertTrue(input.isCrouching());
        assertFalse(input.isLaunchCharging());
    }

    @Test
    void groundedAscendHoldChargesLaunchAndReleaseQueuesItWithoutAHop() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();
        input.setOnGround(true, 900L);

        // The descend key no longer charges the launch, whatever the config names for avatar mode.
        press(input, HybridFlightInput.DESCEND_ACTION, 950L);
        assertFalse(input.isLaunchCharging());
        release(input, HybridFlightInput.DESCEND_ACTION, 960L);

        press(input, HybridFlightInput.ASCEND_ACTION, 1_000L);
        assertTrue(input.isLaunchCharging());
        assertFalse(input.isJumping());
        // Still short enough to be a hop, so the mount may keep walking.
        assertFalse(HybridFlightInput.chargeLocksWalk(input, CONFIG, 1_200L));

        HybridFlightInput.applyHeld(input, CONFIG, true, 1_500L);
        assertTrue(input.isLaunchCharging());
        assertTrue(HybridFlightInput.chargeLocksWalk(input, CONFIG, 1_500L));

        release(input, HybridFlightInput.ASCEND_ACTION, 1_800L);
        assertFalse(input.isLaunchCharging());
        assertNotEquals(0L, input.getLaunchReleasedAtMs());
        assertEquals(800L, input.getLaunchHoldMs());
        assertFalse(input.consumeHybridHop(1_800L, 250L));
    }

    @Test
    void shortGroundedAscendPressHopsOnce() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();
        input.setOnGround(true, 900L);

        press(input, HybridFlightInput.ASCEND_ACTION, 1_000L);
        assertFalse(input.consumeHybridHop(1_000L, 250L));
        release(input, HybridFlightInput.ASCEND_ACTION, 1_120L);

        assertTrue(input.consumeHybridHop(1_130L, 250L));
        assertFalse(input.consumeHybridHop(1_160L, 250L));
    }

    @Test
    void airborneAscendPressDoesNotHop() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();
        input.setOnGround(false, 900L);

        press(input, HybridFlightInput.ASCEND_ACTION, 1_000L);
        release(input, HybridFlightInput.ASCEND_ACTION, 1_120L);

        assertFalse(input.consumeHybridHop(1_130L, 250L));
    }

    @Test
    void withoutAChargedLaunchTheGroundedPressItselfHops() {
        assertTrue(HybridFlightInput.isHopRequest(InputActionTrigger.Started, true, false, -1L, 500.0));
        assertFalse(HybridFlightInput.isHopRequest(InputActionTrigger.Completed, true, false, -1L, 500.0));
        assertFalse(HybridFlightInput.isHopRequest(InputActionTrigger.Started, false, false, -1L, 500.0));
    }

    @Test
    void canceledActionReleasesTheKey() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        press(input, HybridFlightInput.FORWARD_ACTION, 1_000L);
        HybridFlightInput.onAction(input, CONFIG, HybridFlightInput.FORWARD_ACTION,
                InputActionTrigger.Canceled, 1_100L);

        assertEquals(0.0, input.getForwardAxis());
    }

    @Test
    void heldKeyKeepsInputFreshButNoKeyLetsItGoStale() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();
        press(input, HybridFlightInput.FORWARD_ACTION, 1_000L);

        HybridFlightInput.applyHeld(input, CONFIG, true, 5_000L);
        assertFalse(input.isStale(5_000L, 250L));

        release(input, HybridFlightInput.FORWARD_ACTION, 5_100L);
        HybridFlightInput.applyHeld(input, CONFIG, true, 9_000L);
        assertTrue(input.isStale(9_000L, 250L));
    }

    @Test
    void leftAndRightSetTheStrafeAxisAndCancelWhenBothHeld() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        press(input, HybridFlightInput.RIGHT_ACTION, 1_000L);
        assertEquals(1.0, input.getStrafeAxis());
        press(input, HybridFlightInput.LEFT_ACTION, 1_010L);
        assertEquals(0.0, input.getStrafeAxis());
        release(input, HybridFlightInput.RIGHT_ACTION, 1_020L);
        assertEquals(-1.0, input.getStrafeAxis());
    }

    @Test
    void flightGlidesOnWithoutAKeyUntilItStops() {
        assertEquals(1.0, HybridFlightInput.flightForwardAxis(0, true, 6.0));
        assertEquals(0.0, HybridFlightInput.flightForwardAxis(0, true, 0.1));
        // Drifting backward with no key is not a wish to keep backing up.
        assertEquals(0.0, HybridFlightInput.flightForwardAxis(0, true, -2.0));
    }

    @Test
    void backKeyBrakesAGlideAndGroundedWalkNeedsAKey() {
        assertEquals(-1.0, HybridFlightInput.flightForwardAxis(HybridFlightInput.BACK, true, 6.0));
        assertEquals(0.0, HybridFlightInput.flightForwardAxis(0, false, 6.0));
        assertEquals(1.0, HybridFlightInput.flightForwardAxis(HybridFlightInput.FORWARD, false, 0.0));
    }

    @Test
    void dismountNeedsAFreshPressAfterTheMountingPress() {
        long mountedAt = 10_000L;
        assertTrue(HybridFlightInput.isDismountRequest(
                HybridFlightInput.DISMOUNT_ACTION, InputActionTrigger.Started, mountedAt, mountedAt + 2_000L));
        // The interact press that mounted also starts this action.
        assertFalse(HybridFlightInput.isDismountRequest(
                HybridFlightInput.DISMOUNT_ACTION, InputActionTrigger.Started, mountedAt, mountedAt + 100L));
        assertFalse(HybridFlightInput.isDismountRequest(
                HybridFlightInput.DISMOUNT_ACTION, InputActionTrigger.Completed, mountedAt, mountedAt + 2_000L));
        assertFalse(HybridFlightInput.isDismountRequest(
                HybridFlightInput.FORWARD_ACTION, InputActionTrigger.Started, mountedAt, mountedAt + 2_000L));
    }

    @Test
    void groundedMountRunsByDefaultAndWalksWhileTheWalkKeyIsHeld() {
        var hybrid = CONFIG.getHybrid();

        HybridFlightInput.GroundGait plain = HybridFlightInput.groundGait(HybridFlightInput.FORWARD, false, hybrid);
        assertEquals(1.0, plain.speedMultiplier());
        assertTrue(plain.run());

        HybridFlightInput.GroundGait sprint = HybridFlightInput.groundGait(
                HybridFlightInput.FORWARD | HybridFlightInput.SPRINT, false, hybrid);
        assertEquals(hybrid.getGroundSprintMultiplier(), sprint.speedMultiplier());
        assertTrue(sprint.run());

        // The walk key wins over sprint.
        HybridFlightInput.GroundGait stroll = HybridFlightInput.groundGait(
                HybridFlightInput.FORWARD | HybridFlightInput.WALK | HybridFlightInput.SPRINT, false, hybrid);
        assertEquals(hybrid.getGroundWalkMultiplier(), stroll.speedMultiplier());
        assertFalse(stroll.run());

        HybridFlightInput.GroundGait backing = HybridFlightInput.groundGait(
                HybridFlightInput.BACK | HybridFlightInput.SPRINT, true, hybrid);
        assertEquals(hybrid.getGroundBackwardMultiplier(), backing.speedMultiplier());
        assertFalse(backing.run());
    }

    @Test
    void viewKeySwitchesTheViewOncePerPressAndHoldsNoKey() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        press(input, HybridFlightInput.VIEW_ACTION, 1_000L);
        assertTrue(input.isHybridRiderView());
        release(input, HybridFlightInput.VIEW_ACTION, 1_100L);
        assertTrue(input.isHybridRiderView());
        assertEquals(0, input.getHybridHeldKeys());

        press(input, HybridFlightInput.VIEW_ACTION, 1_200L);
        assertFalse(input.isHybridRiderView());
    }

    @Test
    void riderViewSitsAboveTheSeatUnlessTheConfigNamesAHeight() {
        assertEquals(3.2 + HybridFlightInput.RIDER_EYE_ABOVE_SEAT, HybridFlightInput.riderViewHeight(0.0, 3.2));
        assertEquals(6.0, HybridFlightInput.riderViewHeight(6.0, 3.2));
    }

    @Test
    void unrelatedActionChangesNothing() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        HybridFlightInput.onAction(input, CONFIG, "Other_Mod_Action", InputActionTrigger.Started, 1_000L);

        assertEquals(0, input.getHybridHeldKeys());
        assertEquals(0L, input.getLastInputAtMs());
    }

    private static void press(AvatarFlightInputComponent input, String action, long now) {
        HybridFlightInput.onAction(input, CONFIG, action, InputActionTrigger.Started, now);
    }

    private static void release(AvatarFlightInputComponent input, String action, long now) {
        HybridFlightInput.onAction(input, CONFIG, action, InputActionTrigger.Completed, now);
    }

    @Test
    void boostPressQueuesOneBoostAndHoldsNoKey() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();
        HybridFlightInput.onAction(input, CONFIG, HybridFlightInput.BOOST_ACTION,
                InputActionTrigger.Started, 1_000L);
        HybridFlightInput.onAction(input, CONFIG, HybridFlightInput.BOOST_ACTION,
                InputActionTrigger.Completed, 1_050L);
        assertEquals(0, input.getHybridHeldKeys());
        assertTrue(input.consumeReinsBoost(1_100L, 500L));
        assertFalse(input.consumeReinsBoost(1_100L, 500L));
    }

    @Test
    void freelookIsHeldLikeAnyOtherKeyAndMovesNothing() {
        int held = HybridFlightInput.update(0, HybridFlightInput.keyFor(HybridFlightInput.FREELOOK_ACTION),
                InputActionTrigger.Started);
        assertTrue(HybridFlightInput.freelookHeld(held));
        assertEquals(0.0, HybridFlightInput.forwardAxis(held));
        assertEquals(0.0, HybridFlightInput.strafeAxis(held));
        assertFalse(HybridFlightInput.freelookHeld(HybridFlightInput.update(held,
                HybridFlightInput.FREELOOK, InputActionTrigger.Canceled)));
    }

    @Test
    void abilityKeysAskForTheirSlotOnceForEachPress() {
        assertEquals(AvatarFlightCombatAbilitySlot.ABILITY_2, HybridFlightInput.abilityRequest(
                HybridFlightInput.ABILITY2_ACTION, InputActionTrigger.Started));
        assertEquals(AvatarFlightCombatAbilitySlot.ABILITY_3, HybridFlightInput.abilityRequest(
                HybridFlightInput.ABILITY3_ACTION, InputActionTrigger.Started));
        assertEquals(null, HybridFlightInput.abilityRequest(
                HybridFlightInput.ABILITY2_ACTION, InputActionTrigger.Completed));
        assertEquals(null, HybridFlightInput.abilityRequest(
                HybridFlightInput.BOOST_ACTION, InputActionTrigger.Started));
    }

    @Test
    void descentStopsSinkingWhenItsKeyIsReleased() {
        // Released: the sink from the descent is dropped.
        assertEquals(0.0, HybridFlightInput.verticalSpeedAfterDescent(true, false, -7.0));
        // Still held: the descent carries on.
        assertEquals(-7.0, HybridFlightInput.verticalSpeedAfterDescent(true, true, -7.0));
        // A glide or dive that was never a key descent keeps its own sink.
        assertEquals(-3.0, HybridFlightInput.verticalSpeedAfterDescent(false, false, -3.0));
    }
}
