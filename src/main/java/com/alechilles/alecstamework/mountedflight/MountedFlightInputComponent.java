package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.Tamework;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nullable;

/**
 * Stores the latest packet-derived movement intent for mounted flight.
 */
public final class MountedFlightInputComponent implements Component<EntityStore> {
    public static final BuilderCodec<MountedFlightInputComponent> CODEC = BuilderCodec.builder(
            MountedFlightInputComponent.class,
            MountedFlightInputComponent::new
    )
            .<Double>append(new KeyedCodec<>("ForwardAxis", Codec.DOUBLE),
                    MountedFlightInputComponent::setForwardAxis,
                    MountedFlightInputComponent::getForwardAxis)
            .add()
            .<Double>append(new KeyedCodec<>("StrafeAxis", Codec.DOUBLE),
                    MountedFlightInputComponent::setStrafeAxis,
                    MountedFlightInputComponent::getStrafeAxis)
            .add()
            .<Double>append(new KeyedCodec<>("VerticalAxis", Codec.DOUBLE),
                    MountedFlightInputComponent::setVerticalAxis,
                    MountedFlightInputComponent::getVerticalAxis)
            .add()
            .<Boolean>append(new KeyedCodec<>("Jumping", Codec.BOOLEAN),
                    MountedFlightInputComponent::setJumping,
                    MountedFlightInputComponent::isJumping)
            .add()
            .<Boolean>append(new KeyedCodec<>("Crouching", Codec.BOOLEAN),
                    MountedFlightInputComponent::setCrouching,
                    MountedFlightInputComponent::isCrouching)
            .add()
            .<Boolean>append(new KeyedCodec<>("Sprinting", Codec.BOOLEAN),
                    MountedFlightInputComponent::setSprinting,
                    MountedFlightInputComponent::isSprinting)
            .add()
            .<Boolean>append(new KeyedCodec<>("OnGround", Codec.BOOLEAN),
                    MountedFlightInputComponent::setOnGround,
                    MountedFlightInputComponent::isOnGround)
            .add()
            .<Double>append(new KeyedCodec<>("YawRadians", Codec.DOUBLE),
                    MountedFlightInputComponent::setYawRadians,
                    MountedFlightInputComponent::getYawRadians)
            .add()
            .<Double>append(new KeyedCodec<>("PitchRadians", Codec.DOUBLE),
                    MountedFlightInputComponent::setPitchRadians,
                    MountedFlightInputComponent::getPitchRadians)
            .add()
            .<Long>append(new KeyedCodec<>("LastInputAtMs", Codec.LONG),
                    MountedFlightInputComponent::setLastInputAtMs,
                    MountedFlightInputComponent::getLastInputAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("ReinsBoostQueuedAtMs", Codec.LONG),
                    MountedFlightInputComponent::setReinsBoostQueuedAtMs,
                    MountedFlightInputComponent::getReinsBoostQueuedAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("SprintBoostQueuedAtMs", Codec.LONG),
                    MountedFlightInputComponent::setSprintBoostQueuedAtMs,
                    MountedFlightInputComponent::getSprintBoostQueuedAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("LaunchChargeStartedAtMs", Codec.LONG),
                    MountedFlightInputComponent::setLaunchChargeStartedAtMs,
                    MountedFlightInputComponent::getLaunchChargeStartedAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("LaunchReleasedAtMs", Codec.LONG),
                    MountedFlightInputComponent::setLaunchReleasedAtMs,
                    MountedFlightInputComponent::getLaunchReleasedAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("LaunchHoldMs", Codec.LONG),
                    MountedFlightInputComponent::setLaunchHoldMs,
                    MountedFlightInputComponent::getLaunchHoldMs)
            .add()
            .build();

    private double forwardAxis;
    private double strafeAxis;
    private double verticalAxis;
    private boolean jumping;
    private boolean crouching;
    private boolean sprinting;
    private boolean onGround = true;
    private double yawRadians;
    private double pitchRadians;
    private long lastInputAtMs;
    private long reinsBoostQueuedAtMs;
    private long sprintBoostQueuedAtMs;
    private long launchChargeStartedAtMs;
    private long launchReleasedAtMs;
    private long launchHoldMs;
    /** Not persisted: input-action keys held right now, as bits the mounted flight package defines. */
    private int heldKeys;
    /** Not persisted: when a ground hop was asked for, or 0. */
    private long hopQueuedAtMs;
    /** Not persisted: when the back key was last pressed, or 0. */
    private long brakePressedAtMs;
    /** Not persisted: true while the rider has picked the rider's-eye view. */
    private boolean riderView;

