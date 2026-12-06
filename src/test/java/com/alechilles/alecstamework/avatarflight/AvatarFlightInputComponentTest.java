package com.alechilles.alecstamework.avatarflight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests one-shot input state stored beside the held movement intent. */
class AvatarFlightInputComponentTest {

    @Test
    void reinsBoostIsConsumedOnceWithinIntentWindow() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.queueReinsBoost(1_000L);

        assertTrue(input.consumeReinsBoost(1_200L, 1_000L));
        assertFalse(input.consumeReinsBoost(1_200L, 1_000L));
    }

    @Test
    void staleReinsBoostIsConsumedWithoutApplying() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.queueReinsBoost(1_000L);

        assertFalse(input.consumeReinsBoost(2_001L, 1_000L));
        assertFalse(input.consumeReinsBoost(2_001L, 1_000L));
    }

    @Test
    void sprintBoostIsQueuedOnlyOnRisingEdge() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.updateSprinting(false, 900L);
        input.updateSprinting(true, 1_000L);
        input.updateSprinting(true, 1_100L);

        assertTrue(input.consumeSprintBoost(1_150L, 1_000L));
        assertFalse(input.consumeSprintBoost(1_150L, 1_000L));

        input.updateSprinting(true, 1_200L);
        assertFalse(input.consumeSprintBoost(1_250L, 1_000L),
                "holding sprint must not queue another boost after the first press is consumed");

        input.updateSprinting(false, 1_300L);
        input.updateSprinting(true, 1_400L);
        assertTrue(input.consumeSprintBoost(1_450L, 1_000L));
    }

    @Test
    void staleSprintBoostIsConsumedWithoutApplying() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.updateSprinting(true, 1_000L);

        assertFalse(input.consumeSprintBoost(2_001L, 1_000L));
        assertFalse(input.consumeSprintBoost(2_001L, 1_000L));
    }

    @Test
    void launchReleaseIsQueuedOnceWithHoldDuration() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.beginLaunchCharge(1_000L);
        input.queueLaunchRelease(1_750L);

        assertFalse(input.isLaunchCharging());
        assertEquals(750L, input.getLaunchHoldMs());
        assertTrue(input.consumeLaunchRelease(1_800L, 1_000L));
        assertEquals(750L, input.getLaunchHoldMs(),
                "movement reads the queued hold duration after consuming the release intent");
        assertFalse(input.consumeLaunchRelease(1_800L, 1_000L));
    }

    @Test
    void staleLaunchReleaseIsConsumedWithoutApplying() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.beginLaunchCharge(1_000L);
        input.queueLaunchRelease(1_750L);

        assertFalse(input.consumeLaunchRelease(2_801L, 1_000L));
        assertEquals(750L, input.getLaunchHoldMs());
        assertFalse(input.consumeLaunchRelease(2_801L, 1_000L));
    }

    @Test
    void repeatedLaunchBeginKeepsOriginalStartTime() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.beginLaunchCharge(1_000L);
        input.beginLaunchCharge(1_500L);
        input.queueLaunchRelease(1_750L);

        assertEquals(750L, input.getLaunchHoldMs());
        assertTrue(input.consumeLaunchRelease(1_800L, 1_000L));
    }

    @Test
    void pendingFullChargeReleaseCannotBeOverwrittenByPacketStateChatter() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.beginLaunchCharge(1_000L);
        input.queueLaunchRelease(4_000L);
        input.beginLaunchCharge(4_050L);
        input.queueLaunchRelease(4_100L);

        assertTrue(input.consumeLaunchRelease(4_150L, 1_000L));
        assertEquals(3_000L, input.getLaunchHoldMs(),
                "a queued full-charge release must remain authoritative until the movement tick consumes it");
    }

    @Test
    void cancellingLaunchChargePreventsReleaseQueue() {
        AvatarFlightInputComponent input = new AvatarFlightInputComponent();

        input.beginLaunchCharge(1_000L);
        input.cancelLaunchCharge();
        input.queueLaunchRelease(1_750L);

        assertFalse(input.isLaunchCharging());
        assertEquals(0L, input.getLaunchHoldMs());
        assertFalse(input.consumeLaunchRelease(1_800L, 1_000L));
    }
}
