package com.alechilles.alecstamework.config.assets;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import java.util.Set;
import javax.annotation.Nonnull;

/**
 * Tunes mounted flight, where the player rides the real companion NPC as a passenger and
 * the server steers the NPC body toward the player's look direction.
 */
public final class MountedFlightHandlingSettings {
    public static final BuilderCodec<MountedFlightHandlingSettings> CODEC = BuilderCodec.builder(
            MountedFlightHandlingSettings.class,
            MountedFlightHandlingSettings::new
    )
            .<Double>append(new KeyedCodec<>("CameraDistance", Codec.DOUBLE),
                    (settings, value) -> settings.cameraDistance = positive(value, 10.0),
                    settings -> settings.cameraDistance)
            .documentation("Follow-camera distance in blocks behind the mounted companion. Capped at 40. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("TurnGain", Codec.DOUBLE),
                    (settings, value) -> settings.turnGain = nonNegative(value, 8.0),
                    settings -> settings.turnGain)
            .documentation("How quickly the body turns toward the look direction, per second. 0 turns at the capped rate. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("YawRateDegrees", Codec.DOUBLE),
                    (settings, value) -> settings.yawRateDegrees = positive(value, 360.0),
                    settings -> settings.yawRateDegrees)
            .documentation("Maximum body yaw turn rate in degrees per second. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("PitchRateDegrees", Codec.DOUBLE),
                    (settings, value) -> settings.pitchRateDegrees = positive(value, 240.0),
                    settings -> settings.pitchRateDegrees)
            .documentation("Maximum body pitch change rate in degrees per second. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("MaxBodyPitchDegrees", Codec.DOUBLE),
                    (settings, value) -> settings.maxBodyPitchDegrees = nonNegative(value, 50.0),
                    settings -> settings.maxBodyPitchDegrees)
            .documentation("Largest body pitch up or down in degrees. Capped at 89. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("MaxRollDegrees", Codec.DOUBLE),
                    (settings, value) -> settings.maxRollDegrees = nonNegative(value, 35.0),
                    settings -> settings.maxRollDegrees)
            .documentation("Largest banking roll in degrees while turning. 0 disables banking. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("BankGain", Codec.DOUBLE),
                    (settings, value) -> settings.bankGain = nonNegative(value, 0.35),
                    settings -> settings.bankGain)
            .documentation("Roll per unit of turn rate (radians of roll per radian per second of yaw). Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("RiderViewHeight", Codec.DOUBLE),
                    (settings, value) -> settings.riderViewHeight = nonNegative(value, 0.0),
                    settings -> settings.riderViewHeight)
            .documentation("Height in blocks above the mount's origin of the rider's-eye view, for a flight that draws no stand-in rider. With a stand-in rider the view sits at its head and this is not used. 0 uses RiderVisual.SeatOffsetY plus 1.5. Kept between 0 and 40. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("GroundSprintMultiplier", Codec.DOUBLE),
                    (settings, value) -> settings.groundSprintMultiplier = positive(value, 1.65),
                    settings -> settings.groundSprintMultiplier)
            .documentation("Multiplier on Movement.GroundedMoveSpeed while the sprint key is held and the mount is not backing up on the ground. Kept between 1 and 4. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("GroundBackwardMultiplier", Codec.DOUBLE),
                    (settings, value) -> settings.groundBackwardMultiplier = positive(value, 0.5),
                    settings -> settings.groundBackwardMultiplier)
            .documentation("Multiplier on Movement.GroundedMoveSpeed while the mount backs up on the ground. Kept between 0.05 and 1. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("GroundWalkMultiplier", Codec.DOUBLE),
                    (settings, value) -> settings.groundWalkMultiplier = positive(value, 0.4),
                    settings -> settings.groundWalkMultiplier)
            .documentation("Multiplier on Movement.GroundedMoveSpeed while the walk key is held on the ground. Kept between 0.05 and 1. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("GroundJumpSpeed", Codec.DOUBLE),
                    (settings, value) -> settings.groundJumpSpeed = nonNegative(value, 10.0),
                    settings -> settings.groundJumpSpeed)
            .documentation("Upward speed in blocks per second of the hop a short press of the ascend key gives on the ground. 0 turns the hop off. Kept between 0 and 40. Inheritance: missing nested key inherits parent value.")
            .add()
            .build();

