package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightMountingSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies restoration placement distinguishes voluntary dismounts from exceptional cleanup. */
class MountedFlightRestorationPolicyTest {
    private final MountedFlightMountingSettings settings = new MountedFlightMountingSettings();

    /** Protects F-key dismount from reusing the takeoff-ground snapshot while airborne. */
    @Test
    void airborneNormalDismountUsesCurrentFlightPosition() {
        MountedFlightMountSessionComponent session = sessionWithOriginAndSafeGround();
        MountedFlightRestorationPolicy.Position current =
                new MountedFlightRestorationPolicy.Position(40.0, 70.0, 90.0, 1.25f);

        MountedFlightRestorationPolicy.Position selected = MountedFlightRestorationPolicy.select(
                session,
                settings,
                MountedFlightMountLifecycleService.EndReason.NORMAL,
                current,
                false
        );

        assertEquals(current, selected);
    }

    @Test
    void groundedNormalDismountKeepsLastSafeGroundBehavior() {
        MountedFlightMountSessionComponent session = sessionWithOriginAndSafeGround();
        MountedFlightRestorationPolicy.Position current =
                new MountedFlightRestorationPolicy.Position(40.0, 70.0, 90.0, 1.25f);

        MountedFlightRestorationPolicy.Position selected = MountedFlightRestorationPolicy.select(
                session,
                settings,
                MountedFlightMountLifecycleService.EndReason.NORMAL,
                current,
                true
        );

        assertEquals(new MountedFlightRestorationPolicy.Position(4.0, 5.0, 6.0, 0.75f), selected);
    }

    /** Prevents death cleanup from leaving the restored companion suspended at the rider's flight position. */
    @Test
    void exceptionalCleanupKeepsOriginalMountPosition() {
        MountedFlightMountSessionComponent session = sessionWithOriginAndSafeGround();
        MountedFlightRestorationPolicy.Position current =
                new MountedFlightRestorationPolicy.Position(40.0, 70.0, 90.0, 1.25f);

        MountedFlightRestorationPolicy.Position selected = MountedFlightRestorationPolicy.select(
                session,
                settings,
                MountedFlightMountLifecycleService.EndReason.PLAYER_DEAD,
                current,
                false
        );

        assertEquals(new MountedFlightRestorationPolicy.Position(1.0, 2.0, 3.0, 0.25f), selected);
    }

    /** Protects source-loss cleanup from returning the player to an unsafe airborne origin. */
    @Test
    void sourceMissingUsesLastSafeGround() {
        MountedFlightMountSessionComponent session = sessionWithOriginAndSafeGround();
        MountedFlightRestorationPolicy.Position current =
                new MountedFlightRestorationPolicy.Position(40.0, 320.0, 90.0, 1.25f);

        MountedFlightRestorationPolicy.Position selected = MountedFlightRestorationPolicy.select(
                session,
                settings,
                MountedFlightMountLifecycleService.EndReason.SOURCE_MISSING,
                current,
                false
        );
        MountedFlightRestorationPolicy.Position playerPosition =
                MountedFlightRestorationPolicy.selectPlayerPosition(
                        selected,
                        settings,
                        MountedFlightMountLifecycleService.EndReason.SOURCE_MISSING
                );

        MountedFlightRestorationPolicy.Position safeGround =
                new MountedFlightRestorationPolicy.Position(4.0, 5.0, 6.0, 0.75f);
        assertEquals(safeGround, selected);
        assertEquals(safeGround, playerPosition);
    }

    private static MountedFlightMountSessionComponent sessionWithOriginAndSafeGround() {
        MountedFlightMountSessionComponent session = new MountedFlightMountSessionComponent(
                "26684248-7c9d-4618-bb65-ced5c14bd04a", "default", "AHMountedFlight", 42L);
        session.captureOrigin(1.0, 2.0, 3.0, 0.25f);
        session.captureLastSafeGround(4.0, 5.0, 6.0, 0.75f);
        return session;
    }
}