    @Nullable
    public static ComponentType<EntityStore, MountedFlightInputComponent> getComponentType() {
        Tamework instance = Tamework.getInstance();
        return instance == null ? null : instance.getMountedFlightInputComponentType();
    }

    public double getForwardAxis() {
        return forwardAxis;
    }

    public void setForwardAxis(@Nullable Double forwardAxis) {
        this.forwardAxis = clampAxis(forwardAxis);
    }

    public double getStrafeAxis() {
        return strafeAxis;
    }

    public void setStrafeAxis(@Nullable Double strafeAxis) {
        this.strafeAxis = clampAxis(strafeAxis);
    }

    public double getVerticalAxis() {
        return verticalAxis;
    }

    public void setVerticalAxis(@Nullable Double verticalAxis) {
        this.verticalAxis = clampAxis(verticalAxis);
    }

    public boolean isJumping() {
        return jumping;
    }

    public void setJumping(@Nullable Boolean jumping) {
        this.jumping = jumping != null && jumping;
    }

    public boolean isCrouching() {
        return crouching;
    }

    public void setCrouching(@Nullable Boolean crouching) {
        this.crouching = crouching != null && crouching;
    }

    public boolean isSprinting() {
        return sprinting;
    }

    public void setSprinting(@Nullable Boolean sprinting) {
        this.sprinting = sprinting != null && sprinting;
    }

    public void updateSprinting(@Nullable Boolean sprinting, long nowMs) {
        boolean next = sprinting != null && sprinting;
        if (next && !this.sprinting) {
            sprintBoostQueuedAtMs = nowMs;
        }
        this.sprinting = next;
    }

    public boolean isOnGround() {
        return onGround;
    }

    public void setOnGround(@Nullable Boolean onGround) {
        this.onGround = onGround != null && onGround;
    }

    public double getYawRadians() {
        return yawRadians;
    }

    public void setYawRadians(@Nullable Double yawRadians) {
        this.yawRadians = finiteOrZero(yawRadians);
    }

    public double getPitchRadians() {
        return pitchRadians;
    }

    public void setPitchRadians(@Nullable Double pitchRadians) {
        this.pitchRadians = finiteOrZero(pitchRadians);
    }

    public long getLastInputAtMs() {
        return lastInputAtMs;
    }

    public void setLastInputAtMs(@Nullable Long lastInputAtMs) {
        this.lastInputAtMs = lastInputAtMs == null ? 0L : lastInputAtMs;
    }

    public long getReinsBoostQueuedAtMs() {
        return reinsBoostQueuedAtMs;
    }

    public void setReinsBoostQueuedAtMs(@Nullable Long reinsBoostQueuedAtMs) {
        this.reinsBoostQueuedAtMs = reinsBoostQueuedAtMs == null ? 0L : reinsBoostQueuedAtMs;
    }

    public long getSprintBoostQueuedAtMs() {
        return sprintBoostQueuedAtMs;
    }

    public void setSprintBoostQueuedAtMs(@Nullable Long sprintBoostQueuedAtMs) {
        this.sprintBoostQueuedAtMs = sprintBoostQueuedAtMs == null ? 0L : sprintBoostQueuedAtMs;
    }

    public long getLaunchChargeStartedAtMs() {
        return launchChargeStartedAtMs;
    }

    public void setLaunchChargeStartedAtMs(@Nullable Long launchChargeStartedAtMs) {
        this.launchChargeStartedAtMs = launchChargeStartedAtMs == null ? 0L : launchChargeStartedAtMs;
    }

    public long getLaunchReleasedAtMs() {
        return launchReleasedAtMs;
    }

    public void setLaunchReleasedAtMs(@Nullable Long launchReleasedAtMs) {
        this.launchReleasedAtMs = launchReleasedAtMs == null ? 0L : launchReleasedAtMs;
    }

    public long getLaunchHoldMs() {
        return launchHoldMs;
    }

    public void setLaunchHoldMs(@Nullable Long launchHoldMs) {
        this.launchHoldMs = Math.max(0L, launchHoldMs == null ? 0L : launchHoldMs);
    }

    public void queueReinsBoost(long nowMs) {
        reinsBoostQueuedAtMs = nowMs;
    }

    public boolean consumeReinsBoost(long nowMs, long maxAgeMs) {
        boolean applies = queuedIntentApplies(reinsBoostQueuedAtMs, nowMs, maxAgeMs);
        reinsBoostQueuedAtMs = 0L;
        return applies;
    }

