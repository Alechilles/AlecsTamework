package com.alechilles.alecstamework.mountedflight;

/**
 * Holds the heading a mount keeps while its rider looks around with the freelook key.
 *
 * <p>The follow camera mirrors its rotation into the rider's look, and the mount steers toward
 * that look. While freelook is held the mount steers toward the look it had on the press instead.
 * On release the camera is sent back behind the mount, and the held heading stays in force for a
 * moment so the mount does not swing toward the last freelook direction before the camera's new
 * rotation reaches the server.</p>
 */
public final class MountedFlightFreelook {
    /** Ticks the held heading outlasts the release while the camera swings back. */
    static final int SETTLE_TICKS = 15;
    /** A look within this angle of the held heading counts as back behind the mount, in radians. */
    static final float SETTLED_ANGLE = 0.12f;

    private boolean active;
    private int settleTicks;
    private float yaw;
    private float pitch;

    /**
     * The look to steer by this tick.
     *
     * @param recenter true on the tick the camera must be sent back to this yaw and pitch
     */
    record Look(float yaw, float pitch, boolean recenter) {
    }

    /** Advances one tick with the freelook key state and the rider's current look. */
    Look step(boolean held, float lookYaw, float lookPitch) {
        boolean recenter = false;
        if (held && !active) {
            // A press while the camera is still swinging back keeps the heading already held.
            if (settleTicks == 0) {
                yaw = lookYaw;
                pitch = lookPitch;
            }
            active = true;
            settleTicks = 0;
        } else if (!held && active) {
            active = false;
            if (!settled(lookYaw, lookPitch)) {
                settleTicks = SETTLE_TICKS;
                recenter = true;
            }
        }
        if (active) {
            return new Look(yaw, pitch, false);
        }
        if (settleTicks > 0) {
            settleTicks--;
            if (!recenter && settled(lookYaw, lookPitch)) {
                settleTicks = 0;
            } else {
                return new Look(yaw, pitch, recenter);
            }
        }
        return new Look(lookYaw, lookPitch, false);
    }

    private boolean settled(float lookYaw, float lookPitch) {
        double yawError = Math.IEEEremainder((double) lookYaw - yaw, 2.0 * Math.PI);
        return Math.abs(yawError) <= SETTLED_ANGLE && Math.abs(lookPitch - pitch) <= SETTLED_ANGLE;
    }

    /** Copies the held heading into {@code target}, for the owning component's clone. */
    public void copyInto(MountedFlightFreelook target) {
        target.active = active;
        target.settleTicks = settleTicks;
        target.yaw = yaw;
        target.pitch = pitch;
    }
}
