package com.alechilles.alecstamework.mountedflight;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.alechilles.alecstamework.mountedflight.MountedFlightSeatRecovery.Action;
import org.junit.jupiter.api.Test;

class MountedFlightSeatRecoveryTest {
    private static final int GRACE = 5;

    @Test
    void riderStillOnTheMountIsSeatedAgain() {
        // A paused world teleports the rider in place, which strips the seat.
        assertEquals(Action.RESEAT, MountedFlightSeatRecovery.decide(false, 9.0, 0, 1, GRACE));
    }

    @Test
    void riderMovedAwayIsLetGoAfterTheGrace() {
        double far = 100.0 * 100.0;
        assertEquals(Action.WAIT, MountedFlightSeatRecovery.decide(false, far, 0, GRACE, GRACE));
        assertEquals(Action.END, MountedFlightSeatRecovery.decide(false, far, 0, GRACE + 1, GRACE));
        assertEquals(Action.END, MountedFlightSeatRecovery.decide(false, Double.NaN, 0, GRACE + 1, GRACE));
    }

    @Test
    void riderWhoKeepsLosingTheSeatIsLetGo() {
        assertEquals(Action.WAIT, MountedFlightSeatRecovery.decide(false, 9.0, 10, 1, GRACE));
        assertEquals(Action.END, MountedFlightSeatRecovery.decide(false, 9.0, 10, GRACE + 1, GRACE));
    }

    @Test
    void riderInAnotherSeatIsNotPulledBack() {
        assertEquals(Action.END, MountedFlightSeatRecovery.decide(true, 9.0, 0, GRACE + 1, GRACE));
    }
}
