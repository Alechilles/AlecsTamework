package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountedFlightControllerTest {
    private static final TwMountedFlightConfig CONFIG = TwMountedFlightConfig.defaultConfig();
    private static final double EPSILON = 0.00001;

    @Test
    void groundedWithoutJumpDoesNotApplyVelocity() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(3.0, 0.0, 0.0, 0L, 0L),
                input(0.0, false, false, false, true, 0.0)
        );

        assertEquals(MountedFlightMode.GROUNDED, output.mode());
        assertFalse(output.applyVelocity());
    }

    @Test
    void neutralTuningPreservesPriorControllerOutput() {
        MountedFlightController.State state = new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L);
        MountedFlightController.Input input = input(1.0, false, false, true, false, Math.toRadians(30.0));

        MountedFlightController.Output prior = MountedFlightController.update(state, input, CONFIG, 0.1, 1000L);
        MountedFlightController.Output tuned = MountedFlightController.update(
                state, input, CONFIG, MountedFlightProgressionTuning.neutral(), 0.1, 1000L);

        assertEquals(prior.velocityX(), tuned.velocityX(), EPSILON);
        assertEquals(prior.velocityY(), tuned.velocityY(), EPSILON);
        assertEquals(prior.velocityZ(), tuned.velocityZ(), EPSILON);
        assertEquals(prior.mode(), tuned.mode());
    }

    @Test
    void boostImpulseMultiplierChangesOnlyAppliedBoostImpulse() {
        MountedFlightController.State state = groundedState(0.0, 0.0, 0.0);
        MountedFlightController.Input input = input(0.0, false, false, true, true, 0.0);

        MountedFlightController.Output neutral = update(state, input, MountedFlightProgressionTuning.neutral());
        MountedFlightController.Output boosted = update(
                state, input, new MountedFlightProgressionTuning(1.0, 1.0, 1.0, 1.15, 1.0, 1.0));

        assertTrue(boosted.boostApplied());
        assertEquals(neutral.velocityX(), boosted.velocityX(), EPSILON);
        assertEquals(neutral.velocityY(), boosted.velocityY(), EPSILON);
        assertTrue(boosted.velocityZ() < neutral.velocityZ());
    }

    @Test
    void glideSinkMultiplierReducesOnlyUnpoweredGlideSink() {
        MountedFlightController.State state = new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L);
        MountedFlightController.Input input = input(1.0, false, false, false, false, 0.0);

        MountedFlightController.Output neutral = MountedFlightController.update(
                state, input, CONFIG, MountedFlightProgressionTuning.neutral(), 5.0, 1000L);
        MountedFlightController.Output reducedSink = MountedFlightController.update(
                state, input, CONFIG, new MountedFlightProgressionTuning(1.0, 1.0, 1.0, 1.0, 0.86, 1.0),
                5.0, 1000L);

        assertTrue(reducedSink.velocityY() > neutral.velocityY());
        assertEquals(neutral.velocityX(), reducedSink.velocityX(), EPSILON);
        assertEquals(neutral.velocityZ(), reducedSink.velocityZ(), EPSILON);
    }

    @Test
    void climbLiftMultiplierChangesPitchUpLift() {
        MountedFlightController.State state = new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L);
        MountedFlightController.Input input = input(1.0, false, false, false, false, Math.toRadians(45.0));

        MountedFlightController.Output neutral = update(state, input, MountedFlightProgressionTuning.neutral());
        MountedFlightController.Output lifted = update(
                state, input, new MountedFlightProgressionTuning(1.0, 1.0, 1.0, 1.0, 1.0, 1.12));

        assertTrue(lifted.velocityY() > neutral.velocityY());
    }

    @Test
    void groundedFlapActionCanStartMountedFlight() {
        MountedFlightController.Output output = update(
                groundedState(0.0, 0.0, 0.0),
                input(0.0, true, false, false, true, 0.0)
        );

        assertTrue(output.applyVelocity(),
                "Flightmaster's Talisman flap is an explicit flight entry action even from grounded mode");
        assertTrue(output.jumpApplied());
    }

    @Test
    void fallingWithoutExplicitEntryStaysGrounded() {
        MountedFlightController.Output output = update(
                groundedState(0.0, -1.0, 0.0),
                input(0.0, false, false, false, false, 0.0)
        );

        assertEquals(MountedFlightMode.GROUNDED, output.mode(),
                "walking off a ledge should not activate hover or glide by itself");
        assertFalse(output.applyVelocity());
    }

    @Test
    void airborneFlapActionFromGroundedStateEntersMountedFlight() {
        MountedFlightController.Output output = update(
                groundedState(0.0, -1.0, 0.0),
                input(0.0, true, false, false, false, 0.0)
        );

        assertTrue(output.applyVelocity(),
                "Flightmaster's Talisman flap can explicitly enter mounted flight while falling");
        assertTrue(output.jumpApplied());
    }

    @Test
    void enteringFluidHandsActiveFlightBackToNativeMovement() {
        MountedFlightController.State active = new MountedFlightController.State(
                4.0, -3.0, -12.0, 0L, 0L, 0.5, 0.5, 0L, MountedFlightMode.FORWARD_FLIGHT);
        MountedFlightController.Input input = new MountedFlightController.Input(
                1.0, 0.0, 0.0, true, false, true, false, false, 0.0, 0.0,
                true, true, true, 0L, false, true);

        MountedFlightController.Output output = update(active, input);

        assertEquals(MountedFlightMode.GROUNDED, output.mode());
        assertFalse(output.applyVelocity());
        assertFalse(output.jumpApplied(), "a flap must not reassert custom flight while swimming");
        assertFalse(output.boostApplied(), "a boost must not reassert custom flight while swimming");
        assertEquals(0.0, output.velocityX(), 0.00001);
        assertEquals(0.0, output.velocityY(), 0.00001);
        assertEquals(0.0, output.velocityZ(), 0.00001);
    }

    @Test
    void groundedBoostActionCanStartMountedFlight() {
        MountedFlightController.Output output = update(
                groundedState(0.0, 0.0, 0.0),
                input(0.0, false, false, true, true, 0.0)
        );

        assertEquals(MountedFlightMode.FORWARD_FLIGHT, output.mode());
        assertTrue(output.applyVelocity(),
                "Flightmaster's Talisman boost should enter mounted flight before applying boost impulse");
        assertTrue(output.boostApplied());
    }

    @Test
    void idleAirborneHoversInsteadOfGlidingForward() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(6.0, -2.0, 0.0, 0L, 0L),
                input(0.0, false, false, false, false, 0.0)
        );

        assertEquals(MountedFlightMode.HOVER, output.mode());
        assertTrue(Math.abs(output.velocityX()) < 6.0);
        assertTrue(Math.abs(output.velocityY()) < 2.0);
    }

    @Test
    void forwardInputStartsForwardFlight() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(1.0, false, false, false, false, 0.0)
        );

        assertEquals(MountedFlightMode.FORWARD_FLIGHT, output.mode());
        assertTrue(output.velocityZ() < 0.0);
        assertTrue(Math.hypot(output.velocityX(), output.velocityZ())
                        >= CONFIG.getMovement().getGlideStartKickSpeed(),
                "forward input from hover should seed enough speed to actually start gliding");
        assertTrue(output.applyVelocity());
    }

    @Test
    void pitchDownForwardInputStartsFromHoverWithoutStrafeKick() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(-45.0))
        );

        assertEquals(MountedFlightMode.FORWARD_FLIGHT, output.mode());
        assertTrue(output.velocityZ() < 0.0,
                "looking down while holding forward should start forward glide without needing A/D first");
        assertTrue(output.velocityY() < 0.0);
        assertTrue(Math.hypot(output.velocityX(), output.velocityZ())
                        >= CONFIG.getMovement().getGlideStartKickSpeed(),
                "pitch-down start should still use only the modest configured start kick");
    }

    @Test
    void backwardInputBrakesForwardVelocity() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -6.0, 0L, 0L),
                input(-1.0, false, false, false, false, 0.0)
        );

        assertEquals(MountedFlightMode.BRAKING, output.mode());
        assertTrue(Math.abs(output.velocityZ()) < 6.0);
    }

    @Test
    void backwardInputFromRestMovesSlowlyBackward() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(-1.0, false, false, false, false, 0.0)
        );

        assertEquals(MountedFlightMode.BACKING, output.mode());
        assertTrue(output.velocityZ() > 0.0);
    }

    @Test
    void explicitAirbrakeBrakesForwardVelocityWithoutBackingUp() {
        MountedFlightController.Output braking = update(
                new MountedFlightController.State(0.0, 0.0, -6.0, 0L, 0L),
                input(0.0, false, false, false, false, true, 0.0)
        );
        MountedFlightController.Output stationary = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(0.0, false, false, false, false, true, 0.0)
        );

        assertEquals(MountedFlightMode.BRAKING, braking.mode());
        assertTrue(Math.abs(braking.velocityZ()) < 6.0);
        assertTrue(stationary.velocityZ() <= 0.0, "right-click airbrake must not become reverse thrust");
    }

    @Test
    void explicitAirbrakeWinsOverForwardInputAndHoversVertically() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, -4.0, -12.0, 0L, 0L),
                input(1.0, false, false, false, false, true, Math.toRadians(-45.0))
        );

        assertEquals(MountedFlightMode.BRAKING, output.mode());
        assertTrue(Math.abs(output.velocityZ()) < 12.0);
        assertTrue(Math.abs(output.velocityY()) < 4.0);
        assertEquals(-10.2, output.velocityZ(), 0.00001);
        assertEquals(-2.2, output.velocityY(), 0.00001);
    }

    @Test
    void airbrakeAppliedReportsOnlyAcceptedActivationEdge() {
        MountedFlightController.State active = new MountedFlightController.State(
                0.0, 0.0, -8.0, 0L, 0L, 0.0, 0.0, 0L, MountedFlightMode.FORWARD_FLIGHT);
        MountedFlightController.Output activated = update(
                active,
                airbrakeInput(false, true)
        );
        MountedFlightController.Output sustained = update(
                active,
                airbrakeInput(false, false)
        );
        MountedFlightController.Output grounded = update(
                new MountedFlightController.State(
                        0.0, 0.0, 0.0, 0L, 0L, 0.0, 0.0, 0L, MountedFlightMode.GROUNDED),
                airbrakeInput(true, true)
        );

        assertTrue(activated.airbrakeApplied());
        assertFalse(sustained.airbrakeApplied(), "holding airbrake must not replay its activation cue");
        assertFalse(grounded.airbrakeApplied(), "grounded airbrake input is not an accepted flight action");
    }

    @Test
    void strafeInputAppliesLateralVelocity() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(0.0, 1.0, false, false, false, false, 0.0)
        );

        assertEquals(MountedFlightMode.HOVER, output.mode());
        assertTrue(output.velocityX() > 0.0);
        assertEquals(0.0, output.velocityZ(), 0.00001);
        assertTrue(output.applyVelocity());
    }

    @Test
    void crouchAppliesConfiguredDescentOnlyWhileHeld() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 1.0, 0.0, 0L, 0L),
                input(0.0, false, true, false, false, 0.0)
        );
        MountedFlightController.Output released = update(
                new MountedFlightController.State(output.velocityX(), output.velocityY(), output.velocityZ(), 0L, 0L),
                input(0.0, false, false, false, false, 0.0)
        );

        assertEquals(MountedFlightMode.DESCENDING, output.mode());
        assertEquals(-CONFIG.getMovement().getDescendSpeed(), output.velocityY(), 0.00001);
        assertTrue(released.velocityY() > output.velocityY(),
                "crouch descent must not remain stuck after the live crouch state clears");
    }

    @Test
    void positiveVerticalIntentAppliesCooldownLimitedJump() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(0.0, 0.0, 1.0, false, false, false, false, 0.0)
        );

        assertTrue(output.jumpApplied());
        assertTrue(output.velocityY() > 0.0);
    }

    @Test
    void flapIntentBlockedByResourceGateDoesNotApplyUpwardVelocity() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(0.0, 0.0, true, false, false, false, false, 0.0, false, true)
        );

        assertFalse(output.jumpApplied());
        assertEquals(0.0, output.velocityY(), 0.00001);
    }

    @Test
    void negativeVerticalIntentAppliesConfiguredDescent() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 1.0, 0.0, 0L, 0L),
                input(0.0, 0.0, -1.0, false, false, false, false, 0.0)
        );

        assertEquals(MountedFlightMode.DESCENDING, output.mode());
        assertEquals(-CONFIG.getMovement().getDescendSpeed(), output.velocityY(), 0.00001);
    }

    @Test
    void heldJumpRepeatsOnlyWhenCooldownAllows() {
        MountedFlightController.Output first = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(0.0, true, false, false, false, 0.0),
                CONFIG,
                0.1,
                1000L
        );
        MountedFlightController.Output blocked = MountedFlightController.update(
                new MountedFlightController.State(first.velocityX(), first.velocityY(), first.velocityZ(),
                        first.nextJumpAtMs(), 0L),
                input(0.0, true, false, false, false, 0.0),
                CONFIG,
                0.1,
                1100L
        );
        MountedFlightController.Output repeated = MountedFlightController.update(
                new MountedFlightController.State(blocked.velocityX(), blocked.velocityY(), blocked.velocityZ(),
                        blocked.nextJumpAtMs(), 0L),
                input(0.0, true, false, false, false, 0.0),
                CONFIG,
                0.1,
                first.nextJumpAtMs()
        );

        assertTrue(first.jumpApplied());
        assertFalse(blocked.jumpApplied());
        assertTrue(repeated.jumpApplied());
    }

    @Test
    void pitchUpTradesForwardSpeedForAltitude() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(45.0))
        );

        assertTrue(Math.abs(output.velocityZ()) < 10.0);
        assertTrue(output.velocityY() > 3.0,
                "pitch-up should carve the glide vector upward immediately, not add only a tiny hover-like lift");
    }

    @Test
    void pitchUpRedirectsGlideMomentumIntoClimbWithoutStalling() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -14.0, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(45.0))
        );

        assertTrue(Math.abs(output.velocityZ()) > 8.0,
                "pitch-up should retain forward glide instead of hard-stalling");
        assertTrue(Math.abs(output.velocityZ()) < 13.95,
                "pitch-up should spend forward speed gradually instead of dumping it into a stall");
        assertTrue(output.velocityY() > 4.0,
                "pitch-up should create a bird-like climbing arc quickly");
    }

    @Test
    void pitchUpConvertsDiveEnergyIntoSustainedClimbInsteadOfImmediateStall() {
        MountedFlightController.State state = new MountedFlightController.State(0.0, -10.0, -14.0, 0L, 0L);
        MountedFlightController.Output output = null;
        double altitudeChange = 0.0;
        for (int tick = 0; tick < 4; tick++) {
            output = update(state, input(1.0, false, false, false, false, Math.toRadians(45.0)));
            altitudeChange += output.velocityY() * 0.1;
            state = new MountedFlightController.State(
                    output.velocityX(),
                    output.velocityY(),
                    output.velocityZ(),
                    output.nextJumpAtMs(),
                    output.nextBoostAtMs()
            );
        }

        double horizontalSpeed = Math.sqrt(output.velocityX() * output.velocityX()
                + output.velocityZ() * output.velocityZ());
        assertTrue(horizontalSpeed > 4.5,
                "pulling up from a dive should not hard-stall after only a few ticks");
        assertTrue(output.velocityY() > 3.0,
                "dive speed should keep converting into upward climb during the pull-up");
        assertTrue(altitudeChange > 0.0,
                "a fast dive should buy back noticeable altitude before momentum is spent");
    }

    @Test
    void pitchUpRetainsForwardSpeedWhileConvertingDiveEnergyIntoLift() {
        MountedFlightController.State state = new MountedFlightController.State(0.0, -10.0, -14.0, 0L, 0L);
        MountedFlightController.Output output = null;
        for (int tick = 0; tick < 4; tick++) {
            output = update(state, input(1.0, false, false, false, false, Math.toRadians(45.0)));
            state = new MountedFlightController.State(
                    output.velocityX(),
                    output.velocityY(),
                    output.velocityZ(),
                    output.nextJumpAtMs(),
                    output.nextBoostAtMs()
            );
        }

        double horizontalSpeed = Math.sqrt(output.velocityX() * output.velocityX()
                + output.velocityZ() * output.velocityZ());
        assertTrue(horizontalSpeed > 9.0,
                "pulling up should keep clear forward flight speed while the dive converts into lift");
        assertTrue(output.velocityY() > 3.0,
                "retaining forward speed must not remove the climb gained from the dive");
    }

    @Test
    void pitchUpTurnPreservesHorizontalMomentumBeforeTradingSpeed() {
        MountedFlightController.Output output = MountedFlightController.update(
                new MountedFlightController.State(10.0, 0.0, 0.0, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(22.0)),
                CONFIG,
                0.1,
                1000L
        );

        assertEquals(MountedFlightMode.FORWARD_FLIGHT, output.mode());
        assertTrue(output.velocityZ() < -7.0,
                "sharp turns while pitched up should carry existing horizontal speed into the new glide direction");
        assertTrue(output.velocityY() > 0.0);
    }

    @Test
    void sharpPitchUpTurnDoesNotCreateExtraHorizontalSpeed() {
        MountedFlightController.Output output = MountedFlightController.update(
                new MountedFlightController.State(10.0, 0.0, 0.0, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(45.0)),
                CONFIG,
                0.1,
                1000L
        );

        double horizontalSpeed = Math.sqrt(output.velocityX() * output.velocityX()
                + output.velocityZ() * output.velocityZ());
        assertTrue(horizontalSpeed <= 10.0,
                "sharp pitch-up turns should redirect existing speed, not create extra horizontal speed");
    }

    @Test
    void pitchUpTradesMomentumForAltitudeWithoutFreshForwardInput() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                input(0.0, false, false, false, false, Math.toRadians(45.0))
        );

        assertTrue(Math.abs(output.velocityZ()) < 9.0);
        assertTrue(output.velocityY() > 0.0);
    }

    @Test
    void heldForwardDoesNotCancelPitchUpSpeedSpend() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(45.0))
        );

        assertTrue(Math.abs(output.velocityZ()) < 10.0,
                "holding forward must not refill the speed that pitch-up is spending");
        assertTrue(output.velocityY() > 0.0);
    }

    @Test
    void pitchUpCannotGenerateLiftWithoutForwardSpeedToSpend() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(0.0, false, false, false, false, Math.toRadians(45.0))
        );

        assertEquals(MountedFlightMode.HOVER, output.mode());
        assertEquals(0.0, output.velocityY(), 0.00001);
        assertTrue(output.horizontalIdle());
    }

    @Test
    void pitchDownTradesAltitudeForSpeed() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -4.0, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(-45.0))
        );

        assertTrue(Math.abs(output.velocityZ()) > 4.0);
        assertTrue(output.velocityY() < 0.0);
    }

    @Test
    void neutralForwardFromStallRecoversOnlyModestSpeedAndSinksHarder() {
        MountedFlightController.State state = new MountedFlightController.State(0.0, 0.0, -1.0, 0L, 0L);
        MountedFlightController.Output output = null;
        for (int tick = 0; tick < 10; tick++) {
            output = update(
                    state,
                    input(1.0, false, false, false, false, 0.0)
            );
            state = new MountedFlightController.State(
                    output.velocityX(),
                    output.velocityY(),
                    output.velocityZ(),
                    output.nextJumpAtMs(),
                    output.nextBoostAtMs()
            );
        }

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed <= CONFIG.getMovement().getNeutralGlideSpeed(),
                "level forward glide must not refill full cruise speed after a stall");
        assertTrue(horizontalSpeed < CONFIG.getMovement().getMaxForwardSpeed() * 0.5,
                "stall recovery should remain a modest glide speed unless the player dives or boosts");
        assertTrue(output.velocityY() < -1.5,
                "near-stall glide should sink noticeably instead of hovering in place");
    }

    @Test
    void neutralForwardGlideDecaysHighSpeedInsteadOfHoldingCruise() {
        MountedFlightController.State state = new MountedFlightController.State(
                0.0,
                0.0,
                -CONFIG.getMovement().getMaxForwardSpeed(),
                0L,
                0L
        );
        MountedFlightController.Output output = null;
        for (int tick = 0; tick < 20; tick++) {
            output = update(
                    state,
                    input(1.0, false, false, false, false, 0.0)
            );
            state = new MountedFlightController.State(
                    output.velocityX(),
                    output.velocityY(),
                    output.velocityZ(),
                    output.nextJumpAtMs(),
                    output.nextBoostAtMs()
            );
        }

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed < CONFIG.getMovement().getMaxForwardSpeed() - 0.2,
                "unpowered level glide should bleed speed gradually over time");
        assertTrue(horizontalSpeed > CONFIG.getMovement().getNeutralGlideSpeed(),
                "neutral glide should not snap down toward stall speed after only a couple seconds");
    }

    @Test
    void flatForwardGlideEventuallyFallsBelowNeutralCruise() {
        MountedFlightController.State state = new MountedFlightController.State(
                0.0,
                -CONFIG.getMovement().getGlideSinkSpeed(),
                -CONFIG.getMovement().getNeutralGlideSpeed(),
                0L,
                0L
        );
        MountedFlightController.Output output = null;
        for (int tick = 0; tick < 120; tick++) {
            output = update(
                    state,
                    input(1.0, false, false, false, false, 0.0)
            );
            state = new MountedFlightController.State(
                    output.velocityX(),
                    output.velocityY(),
                    output.velocityZ(),
                    output.nextJumpAtMs(),
                    output.nextBoostAtMs()
            );
        }

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed < CONFIG.getMovement().getNeutralGlideSpeed() - 1.0,
                "flat unpowered flight should keep bleeding speed instead of preserving neutral cruise forever");
        assertTrue(output.velocityY() < -CONFIG.getMovement().getGlideSinkSpeed() * 2.0,
                "slowing below neutral cruise should increase sink instead of preserving the old vertical velocity");
    }

    @Test
    void shallowNegativePitchDoesNotBleedSpeedFasterThanShallowClimb() {
        MountedFlightController.State shallowDiveState = new MountedFlightController.State(
                0.0,
                0.0,
                -CONFIG.getMovement().getMaxForwardSpeed(),
                0L,
                0L
        );
        MountedFlightController.State shallowClimbState = shallowDiveState;
        MountedFlightController.Output shallowDive = null;
        MountedFlightController.Output shallowClimb = null;
        for (int tick = 0; tick < 40; tick++) {
            shallowDive = update(
                    shallowDiveState,
                    input(1.0, false, false, false, false, Math.toRadians(-3.0))
            );
            shallowClimb = update(
                    shallowClimbState,
                    input(1.0, false, false, false, false, Math.toRadians(10.0))
            );
            shallowDiveState = stateFrom(shallowDive);
            shallowClimbState = stateFrom(shallowClimb);
        }

        double shallowDiveSpeed = Math.hypot(shallowDive.velocityX(), shallowDive.velocityZ());
        double shallowClimbSpeed = Math.hypot(shallowClimb.velocityX(), shallowClimb.velocityZ());
        assertTrue(shallowDiveSpeed >= shallowClimbSpeed - 0.1,
                "neutral/shallow downward glide should preserve at least as much horizontal momentum as a shallow climb;"
                        + " shallowDiveSpeed=" + shallowDiveSpeed + ", shallowClimbSpeed=" + shallowClimbSpeed);
    }

    @Test
    void unpoweredForwardGlideLosesAltitudeOverTime() {
        MountedFlightController.State state = new MountedFlightController.State(0.0, 0.0, -14.0, 0L, 0L);
        double altitudeChange = 0.0;
        for (int tick = 0; tick < 200; tick++) {
            MountedFlightController.Output output = update(
                    state,
                    input(1.0, false, false, false, false, 0.0)
            );
            altitudeChange += output.velocityY() * 0.1;
            state = new MountedFlightController.State(
                    output.velocityX(),
                    output.velocityY(),
                    output.velocityZ(),
                    output.nextJumpAtMs(),
                    output.nextBoostAtMs()
            );
        }

        assertTrue(altitudeChange < -12.0,
                "unpowered neutral forward glide must eventually lose enough altitude to require landing");
    }

    @Test
    void pitchDownWithoutBoostCanEnterSustainableFastFlightBand() {
        MountedFlightController.State state = new MountedFlightController.State(0.0, 0.0, -14.0, 0L, 0L);
        MountedFlightController.Output output = null;
        for (int tick = 0; tick < 20; tick++) {
            output = update(
                    state,
                    input(1.0, false, false, false, false, Math.toRadians(-55.0))
            );
            state = new MountedFlightController.State(
                    output.velocityX(),
                    output.velocityY(),
                    output.velocityZ(),
                    output.nextJumpAtMs(),
                    output.nextBoostAtMs()
            );
        }

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed > CONFIG.getMovement().getMaxForwardSpeed(),
                "pitch-down should still spend altitude for some speed above normal cruise");
        assertTrue(horizontalSpeed <= CONFIG.getMovement().getMaxGlideSpeed() + 0.00001,
                "unboosted pitch-down must respect the glide-only speed ceiling");
        assertTrue(horizontalSpeed >= MountedFlightSpeedMetrics.fastFlightThreshold(CONFIG),
                "a fast sustainable dive should enter the fast-flight band");
        assertTrue(output.fastFlight());
        assertTrue(output.velocityY() < 0.0);
    }

    @Test
    void shortDivePullUpLoopStillLosesAltitudeWithoutVigour() {
        MountedFlightController.State state = new MountedFlightController.State(
                0.0,
                0.0,
                -CONFIG.getMovement().getNeutralGlideSpeed(),
                0L,
                0L
        );
        double altitudeChange = 0.0;
        MountedFlightController.Output output = null;

        for (int cycle = 0; cycle < 10; cycle++) {
            for (int tick = 0; tick < 3; tick++) {
                output = update(state, input(1.0, false, false, false, false, Math.toRadians(-55.0)));
                altitudeChange += output.velocityY() * 0.1;
                state = stateFrom(output);
            }
            for (int tick = 0; tick < 7; tick++) {
                output = update(state, input(1.0, false, false, false, false, Math.toRadians(45.0)));
                altitudeChange += output.velocityY() * 0.1;
                state = stateFrom(output);
            }
        }

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(altitudeChange < -1.0,
                "short dive/pull-up loops must not sustain altitude indefinitely without Vigour; altitudeChange="
                        + altitudeChange + ", horizontalSpeed=" + horizontalSpeed);
    }

    @Test
    void pitchDownNeverProducesUpwardLift() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 1.0, -8.0, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(-45.0))
        );

        assertTrue(output.velocityY() < 1.0);
    }

    @Test
    void shallowNegativePitchGlideBleedsSpeedInsteadOfHoldingNaturalCap() {
        MountedFlightController.State state = new MountedFlightController.State(
                0.0,
                0.0,
                -CONFIG.getMovement().getMaxGlideSpeed(),
                0L,
                0L
        );
        MountedFlightController.Output output = null;
        double altitudeChange = 0.0;
        for (int tick = 0; tick < 120; tick++) {
            output = MountedFlightController.update(
                    state,
                    input(1.0, false, false, false, false, Math.toRadians(-3.0)),
                    CONFIG,
                    0.1,
                    1000L + tick * 100L
            );
            altitudeChange += output.velocityY() * 0.1;
            state = stateFrom(output);
        }

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed < CONFIG.getMovement().getMaxGlideSpeed() - 1.0,
                "a shallow negative pitch must not preserve max glide speed indefinitely");
        assertTrue(horizontalSpeed > CONFIG.getMovement().getNeutralGlideSpeed(),
                "a shallow negative pitch should bleed momentum gradually instead of dumping to stall speed");
        assertTrue(altitudeChange < -8.0,
                "a shallow negative pitch should still pay baseline glide sink; altitudeChange=" + altitudeChange);
    }

    @Test
    void shallowNegativePitchFlapLiftDecaysWithinSeconds() {
        MountedFlightController.State state = new MountedFlightController.State(
                0.0,
                CONFIG.getJump().getUpwardImpulse(),
                -CONFIG.getMovement().getMaxGlideSpeed(),
                2000L,
                0L
        );
        MountedFlightController.Output output = null;
        double altitudeChange = 0.0;
        for (int tick = 0; tick < 100; tick++) {
            output = MountedFlightController.update(
                    state,
                    input(1.0, false, false, false, false, Math.toRadians(-3.0)),
                    CONFIG,
                    0.1,
                    1000L + tick * 100L
            );
            altitudeChange += output.velocityY() * 0.1;
            state = stateFrom(output);
        }

        assertTrue(output.velocityY() < 0.0,
                "unpowered shallow negative pitch must drain leftover upward flap velocity");
        assertTrue(altitudeChange < 25.0,
                "one flap at shallow negative pitch must not carry upward momentum for hundreds of altitude; altitudeChange="
                        + altitudeChange);
    }

    @Test
    void shortDiveDoesNotImmediatelyReachLargeSpeedGain() {
        MountedFlightController.State state = new MountedFlightController.State(
                0.0, 0.0, -6.0, 0L, 0L, 0.0, 0.0, 0L
        );
        MountedFlightController.Output output = null;
        double altitudeChange = 0.0;
        for (int tick = 0; tick < 8; tick++) {
            output = MountedFlightController.update(
                    state,
                    input(1.0, false, false, false, false, Math.toRadians(-70.0)),
                    CONFIG,
                    0.1,
                    1000L + tick * 100L
            );
            altitudeChange += output.velocityY() * 0.1;
            state = stateFrom(output);
        }

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed < 7.0, "0.75s dive should not provide a large speed payoff");
        assertTrue(altitudeChange > -3.0, "short dive should not spend a large altitude chunk immediately");
    }

    @Test
    void sustainedSteepDiveBuildsSpeedWithoutCrossingNaturalCap() {
        MountedFlightController.State state = new MountedFlightController.State(
                0.0, 0.0, -6.0, 0L, 0L, 0.0, 0.0, 0L
        );
        MountedFlightController.Output output = null;
        for (int tick = 0; tick < 30; tick++) {
            output = MountedFlightController.update(
                    state,
                    input(1.0, false, false, false, false, Math.toRadians(-70.0)),
                    CONFIG,
                    0.1,
                    1000L + tick * 100L
            );
            state = stateFrom(output);
        }

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed > 11.0, "3s steep dive should build meaningful speed");
        assertTrue(horizontalSpeed <= CONFIG.getMovement().getMaxGlideSpeed() + 0.00001);
        assertTrue(horizontalSpeed >= MountedFlightSpeedMetrics.fastFlightThreshold(CONFIG));
        assertTrue(output.fastFlight());
    }

    @Test
    void sustainedDiveThenModeratePullUpRecoversAboutSeventyPercentAltitude() {
        MountedFlightController.State state = new MountedFlightController.State(
                0.0, 0.0, -6.0, 0L, 0L, 0.0, 0.0, 0L
        );
        double diveAltitude = 0.0;
        for (int tick = 0; tick < 30; tick++) {
            MountedFlightController.Output output = MountedFlightController.update(
                    state,
                    input(1.0, false, false, false, false, Math.toRadians(-70.0)),
                    CONFIG,
                    0.1,
                    1000L + tick * 100L
            );
            diveAltitude += output.velocityY() * 0.1;
            state = stateFrom(output);
        }

        double climbAltitude = 0.0;
        MountedFlightController.Output output = null;
        for (int tick = 0; tick < 50; tick++) {
            output = MountedFlightController.update(
                    state,
                    input(1.0, false, false, false, false, Math.toRadians(45.0)),
                    CONFIG,
                    0.1,
                    5000L + tick * 100L
            );
            climbAltitude += output.velocityY() * 0.1;
            state = stateFrom(output);
        }

        double recovery = climbAltitude / Math.abs(diveAltitude);
        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(recovery > 0.60 && recovery < 0.85,
                "clean unboosted maneuver should recover around 70% of altitude, not all of it; recovery="
                        + recovery + ", diveAltitude=" + diveAltitude + ", climbAltitude=" + climbAltitude
                        + ", horizontalSpeed=" + horizontalSpeed);
        assertTrue(horizontalSpeed < CONFIG.getMovement().getNeutralGlideSpeed() + 1.0,
                "the climb should spend most stored speed by the end");
    }

    @Test
    void qBoostPointedUpAddsCappedLift() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                input(1.0, false, false, true, false, Math.toRadians(60.0))
        );

        assertTrue(output.boostApplied());
        assertTrue(output.velocityY() > 0.0);
        assertTrue(output.velocityY() <= 3.0 + 0.00001,
                "upward boost lift must be capped so flap remains the stronger vertical tool");
    }

    @Test
    void qBoostPointedDownAddsDownwardThrust() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                input(1.0, false, false, true, false, Math.toRadians(-60.0))
        );

        assertTrue(output.boostApplied());
        assertTrue(output.velocityY() < -5.0,
                "downward boost should use full directional thrust because it spends altitude");
    }

    @Test
    void activeBoostPitchDownDoesNotClampPaidSpeedToGlideCap() {
        long nextBoostAtMs = 2_000L;
        MountedFlightController.Output output = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, -20.0, 0L, nextBoostAtMs),
                input(1.0, false, false, false, false, Math.toRadians(-45.0)),
                CONFIG,
                0.1,
                1_200L
        );

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed > CONFIG.getMovement().getMaxGlideSpeed(),
                "pitch-down during the active boost window must not clamp paid boost speed back to glide cap");
    }

    @Test
    void hudTargetSpeedMarkerMovesWithPitchAndBoostTrend() {
        double currentSpeed = 10.0;
        double currentRatio = MountedFlightSpeedMetrics.speedRatio(currentSpeed, CONFIG);
        MountedFlightController.Output climb = update(
                new MountedFlightController.State(0.0, 0.0, -currentSpeed, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(45.0))
        );
        MountedFlightController.Output steepDive = update(
                new MountedFlightController.State(0.0, 0.0, -currentSpeed, 0L, 0L),
                input(1.0, false, false, false, false, Math.toRadians(-80.0))
        );
        MountedFlightController.Output boosted = update(
                new MountedFlightController.State(0.0, 0.0, -currentSpeed, 0L, 0L),
                input(1.0, false, false, true, false, 0.0)
        );

        assertTrue(climb.hudTargetSpeedRatio() < currentRatio,
                "pitch-up should show a target marker left of current speed because speed is being spent");
        assertTrue(steepDive.hudTargetSpeedRatio() > currentRatio,
                "a steep dive should show a target marker right of current speed because speed is being gained");
        assertTrue(boosted.hudTargetSpeedRatio() > currentRatio,
                "boost should show the target marker moving toward the paid boosted speed cap");
        assertTrue(climb.hudTargetSpeedRatio() >= 0.0 && climb.hudTargetSpeedRatio() <= 1.0);
        assertTrue(steepDive.hudTargetSpeedRatio() >= 0.0 && steepDive.hudTargetSpeedRatio() <= 1.0);
        assertTrue(boosted.hudTargetSpeedRatio() >= 0.0 && boosted.hudTargetSpeedRatio() <= 1.0);
    }

    @Test
    void boostedExcessDecaysWhenBoostWindowEnds() {
        double boostedSpeed = MountedFlightSpeedMetrics.boostedHorizontalCap(CONFIG);
        MountedFlightController.Output output = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, -boostedSpeed, 0L, 0L),
                input(1.0, false, false, false, false, 0.0),
                CONFIG,
                0.5,
                10_000L
        );

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed < boostedSpeed);
        assertTrue(horizontalSpeed >= CONFIG.getMovement().getMaxGlideSpeed());
    }

    @Test
    void chargedLaunchAppliesConfiguredImpulseFromGround() {
        MountedFlightController.Output output = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L, 0.0, 0.0, 0L),
                new MountedFlightController.Input(0.0, 0.0, 0.0, false, false, false,
                        false, true, 0.0, 0.0, true, true, true, 3000L),
                CONFIG,
                0.1,
                1000L
        );

        assertTrue(output.launchApplied());
        assertEquals(MountedFlightMode.LAUNCHING, output.mode());
        assertEquals(18.0, output.velocityY(), 0.00001);
        assertEquals(-11.0, output.velocityZ(), 0.00001);
        assertEquals(2.0, output.launchCost(), 0.00001);
        assertTrue(output.applyVelocity());
    }

    @Test
    void chargedLaunchCanReleaseAfterLeavingGround() {
        MountedFlightController.Output output = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L, 0.0, 0.0, 0L),
                new MountedFlightController.Input(0.0, 0.0, 0.0, false, false, false,
                        false, false, 0.0, 0.0, true, true, true, 1000L),
                CONFIG,
                0.1,
                1000L
        );

        assertTrue(output.launchApplied(),
                "release should apply the launch charge even if native movement left the ground during the hold");
        assertEquals(MountedFlightMode.LAUNCHING, output.mode());
    }

    @Test
    void launchBelowChargeThresholdDoesNotApply() {
        MountedFlightController.Output output = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L, 0.0, 0.0, 0L),
                new MountedFlightController.Input(0.0, 0.0, 0.0, false, false, false,
                        false, true, 0.0, 0.0, true, true, true, 499L),
                CONFIG,
                0.1,
                1000L
        );

        assertFalse(output.launchApplied());
        assertEquals(MountedFlightMode.GROUNDED, output.mode());
    }

    @Test
    void pitchAndLateralVelocityProduceVisualPose() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(0.0, 1.0, false, false, false, false, Math.toRadians(80.0))
        );

        assertEquals(Math.toRadians(80.0), output.visualPitchRadians(), 0.00001);
        assertTrue(Math.abs(output.visualRollRadians()) > 0.0);
        assertTrue(Math.abs(output.visualRollRadians()) <= Math.toRadians(30.0));
        assertTrue(Math.abs(output.visualRollRadians()) > Math.toRadians(10.0),
                "full lateral input should bank visibly enough to leave the shallow pose bucket");
    }

    @Test
    void yawTurnBanksModelEvenWithoutStrafeInput() {
        MountedFlightController.Output rightTurn = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                new MountedFlightController.Input(1.0, 0.0, 0.0, false, false, false,
                        false, false, Math.toRadians(-90.0), 0.0, true, true),
                CONFIG,
                0.1,
                1000L
        );
        MountedFlightController.Output leftTurn = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                new MountedFlightController.Input(1.0, 0.0, 0.0, false, false, false,
                        false, false, Math.toRadians(90.0), 0.0, true, true),
                CONFIG,
                0.1,
                1000L
        );

        assertTrue(Math.abs(rightTurn.visualRollRadians()) > 0.0,
                "turning right relative to current trajectory should bank the transformed model");
        assertTrue(Math.abs(leftTurn.visualRollRadians()) > 0.0,
                "turning left relative to current trajectory should bank the transformed model");
        assertTrue(Math.signum(rightTurn.visualRollRadians()) != Math.signum(leftTurn.visualRollRadians()),
                "left and right turns should bank in opposite directions");
    }

    @Test
    void sharpYawTurnCanReachHighestBankPoseBucket() {
        MountedFlightController.Output output = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                new MountedFlightController.Input(1.0, 0.0, 0.0, false, false, false,
                        false, false, Math.toRadians(-90.0), 0.0, true, true),
                CONFIG,
                0.1,
                1000L
        );

        assertEquals(Math.toRadians(30.0), Math.abs(output.visualRollRadians()), 0.00001);
    }

    @Test
    void animationStateUsesHoverFlyAndFastFlightModes() {
        MountedFlightController.Output hover = update(
                new MountedFlightController.State(0.0, -0.1, 0.0, 0L, 0L),
                input(0.0, false, false, false, false, 0.0)
        );
        MountedFlightController.Output fly = update(
                new MountedFlightController.State(0.0, 0.0, 0.0, 0L, 0L),
                input(1.0, false, false, false, false, 0.0)
        );
        MountedFlightController.Output fast = update(
                new MountedFlightController.State(
                        0.0, 0.0, -CONFIG.getMovement().getMaxForwardSpeed(), 0L, 0L),
                input(1.0, false, false, true, false, 0.0)
        );

        assertTrue(hover.horizontalIdle());
        assertFalse(hover.fastFlight());
        assertFalse(fly.horizontalIdle());
        assertFalse(fly.fastFlight());
        assertFalse(fast.horizontalIdle());
        assertTrue(fast.fastFlight());
    }

    @Test
    void fastFlightAnimationFollowsSustainedSpeedAfterBoostWindowEnds() {
        double fastSpeed = MountedFlightSpeedMetrics.fastFlightThreshold(CONFIG) + 1.0;
        MountedFlightController.Output sustained = update(
                new MountedFlightController.State(0.0, 0.0, -fastSpeed, 0L, 0L),
                input(1.0, false, false, false, false, 0.0)
        );
        MountedFlightController.Output cruise = update(
                new MountedFlightController.State(0.0, 0.0, -CONFIG.getMovement().getMaxForwardSpeed(), 0L, 0L),
                input(1.0, false, false, false, false, 0.0)
        );
        MountedFlightController.Output slow = update(
                new MountedFlightController.State(0.0, 0.0, -10.0, 0L, 0L),
                input(1.0, false, false, false, false, 0.0)
        );

        assertFalse(sustained.boostApplied());
        assertTrue(sustained.fastFlight(), "speed above the shared threshold should sustain FlyFast");
        assertTrue(cruise.fastFlight(), "strong ordinary cruise should sustain FlyFast");
        assertFalse(slow.fastFlight(), "slow flight should continue using Fly");
    }

    @Test
    void sprintBoostCanExceedCruiseSpeed() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -CONFIG.getMovement().getMaxForwardSpeed(), 0L, 0L),
                input(1.0, false, false, true, false, 0.0)
        );

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(output.boostApplied());
        assertTrue(horizontalSpeed > CONFIG.getMovement().getMaxGlideSpeed(),
                "sprint boost must be the only path above the glide speed ceiling");
        assertTrue(horizontalSpeed <= CONFIG.getMovement().getMaxForwardSpeed()
                        + CONFIG.getBoost().getForwardImpulse(),
                "sprint boost should still respect the configured boosted speed ceiling");
    }

    @Test
    void boostIntentBlockedByResourceGateDoesNotExceedCruiseSpeed() {
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -CONFIG.getMovement().getMaxForwardSpeed(), 0L, 0L),
                input(1.0, 0.0, false, false, true, false, false, 0.0, true, false)
        );

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertFalse(output.boostApplied());
        assertTrue(horizontalSpeed <= CONFIG.getMovement().getMaxForwardSpeed(),
                "blocked sprint boost must stay at or below the normal cruise speed");
    }

    @Test
    void sprintPulseKeepsBoostActiveAfterClientClearsAirborneSprint() {
        MountedFlightController.Output pulse = MountedFlightController.update(
                new MountedFlightController.State(0.0, 0.0, -CONFIG.getMovement().getMaxForwardSpeed(), 0L, 0L),
                input(1.0, false, false, true, false, 0.0),
                CONFIG,
                0.1,
                1000L
        );
        MountedFlightController.Output heldWindow = MountedFlightController.update(
                new MountedFlightController.State(
                        pulse.velocityX(),
                        pulse.velocityY(),
                        pulse.velocityZ(),
                        pulse.nextJumpAtMs(),
                        pulse.nextBoostAtMs()
                ),
                input(1.0, false, false, false, false, 0.0),
                CONFIG,
                0.1,
                1100L
        );

        assertTrue(pulse.boostApplied());
        assertFalse(heldWindow.boostApplied());
        assertTrue(heldWindow.fastFlight(),
                "one-frame airborne sprint pulses should remain visibly boosted for the configured duration");
        assertTrue(Math.hypot(heldWindow.velocityX(), heldWindow.velocityZ())
                        > CONFIG.getMovement().getMaxForwardSpeed(),
                "boost window should keep accelerating above cruise even after the raw sprint flag clears");
    }

    @Test
    void boostedSpeedDecaysTowardGlideCeilingInsteadOfHardClamping() {
        double boostedSpeed = CONFIG.getMovement().getMaxForwardSpeed() + CONFIG.getBoost().getForwardImpulse();
        MountedFlightController.Output output = update(
                new MountedFlightController.State(0.0, 0.0, -boostedSpeed, 0L, 0L),
                input(1.0, false, false, false, false, 0.0)
        );

        double horizontalSpeed = Math.hypot(output.velocityX(), output.velocityZ());
        assertTrue(horizontalSpeed > CONFIG.getMovement().getMaxGlideSpeed(),
                "boosted speed should bleed down toward glide speed instead of disappearing in one tick");
        assertTrue(horizontalSpeed < boostedSpeed);
    }

    private static MountedFlightController.Output update(MountedFlightController.State state,
                                                        MountedFlightController.Input input) {
        return MountedFlightController.update(state, input, CONFIG, 0.1, 1000L);
    }

    private static MountedFlightController.State stateFrom(MountedFlightController.Output output) {
        return new MountedFlightController.State(
                output.velocityX(),
                output.velocityY(),
            output.velocityZ(),
            output.nextJumpAtMs(),
            output.nextBoostAtMs(),
            output.diveLoad(),
            output.climbLoad(),
            output.nextLaunchAtMs()
        );
    }

    private static MountedFlightController.State groundedState(double velocityX, double velocityY, double velocityZ) {
        return new MountedFlightController.State(
                velocityX,
                velocityY,
                velocityZ,
                0L,
                0L,
                0.0,
                0.0,
                0L,
                MountedFlightMode.GROUNDED
        );
    }

    private static MountedFlightController.Input input(double forwardAxis,
                                                      boolean jump,
                                                      boolean crouch,
                                                      boolean sprint,
                                                      boolean onGround,
                                                      double pitchRadians) {
        return input(forwardAxis, jump, crouch, sprint, onGround, false, pitchRadians);
    }

    private static MountedFlightController.Input input(double forwardAxis,
                                                      boolean jump,
                                                      boolean crouch,
                                                      boolean sprint,
                                                      boolean onGround,
                                                      boolean airbrake,
                                                      double pitchRadians) {
        return input(forwardAxis, 0.0, jump, crouch, sprint, onGround, airbrake, pitchRadians);
    }

    private static MountedFlightController.Input input(double forwardAxis,
                                                      double strafeAxis,
                                                      boolean jump,
                                                      boolean crouch,
                                                      boolean sprint,
                                                      boolean onGround,
                                                      double pitchRadians) {
        return input(forwardAxis, strafeAxis, jump, crouch, sprint, onGround, false, pitchRadians);
    }

    private static MountedFlightController.Input input(double forwardAxis,
                                                      double strafeAxis,
                                                      boolean jump,
                                                      boolean crouch,
                                                      boolean sprint,
                                                      boolean onGround,
                                                      boolean airbrake,
                                                      double pitchRadians) {
        return new MountedFlightController.Input(
                forwardAxis,
                strafeAxis,
                0.0,
                jump,
                crouch,
                sprint,
                airbrake,
                onGround,
                0.0,
                pitchRadians,
                true,
                true
        );
    }

    private static MountedFlightController.Input input(double forwardAxis,
                                                      double strafeAxis,
                                                      double verticalAxis,
                                                      boolean jump,
                                                      boolean crouch,
                                                      boolean sprint,
                                                      boolean onGround,
                                                      double pitchRadians) {
        return new MountedFlightController.Input(
                forwardAxis,
                strafeAxis,
                verticalAxis,
                jump,
                crouch,
                sprint,
                false,
                onGround,
                0.0,
                pitchRadians,
                true,
                true
        );
    }

    private static MountedFlightController.Input input(double forwardAxis,
                                                      double strafeAxis,
                                                      boolean jump,
                                                      boolean crouch,
                                                      boolean sprint,
                                                      boolean onGround,
                                                      boolean airbrake,
                                                      double pitchRadians,
                                                      boolean flapAllowed,
                                                      boolean boostAllowed) {
        return new MountedFlightController.Input(
                forwardAxis,
                strafeAxis,
                0.0,
                jump,
                crouch,
                sprint,
                airbrake,
                onGround,
                0.0,
                pitchRadians,
                flapAllowed,
                boostAllowed
        );
    }

    private static MountedFlightController.Input airbrakeInput(boolean onGround, boolean activated) {
        return new MountedFlightController.Input(
                0.0, 0.0, 0.0, false, false, false, true, onGround, 0.0, 0.0,
                true, true, true, 0L, activated);
    }

    private static MountedFlightController.Output update(MountedFlightController.State state,
                                                        MountedFlightController.Input input,
                                                        MountedFlightProgressionTuning tuning) {
        return MountedFlightController.update(state, input, CONFIG, tuning, 0.1, 1000L);
    }
}
