package com.alechilles.alecstamework.avatarflight.hybrid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers how the hybrid mount's body turns toward the rider's look. */
class HybridFlightSteeringTest {
    private static final float DT = 1.0f / 30.0f;
    private static final HybridFlightSteering.Tuning TUNING = new HybridFlightSteering.Tuning(
            8.0f, (float) Math.toRadians(360.0), (float) Math.toRadians(240.0),
            (float) Math.toRadians(50.0), (float) Math.toRadians(35.0), 0.35f);

    @Test
    void yawTurnsTheShortWayAcrossTheSeam() {
        float start = (float) Math.toRadians(170.0);
        float look = (float) Math.toRadians(-170.0);

        HybridFlightSteering.Angles next = HybridFlightSteering.step(
                new HybridFlightSteering.Angles(start, 0.0f, 0.0f), look, 0.0f, DT, TUNING);

        // The short way from 170 to -170 degrees is +20 degrees, through 180.
        float turned = HybridFlightSteering.wrapPi(next.yaw() - start);
        assertTrue(turned > 0.0f, "turned " + Math.toDegrees(turned));
        assertTrue(turned < Math.toRadians(20.0));
    }

    @Test
    void yawStepNeverExceedsTheRateCap() {
        HybridFlightSteering.Angles next = HybridFlightSteering.step(
                new HybridFlightSteering.Angles(0.0f, 0.0f, 0.0f), (float) Math.toRadians(179.0), 0.0f, DT, TUNING);

        assertEquals(Math.toRadians(360.0) * DT, Math.abs(next.yaw()), 1.0e-5);
    }

    @Test
    void zeroGainTurnsAtTheCappedRate() {
        HybridFlightSteering.Tuning noGain = new HybridFlightSteering.Tuning(
                0.0f, (float) Math.toRadians(90.0), (float) Math.toRadians(90.0),
                (float) Math.toRadians(50.0), 0.0f, 0.0f);

        HybridFlightSteering.Angles next = HybridFlightSteering.step(
                new HybridFlightSteering.Angles(0.0f, 0.0f, 0.0f), (float) Math.toRadians(45.0), 0.0f, DT, noGain);

        assertEquals(Math.toRadians(90.0) * DT, next.yaw(), 1.0e-5);
    }

    @Test
    void pitchStaysWithinTheBodyLimit() {
        HybridFlightSteering.Angles body = new HybridFlightSteering.Angles(0.0f, 0.0f, 0.0f);
        for (int tick = 0; tick < 120; tick++) {
            body = HybridFlightSteering.step(body, 0.0f, (float) Math.toRadians(85.0), DT, TUNING);
        }

        assertEquals(Math.toRadians(50.0), body.pitch(), 1.0e-4);
    }

    @Test
    void turningBanksIntoTheTurnWithinTheRollLimit() {
        HybridFlightSteering.Angles body = new HybridFlightSteering.Angles(0.0f, 0.0f, 0.0f);
        for (int tick = 0; tick < 10; tick++) {
            body = HybridFlightSteering.step(body, body.yaw() + 2.0f, 0.0f, DT, TUNING);
        }

        assertTrue(body.roll() > 0.0f);
        assertTrue(body.roll() <= Math.toRadians(35.0) + 1.0e-5);
    }

    @Test
    void nonFiniteLookOrBodyLeavesFiniteAngles() {
        HybridFlightSteering.Angles next = HybridFlightSteering.step(
                new HybridFlightSteering.Angles(Float.NaN, Float.POSITIVE_INFINITY, 0.3f),
                Float.NaN, Float.NaN, DT, TUNING);

        assertEquals(0.0f, next.yaw());
        assertEquals(0.0f, next.pitch());
        assertTrue(Float.isFinite(next.roll()));
    }

    @Test
    void groundWalkStrafesToTheBodysRightAndDiagonalsAreNoFaster() {
        // Yaw 0 faces -Z, so right is +X.
        HybridFlightSteering.Heading right = HybridFlightSteering.groundHeading(0.0f, 0.0, 1.0);
        assertEquals(1.0, right.x(), 1.0e-9);
        assertEquals(0.0, right.z(), 1.0e-9);

        HybridFlightSteering.Heading diagonal = HybridFlightSteering.groundHeading(0.0f, 1.0, -1.0);
        assertTrue(diagonal.x() < 0.0 && diagonal.z() < 0.0);
        assertEquals(1.0, Math.hypot(diagonal.x(), diagonal.z()), 1.0e-9);

        assertTrue(!HybridFlightSteering.groundHeading(0.0f, 0.0, 0.0).isMoving());
    }

    @Test
    void groundedBodyFacesTheWayItWalksAndBacksUpAtAnAngle() {
        float lookYaw = 0.7f;
        // Strafing right: a body turned by the offset walks straight ahead along the strafe.
        assertSameHeading(
                HybridFlightSteering.groundHeading(lookYaw, 0.0, 1.0),
                HybridFlightSteering.groundHeading(
                        lookYaw + HybridFlightSteering.groundFacingOffset(0.0, 1.0), 1.0, 0.0));
        // Forward and left: it faces the diagonal.
        assertSameHeading(
                HybridFlightSteering.groundHeading(lookYaw, 1.0, -1.0),
                HybridFlightSteering.groundHeading(
                        lookYaw + HybridFlightSteering.groundFacingOffset(1.0, -1.0), 1.0, 0.0));
        // Back and right: it faces away from the travel direction, so it is still backing up.
        assertSameHeading(
                HybridFlightSteering.groundHeading(lookYaw, -1.0, 1.0),
                HybridFlightSteering.groundHeading(
                        lookYaw + HybridFlightSteering.groundFacingOffset(-1.0, 1.0), -1.0, 0.0));
        // Straight forward or back keeps facing the look.
        assertEquals(0.0f, HybridFlightSteering.groundFacingOffset(1.0, 0.0));
        assertEquals(0.0f, HybridFlightSteering.groundFacingOffset(-1.0, 0.0));
    }

    private static void assertSameHeading(HybridFlightSteering.Heading expected,
                                          HybridFlightSteering.Heading actual) {
        assertEquals(expected.x(), actual.x(), 1.0e-6);
        assertEquals(expected.z(), actual.z(), 1.0e-6);
    }
}
