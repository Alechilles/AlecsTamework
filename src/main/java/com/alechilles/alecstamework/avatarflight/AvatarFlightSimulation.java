package com.alechilles.alecstamework.avatarflight;

import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import javax.annotation.Nonnull;

/**
 * One step of a flight: turns the rider's input into controller input, pays for it with Vigour
 * and writes the controller's result into the flight state. It moves nothing itself; the flight
 * system moves the body with the returned output.
 */
public final class AvatarFlightSimulation {
    private AvatarFlightSimulation() {
    }

    /**
     * Runs one controller step with Vigour recharge, authorisation and spend, then writes the
     * result into {@code flight}.
     */
    @Nonnull
    public static AvatarFlightController.Output simulate(@Nonnull AvatarFlightComponent flight,
                                                        @Nonnull TwAvatarFlightConfig config,
                                                        @Nonnull AvatarFlightProgressionTuning tuning,
                                                        @Nonnull AvatarFlightController.Input rawInput,
                                                        double dt,
                                                        long now) {
        rechargeVigour(flight, config, tuning, rawInput, now);
        AvatarFlightController.Input input = authorizeVigour(rawInput, flight, config, tuning, now);
        AvatarFlightController.Output output = AvatarFlightController.update(
                AvatarFlightController.State.from(flight), input, config, tuning, Math.max(0.0, dt), now);
        spendAppliedVigour(flight, config, tuning, output, now);
        applyOutput(flight, output);
        return output;
    }

    /**
     * Builds controller input from the input component, consuming its queued intents.
     * {@code stale} means the component has no recent input, so axes and held keys count as idle.
     */
    @Nonnull
    public static AvatarFlightController.Input buildControllerInput(@Nonnull AvatarFlightInputComponent input,
                                                                    @Nonnull AvatarFlightComponent flight,
                                                                    @Nonnull TwAvatarFlightConfig config,
                                                                    boolean stale,
                                                                    double yaw,
                                                                    double pitch,
                                                                    boolean onGround,
                                                                    boolean inFluid,
                                                                    long now) {
        long intentTimeoutMs = Math.round(config.getInput().getIntentTimeoutMs());
        boolean keyBoost = input.consumeReinsBoost(now, intentTimeoutMs);
        boolean sprintBoost = input.consumeSprintBoost(now, intentTimeoutMs);
        boolean launchRelease = input.consumeLaunchRelease(now, intentTimeoutMs);
        long launchHoldMs = launchRelease ? input.getLaunchHoldMs() : 0L;
        boolean activeFlight = flight.getMode() != AvatarFlightMode.GROUNDED;
        AvatarFlightController.Input controllerInput = new AvatarFlightController.Input(
                stale ? 0.0 : input.getForwardAxis(),
                stale ? 0.0 : input.getStrafeAxis(),
                stale ? 0.0 : input.getVerticalAxis(),
                activeFlight && !stale && input.isJumping(),
                !stale && input.isCrouching(),
                keyBoost || (activeFlight && sprintBoost),
                false,
                // A boost press on the ground is a take-off.
                onGround && !keyBoost,
                yaw,
                pitch,
                true,
                true,
                true,
                launchHoldMs,
                false,
                inFluid
        );
        return controllerInput;
    }

    private static void applyOutput(@Nonnull AvatarFlightComponent flight,
                                    @Nonnull AvatarFlightController.Output output) {
        flight.setMode(output.mode());
        flight.setVelocity(output.velocityX(), output.velocityY(), output.velocityZ());
        flight.setNextJumpAtMs(output.nextJumpAtMs());
        flight.setNextBoostAtMs(output.nextBoostAtMs());
        flight.setNextLaunchAtMs(output.nextLaunchAtMs());
        flight.setDiveLoad(output.diveLoad());
        flight.setClimbLoad(output.climbLoad());
        flight.setHudPitchRadians(output.visualPitchRadians());
        flight.setHudTargetSpeedRatio(output.hudTargetSpeedRatio());
    }

    private static void rechargeVigour(@Nonnull AvatarFlightComponent flight,
                                       @Nonnull TwAvatarFlightConfig config,
                                       @Nonnull AvatarFlightProgressionTuning tuning,
                                       @Nonnull AvatarFlightController.Input input,
                                       long now) {
        double horizontalSpeed = AvatarFlightSpeedMetrics.horizontalSpeed(
                flight.getVelocityX(),
                flight.getVelocityY(),
                flight.getVelocityZ()
        );
        AvatarFlightVigourService.Result recharge = AvatarFlightVigourService.recharge(
                new AvatarFlightVigourService.State(
                        initialVigourCharges(flight, config, tuning),
                        flight.getLastVigourUpdateAtMs(),
                        flight.getVigourRechargeBlockedUntilMs()
                ),
                config,
                tuning,
                input.onGround(),
                horizontalSpeed,
                now
        );
        applyVigourState(flight, recharge.state());
        flight.setVigourRechargeMode(recharge.mode().name());
    }

