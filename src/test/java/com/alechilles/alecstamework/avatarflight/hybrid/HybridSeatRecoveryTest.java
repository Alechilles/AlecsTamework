package com.alechilles.alecstamework.avatarflight.hybrid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.alechilles.alecstamework.avatarflight.hybrid.HybridSeatRecovery.Action;
import org.junit.jupiter.api.Test;

class HybridSeatRecoveryTest {
    private static final int GRACE = 5;

    @Test
    void riderStillOnTheMountIsSeatedAgain() {
        // A paused world teleports the rider in place, which strips the seat.
        assertEquals(Action.RESEAT, HybridSeatRecovery.decide(false, 9.0, 0, 1, GRACE));
    }

    @Test
    void riderMovedAwayIsLetGoAfterTheGrace() {
        double far = 100.0 * 100.0;
        assertEquals(Action.WAIT, HybridSeatRecovery.decide(false, far, 0, GRACE, GRACE));
        assertEquals(Action.END, HybridSeatRecovery.decide(false, far, 0, GRACE + 1, GRACE));
        assertEquals(Action.END, HybridSeatRecovery.decide(false, Double.NaN, 0, GRACE + 1, GRACE));
    }

    @Test
    void riderWhoKeepsLosingTheSeatIsLetGo() {
        assertEquals(Action.WAIT, HybridSeatRecovery.decide(false, 9.0, 10, 1, GRACE));
        assertEquals(Action.END, HybridSeatRecovery.decide(false, 9.0, 10, GRACE + 1, GRACE));
    }

    @Test
    void riderInAnotherSeatIsNotPulledBack() {
        assertEquals(Action.END, HybridSeatRecovery.decide(true, 9.0, 0, GRACE + 1, GRACE));
    }
}