    public boolean consumeSprintBoost(long nowMs, long maxAgeMs) {
        boolean applies = queuedIntentApplies(sprintBoostQueuedAtMs, nowMs, maxAgeMs);
        sprintBoostQueuedAtMs = 0L;
        return applies;
    }

    public void beginLaunchCharge(long nowMs) {
        if (!isLaunchCharging() && launchReleasedAtMs == 0L) {
            launchChargeStartedAtMs = nowMs;
        }
    }

    public boolean isLaunchCharging() {
        return launchChargeStartedAtMs != 0L;
    }

    public void cancelLaunchCharge() {
        launchChargeStartedAtMs = 0L;
    }

    public void queueLaunchRelease(long nowMs) {
        if (!isLaunchCharging()) {
            return;
        }
        launchHoldMs = Math.max(0L, nowMs - launchChargeStartedAtMs);
        launchReleasedAtMs = nowMs;
        launchChargeStartedAtMs = 0L;
    }

    public boolean consumeLaunchRelease(long nowMs, long maxAgeMs) {
        boolean applies = queuedIntentApplies(launchReleasedAtMs, nowMs, maxAgeMs);
        launchReleasedAtMs = 0L;
        return applies;
    }

    public boolean isStale(long nowMs, long timeoutMs) {
        return lastInputAtMs == 0L || nowMs - lastInputAtMs > timeoutMs;
    }

    public int getHeldKeys() {
        return heldKeys;
    }

    public void setHeldKeys(int heldKeys) {
        this.heldKeys = heldKeys;
    }

    public boolean isRiderView() {
        return riderView;
    }

    public void setRiderView(boolean riderView) {
        this.riderView = riderView;
    }

    /** Asks the flight tick for one ground hop. */
    public void queueHop(long nowMs) {
        hopQueuedAtMs = nowMs;
    }

    /** Takes the queued hop. True when one was asked for no longer than {@code maxAgeMs} ago. */
    public boolean consumeHop(long nowMs, long maxAgeMs) {
        boolean applies = queuedIntentApplies(hopQueuedAtMs, nowMs, maxAgeMs);
        hopQueuedAtMs = 0L;
        return applies;
    }

    /** Records a fresh press of the back key for the flight tick's airbrake cue. */
    public void queueBrakePress(long nowMs) {
        brakePressedAtMs = nowMs;
    }

    /** Takes the queued back-key press. True when it is no older than {@code maxAgeMs}. */
    public boolean consumeBrakePress(long nowMs, long maxAgeMs) {
        boolean applies = queuedIntentApplies(brakePressedAtMs, nowMs, maxAgeMs);
        brakePressedAtMs = 0L;
        return applies;
    }

    @Override
    public MountedFlightInputComponent clone() {
        MountedFlightInputComponent clone = new MountedFlightInputComponent();
        clone.forwardAxis = forwardAxis;
        clone.strafeAxis = strafeAxis;
        clone.verticalAxis = verticalAxis;
        clone.jumping = jumping;
        clone.crouching = crouching;
        clone.sprinting = sprinting;
        clone.onGround = onGround;
        clone.yawRadians = yawRadians;
        clone.pitchRadians = pitchRadians;
        clone.lastInputAtMs = lastInputAtMs;
        clone.reinsBoostQueuedAtMs = reinsBoostQueuedAtMs;
        clone.sprintBoostQueuedAtMs = sprintBoostQueuedAtMs;
        clone.launchChargeStartedAtMs = launchChargeStartedAtMs;
        clone.launchReleasedAtMs = launchReleasedAtMs;
        clone.launchHoldMs = launchHoldMs;
        clone.heldKeys = heldKeys;
        clone.hopQueuedAtMs = hopQueuedAtMs;
        clone.brakePressedAtMs = brakePressedAtMs;
        clone.riderView = riderView;
        return clone;
    }

    private static boolean queuedIntentApplies(long queuedAtMs, long nowMs, long maxAgeMs) {
        if (queuedAtMs == 0L) {
            return false;
        }
        return maxAgeMs <= 0L || nowMs - queuedAtMs <= maxAgeMs;
    }

    private static double clampAxis(@Nullable Double value) {
        double finite = finiteOrZero(value);
        return Math.max(-1.0, Math.min(1.0, finite));
    }

    private static double finiteOrZero(@Nullable Double value) {
        return value != null && Double.isFinite(value) ? value : 0.0;
    }
}