    @Nonnull
    private static AvatarFlightController.Input authorizeVigour(@Nonnull AvatarFlightController.Input input,
                                                               @Nonnull AvatarFlightComponent flight,
                                                               @Nonnull TwAvatarFlightConfig config,
                                                               @Nonnull AvatarFlightProgressionTuning tuning,
                                                               long now) {
        if (!AvatarFlightVigourService.isEnabled(config)) {
            return withVigourAuthorization(input, true, true, true);
        }
        double flapCost = config.getVigour().getUpwardFlapCost();
        double boostCost = config.getVigour().getForwardBoostCost() * tuning.forwardBoostCostMultiplier();
        double launchCost = AvatarFlightLaunchCurve.cost(config.getLaunch(), input.launchHoldMs());
        AvatarFlightVigourService.State state = new AvatarFlightVigourService.State(
                flight.getVigourCharges(),
                flight.getLastVigourUpdateAtMs(),
                flight.getVigourRechargeBlockedUntilMs()
        );
        boolean flapAllowed = AvatarFlightVigourService.canSpend(
                state,
                config,
                tuning,
                flapCost
        );
        boolean boostAllowed = AvatarFlightVigourService.canSpend(
                state,
                config,
                tuning,
                boostCost
        );
        boolean launchAllowed = AvatarFlightVigourService.canSpend(
                state,
                config,
                tuning,
                launchCost
        );
        if (flapAllowed
                && flapEligibleThisTick(input, flight, now)
                && boostEligibleThisTick(input, flight, now)
                && !AvatarFlightVigourService.canSpend(state, config, tuning, combinedCost(flapCost, boostCost))) {
            boostAllowed = false;
        }
        return withVigourAuthorization(input, flapAllowed, boostAllowed, launchAllowed);
    }

    private static void spendAppliedVigour(@Nonnull AvatarFlightComponent flight,
                                           @Nonnull TwAvatarFlightConfig config,
                                           @Nonnull AvatarFlightProgressionTuning tuning,
                                           @Nonnull AvatarFlightController.Output output,
                                           long now) {
        if (!AvatarFlightVigourService.isEnabled(config)) {
            return;
        }
        AvatarFlightVigourService.State state = new AvatarFlightVigourService.State(
                flight.getVigourCharges(),
                flight.getLastVigourUpdateAtMs(),
                flight.getVigourRechargeBlockedUntilMs()
        );
        boolean spent = false;
        if (output.jumpApplied()) {
            state = AvatarFlightVigourService.spend(
                    state,
                    config,
                    tuning,
                    config.getVigour().getUpwardFlapCost(),
                    now
            );
            spent = true;
        }
        if (output.boostApplied()) {
            state = AvatarFlightVigourService.spend(
                    state,
                    config,
                    tuning,
                    config.getVigour().getForwardBoostCost() * tuning.forwardBoostCostMultiplier(),
                    now
            );
            spent = true;
        }
        if (output.launchApplied()) {
            state = AvatarFlightVigourService.spend(
                    state,
                    config,
                    tuning,
                    output.launchCost(),
                    now
            );
            spent = true;
        }
        if (!spent) {
            return;
        }
        applyVigourState(flight, state);
        flight.setVigourRechargeMode(AvatarFlightVigourService.RechargeMode.DELAYED.name());
    }

    private static boolean flapEligibleThisTick(@Nonnull AvatarFlightController.Input input,
                                                @Nonnull AvatarFlightComponent flight,
                                                long now) {
        return (input.jump() || input.verticalAxis() > 0.0)
                && cooldownReady(flight.getNextJumpAtMs(), now);
    }

    private static boolean boostEligibleThisTick(@Nonnull AvatarFlightController.Input input,
                                                 @Nonnull AvatarFlightComponent flight,
                                                 long now) {
        return !input.airbrake()
                && input.sprint()
                && cooldownReady(flight.getNextBoostAtMs(), now);
    }

    private static boolean cooldownReady(long nextAtMs, long now) {
        return nextAtMs == 0L || now >= nextAtMs;
    }

    private static double combinedCost(double firstCost, double secondCost) {
        return paidCost(firstCost) + paidCost(secondCost);
    }

    private static double paidCost(double cost) {
        return Double.isNaN(cost) || cost <= 0.0 ? 0.0 : cost;
    }

    @Nonnull
    private static AvatarFlightController.Input withVigourAuthorization(@Nonnull AvatarFlightController.Input input,
                                                                       boolean flapAllowed,
                                                                       boolean boostAllowed,
                                                                       boolean launchAllowed) {
        return new AvatarFlightController.Input(
                input.forwardAxis(),
                input.strafeAxis(),
                input.verticalAxis(),
                input.jump(),
                input.crouch(),
                input.sprint(),
                input.airbrake(),
                input.onGround(),
                input.yawRadians(),
                input.pitchRadians(),
                flapAllowed,
                boostAllowed,
                launchAllowed,
                input.launchHoldMs(),
                input.airbrakeActivated(),
                input.inFluid()
        );
    }

    private static void applyVigourState(@Nonnull AvatarFlightComponent flight,
                                         @Nonnull AvatarFlightVigourService.State state) {
        flight.setVigourCharges(state.charges());
        flight.setLastVigourUpdateAtMs(state.lastUpdateAtMs());
        flight.setVigourRechargeBlockedUntilMs(state.rechargeBlockedUntilMs());
    }

    private static double initialVigourCharges(@Nonnull AvatarFlightComponent flight,
                                               @Nonnull TwAvatarFlightConfig config,
                                               @Nonnull AvatarFlightProgressionTuning tuning) {
        double maxCharges = maxVigourCharges(config, tuning);
        if (!AvatarFlightVigourService.isEnabled(config)) {
            return maxCharges;
        }
        double charges = flight.getVigourCharges();
        if (flight.getLastVigourUpdateAtMs() == 0L && charges <= 0.0) {
            return maxCharges;
        }
        return charges;
    }

    private static double maxVigourCharges(@Nonnull TwAvatarFlightConfig config,
                                           @Nonnull AvatarFlightProgressionTuning tuning) {
        double maxCharges = config.getVigour().getMaxCharges() * tuning.vigourCapacityMultiplier();
        return Double.isFinite(maxCharges) && maxCharges > 0.0 ? maxCharges : 0.0;
    }
}