    double cameraDistance = 10.0;
    double turnGain = 8.0;
    double yawRateDegrees = 360.0;
    double pitchRateDegrees = 240.0;
    double maxBodyPitchDegrees = 50.0;
    double maxRollDegrees = 35.0;
    double bankGain = 0.35;
    double riderViewHeight = 0.0;
    double groundSprintMultiplier = 1.65;
    double groundBackwardMultiplier = 0.5;
    double groundWalkMultiplier = 0.4;
    double groundJumpSpeed = 10.0;

    public double getCameraDistance() {
        return Math.min(40.0, Math.max(0.0, cameraDistance));
    }

    public double getTurnGain() {
        return Math.max(0.0, turnGain);
    }

    public double getYawRateDegrees() {
        return Math.max(0.0, yawRateDegrees);
    }

    public double getPitchRateDegrees() {
        return Math.max(0.0, pitchRateDegrees);
    }

    public double getMaxBodyPitchDegrees() {
        return Math.min(89.0, Math.max(0.0, maxBodyPitchDegrees));
    }

    public double getMaxRollDegrees() {
        return Math.min(89.0, Math.max(0.0, maxRollDegrees));
    }

    public double getBankGain() {
        return Math.max(0.0, bankGain);
    }

    /** 0 means the seat height plus a seated rider's eye height. */
    public double getRiderViewHeight() {
        return Math.min(40.0, Math.max(0.0, riderViewHeight));
    }

    public double getGroundSprintMultiplier() {
        return Math.min(4.0, Math.max(1.0, groundSprintMultiplier));
    }

    public double getGroundBackwardMultiplier() {
        return Math.min(1.0, Math.max(0.05, groundBackwardMultiplier));
    }

    public double getGroundWalkMultiplier() {
        return Math.min(1.0, Math.max(0.05, groundWalkMultiplier));
    }

    public double getGroundJumpSpeed() {
        return Math.min(40.0, Math.max(0.0, groundJumpSpeed));
    }

    void inheritMissingFrom(@Nonnull MountedFlightHandlingSettings parent,
                            @Nonnull Set<String> explicitNestedKeys) {
        if (!explicitNestedKeys.contains("CameraDistance")) cameraDistance = parent.cameraDistance;
        if (!explicitNestedKeys.contains("TurnGain")) turnGain = parent.turnGain;
        if (!explicitNestedKeys.contains("YawRateDegrees")) yawRateDegrees = parent.yawRateDegrees;
        if (!explicitNestedKeys.contains("PitchRateDegrees")) pitchRateDegrees = parent.pitchRateDegrees;
        if (!explicitNestedKeys.contains("MaxBodyPitchDegrees")) {
            maxBodyPitchDegrees = parent.maxBodyPitchDegrees;
        }
        if (!explicitNestedKeys.contains("MaxRollDegrees")) maxRollDegrees = parent.maxRollDegrees;
        if (!explicitNestedKeys.contains("BankGain")) bankGain = parent.bankGain;
        if (!explicitNestedKeys.contains("RiderViewHeight")) riderViewHeight = parent.riderViewHeight;
        if (!explicitNestedKeys.contains("GroundSprintMultiplier")) {
            groundSprintMultiplier = parent.groundSprintMultiplier;
        }
        if (!explicitNestedKeys.contains("GroundBackwardMultiplier")) {
            groundBackwardMultiplier = parent.groundBackwardMultiplier;
        }
        if (!explicitNestedKeys.contains("GroundWalkMultiplier")) {
            groundWalkMultiplier = parent.groundWalkMultiplier;
        }
        if (!explicitNestedKeys.contains("GroundJumpSpeed")) groundJumpSpeed = parent.groundJumpSpeed;
    }

    private static double positive(Double value, double fallback) {
        return value != null && Double.isFinite(value) && value > 0.0 ? value : fallback;
    }

    private static double nonNegative(Double value, double fallback) {
        return value != null && Double.isFinite(value) && value >= 0.0 ? value : fallback;
    }
}
