package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import javax.annotation.Nonnull;

/**
 * One step of a flight: turns the rider's input into controller input, pays for it with Vigour
 * and writes the controller's result into the flight state. It moves nothing itself; the flight
 * system moves the body with the returned output.
 */
public final class MountedFlightSimulation {
    private MountedFlightSimulation() {
    }

    /**
     * Runs one controller step with Vigour recharge, authorisation and spend, then writes the
     * result into {@code flight}.
     */
    @Nonnull
    public static MountedFlightController.Output simulate(@Nonnull MountedFlightComponent flight,
                                                        @Nonnull TwMountedFlightConfig config,
                                                        @Nonnull MountedFlightProgressionTuning tuning,
                                                        @Nonnull MountedFlightController.Input rawInput,
                                                        double dt,
                                                        long now) {
        rechargeVigour(flight, config, tuning, rawInput, now);
        MountedFlightController.Input input = authorizeVigour(rawInput, flight, config, tuning, now);
        MountedFlightController.Output output = MountedFlightController.update(
                MountedFlightController.State.from(flight), input, config, tuning, Math.max(0.0, dt), now);
        spendAppliedVigour(flight, config, tuning, output, now);
        applyOutput(flight, output);
        return output;
    }

    /**
     * Builds controller input from the input component, consuming its queued intents.
     * {@code stale} means the component has no recent input, so axes and held keys count as idle.
     */
    @Nonnull
    public static MountedFlightController.Input buildControllerInput(@Nonnull MountedFlightInputComponent input,
                                                                    @Nonnull MountedFlightComponent flight,
                                                                    @Nonnull TwMountedFlightConfig config,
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
        boolean activeFlight = flight.getMode() != MountedFlightMode.GROUNDED;
        MountedFlightController.Input controllerInput = new MountedFlightController.Input(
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

    private static void applyOutput(@Nonnull MountedFlightComponent flight,
                                    @Nonnull MountedFlightController.Output output) {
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

    private static void rechargeVigour(@Nonnull MountedFlightComponent flight,
                                       @Nonnull TwMountedFlightConfig config,
                                       @Nonnull MountedFlightProgressionTuning tuning,
                                       @Nonnull MountedFlightController.Input input,
                                       long now) {
        double horizontalSpeed = MountedFlightSpeedMetrics.horizontalSpeed(
                flight.getVelocityX(),
                flight.getVelocityY(),
                flight.getVelocityZ()
        );
        MountedFlightVigourService.Result recharge = MountedFlightVigourService.recharge(
                new MountedFlightVigourService.State(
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
    private static MountedFlightController.Input authorizeVigour(@Nonnull MountedFlightController.Input input,
                                                               @Nonnull MountedFlightComponent flight,
                                                               @Nonnull TwMountedFlightConfig config,
                                                               @Nonnull MountedFlightProgressionTuning tuning,
                                                               long now) {
        if (!MountedFlightVigourService.isEnabled(config)) {
            return withVigourAuthorization(input, true, true, true);
        }
        double flapCost = config.getVigour().getUpwardFlapCost();
        double boostCost = config.getVigour().getForwardBoostCost() * tuning.forwardBoostCostMultiplier();
        double launchCost = MountedFlightLaunchCurve.cost(config.getLaunch(), input.launchHoldMs());
        MountedFlightVigourService.State state = new MountedFlightVigourService.State(
                flight.getVigourCharges(),
                flight.getLastVigourUpdateAtMs(),
                flight.getVigourRechargeBlockedUntilMs()
        );
        boolean flapAllowed = MountedFlightVigourService.canSpend(
                state,
                config,
                tuning,
                flapCost
        );
        boolean boostAllowed = MountedFlightVigourService.canSpend(
                state,
                config,
                tuning,
                boostCost
        );
        boolean launchAllowed = MountedFlightVigourService.canSpend(
                state,
                config,
                tuning,
                launchCost
        );
        if (flapAllowed
                && flapEligibleThisTick(input, flight, now)
                && boostEligibleThisTick(input, flight, now)
                && !MountedFlightVigourService.canSpend(state, config, tuning, combinedCost(flapCost, boostCost))) {
            boostAllowed = false;
        }
        return withVigourAuthorization(input, flapAllowed, boostAllowed, launchAllowed);
    }

    private static void spendAppliedVigour(@Nonnull MountedFlightComponent flight,
                                           @Nonnull TwMountedFlightConfig config,
                                           @Nonnull MountedFlightProgressionTuning tuning,
                                           @Nonnull MountedFlightController.Output output,
                                           long now) {
        if (!MountedFlightVigourService.isEnabled(config)) {
            return;
        }
        MountedFlightVigourService.State state = new MountedFlightVigourService.State(
                flight.getVigourCharges(),
                flight.getLastVigourUpdateAtMs(),
                flight.getVigourRechargeBlockedUntilMs()
        );
        boolean spent = false;
        if (output.jumpApplied()) {
            state = MountedFlightVigourService.spend(
                    state,
                    config,
                    tuning,
                    config.getVigour().getUpwardFlapCost(),
                    now
            );
            spent = true;
        }
        if (output.boostApplied()) {
            state = MountedFlightVigourService.spend(
                    state,
                    config,
                    tuning,
                    config.getVigour().getForwardBoostCost() * tuning.forwardBoostCostMultiplier(),
                    now
            );
            spent = true;
        }
        if (output.launchApplied()) {
            state = MountedFlightVigourService.spend(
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
        flight.setVigourRechargeMode(MountedFlightVigourService.RechargeMode.DELAYED.name());
    }

    private static boolean flapEligibleThisTick(@Nonnull MountedFlightController.Input input,
                                                @Nonnull MountedFlightComponent flight,
                                                long now) {
        return (input.jump() || input.verticalAxis() > 0.0)
                && cooldownReady(flight.getNextJumpAtMs(), now);
    }

    private static boolean boostEligibleThisTick(@Nonnull MountedFlightController.Input input,
                                                 @Nonnull MountedFlightComponent flight,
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
    private static MountedFlightController.Input withVigourAuthorization(@Nonnull MountedFlightController.Input input,
                                                                       boolean flapAllowed,
                                                                       boolean boostAllowed,
                                                                       boolean launchAllowed) {
        return new MountedFlightController.Input(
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

    private static void applyVigourState(@Nonnull MountedFlightComponent flight,
                                         @Nonnull MountedFlightVigourService.State state) {
        flight.setVigourCharges(state.charges());
        flight.setLastVigourUpdateAtMs(state.lastUpdateAtMs());
        flight.setVigourRechargeBlockedUntilMs(state.rechargeBlockedUntilMs());
    }

    private static double initialVigourCharges(@Nonnull MountedFlightComponent flight,
                                               @Nonnull TwMountedFlightConfig config,
                                               @Nonnull MountedFlightProgressionTuning tuning) {
        double maxCharges = maxVigourCharges(config, tuning);
        if (!MountedFlightVigourService.isEnabled(config)) {
            return maxCharges;
        }
        double charges = flight.getVigourCharges();
        if (flight.getLastVigourUpdateAtMs() == 0L && charges <= 0.0) {
            return maxCharges;
        }
        return charges;
    }

    private static double maxVigourCharges(@Nonnull TwMountedFlightConfig config,
                                           @Nonnull MountedFlightProgressionTuning tuning) {
        double maxCharges = config.getVigour().getMaxCharges() * tuning.vigourCapacityMultiplier();
        return Double.isFinite(maxCharges) && maxCharges > 0.0 ? maxCharges : 0.0;
    }
}
