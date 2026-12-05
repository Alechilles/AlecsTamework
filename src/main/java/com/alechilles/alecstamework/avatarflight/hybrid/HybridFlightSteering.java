package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.config.assets.AvatarFlightHybridSettings;
import javax.annotation.Nonnull;

/**
 * Turns the hybrid mount's body toward the rider's look. Each tick it closes a share of the gap
 * (TurnGain per second), so it turns fast when the look is far away and settles on it, capped at
 * the yaw and pitch rates. Yaw goes the short way round; roll banks with the actual turn rate.
 */
final class HybridFlightSteering {
    /** Roll smoothing rate, per second. */
    private static final float ROLL_SMOOTHING = 6.0f;
    private static final float PI = (float) Math.PI;
    private static final float TWO_PI = (float) (Math.PI * 2.0);

    private HybridFlightSteering() {
    }

    /** Steering limits in radians and radians per second. */
    record Tuning(float turnGain,
                  float yawRate,
                  float pitchRate,
                  float maxPitch,
                  float maxRoll,
                  float bankGain) {
        @Nonnull
        static Tuning from(@Nonnull AvatarFlightHybridSettings settings) {
            return new Tuning(
                    (float) settings.getTurnGain(),
                    (float) Math.toRadians(settings.getYawRateDegrees()),
                    (float) Math.toRadians(settings.getPitchRateDegrees()),
                    (float) Math.toRadians(settings.getMaxBodyPitchDegrees()),
                    (float) Math.toRadians(settings.getMaxRollDegrees()),
                    (float) settings.getBankGain());
        }
    }

    /** Body angles in radians. */
    record Angles(float yaw, float pitch, float roll) {
    }

    /**
     * One steering step. A non-finite look or a non-positive tick keeps the body still; a
     * non-finite body angle resets to 0.
     */
    @Nonnull
    static Angles step(@Nonnull Angles body, float lookYaw, float lookPitch, float dt, @Nonnull Tuning tuning) {
        float yaw = finiteOr(body.yaw(), 0.0f);
        float pitch = finiteOr(body.pitch(), 0.0f);
        float roll = finiteOr(body.roll(), 0.0f);
        if (!(dt > 0.0f) || !Float.isFinite(dt)) {
            return new Angles(yaw, pitch, roll);
        }
        float stepYaw = 0.0f;
        if (Float.isFinite(lookYaw) && Float.isFinite(lookPitch)) {
            float share = tuning.turnGain() > 0.0f ? 1.0f - (float) Math.exp(-tuning.turnGain() * dt) : 1.0f;
            float maxYawStep = tuning.yawRate() * dt;
            stepYaw = clamp(wrapPi(lookYaw - yaw) * share, -maxYawStep, maxYawStep);
            yaw = wrapPi(yaw + stepYaw);
            float targetPitch = clamp(lookPitch, -tuning.maxPitch(), tuning.maxPitch());
            float maxPitchStep = tuning.pitchRate() * dt;
            pitch = clamp(pitch + clamp((targetPitch - pitch) * share, -maxPitchStep, maxPitchStep),
                    -tuning.maxPitch(), tuning.maxPitch());
        }
        float targetRoll = clamp((stepYaw / dt) * tuning.bankGain(), -tuning.maxRoll(), tuning.maxRoll());
        roll += (targetRoll - roll) * Math.min(1.0f, dt * ROLL_SMOOTHING);
        return new Angles(yaw, finiteOr(pitch, 0.0f), finiteOr(roll, 0.0f));
    }

    /** Wraps an angle to [-pi, pi). A non-finite angle becomes 0. */
    static float wrapPi(float angle) {
        if (!Float.isFinite(angle)) {
            return 0.0f;
        }
        float wrapped = (angle + PI) % TWO_PI;
        if (wrapped < 0.0f) {
            wrapped += TWO_PI;
        }
        return wrapped - PI;
    }

    /**
     * Horizontal direction of a grounded walk for the held axes, relative to the body yaw.
     * Forward is the way the body faces and positive strafe is to its right. The length is at
     * most 1, so a diagonal is no faster than a straight walk.
     */
    @Nonnull
    static Heading groundHeading(float yaw, double forwardAxis, double strafeAxis) {
        double rightYaw = yaw - Math.PI / 2.0;
        double x = -Math.sin(yaw) * forwardAxis - Math.sin(rightYaw) * strafeAxis;
        double z = -Math.cos(yaw) * forwardAxis - Math.cos(rightYaw) * strafeAxis;
        double length = Math.hypot(x, z);
        if (!Double.isFinite(length) || length < 1.0e-6) {
            return new Heading(0.0, 0.0);
        }
        return length > 1.0 ? new Heading(x / length, z / length) : new Heading(x, z);
    }

    /**
     * Yaw to add to the look yaw so a grounded body faces the way it walks instead of
     * sidestepping. A walk with a forward or pure sideways part faces its travel direction. A
     * walk that backs up faces the opposite way, so the body keeps backing up at an angle. No
     * strafe means no offset.
     */
    static float groundFacingOffset(double forwardAxis, double strafeAxis) {
        if (strafeAxis == 0.0 || !Double.isFinite(forwardAxis) || !Double.isFinite(strafeAxis)) {
            return 0.0f;
        }
        return forwardAxis < 0.0
                ? (float) -Math.atan2(-strafeAxis, -forwardAxis)
                : (float) -Math.atan2(strafeAxis, forwardAxis);
    }

    /** A horizontal direction with length 0 to 1. */
    record Heading(double x, double z) {
        boolean isMoving() {
            return x != 0.0 || z != 0.0;
        }
    }

    private static float clamp(float value, float min, float max) {
        return value < min ? min : (value > max ? max : value);
    }

    private static float finiteOr(float value, float fallback) {
        return Float.isFinite(value) ? value : fallback;
    }
}
