package com.alechilles.alecstamework.mountedflight;

/**
 * Decides what a mounted flight does when the rider's seat on the mount is gone.
 *
 * <p>The engine strips a mounted entity's seat on every teleport. A paused singleplayer world
 * teleports a player in place whenever their client reports movement, which a rider in flight
 * always does, so a pause used to end the flight. A rider who lost the seat but is still on the
 * mount is put back; a rider who was moved away, or who keeps losing the seat, is let go.</p>
 */
final class MountedFlightSeatRecovery {
    /** How far from the mount a rider may be and still be put back in the seat, in blocks. */
    static final double RESEAT_RADIUS = 24.0;
    /** Flying ticks after a re-seat during which another loss ends the flight. */
    static final int RESEAT_COOLDOWN_TICKS = 40;

    enum Action {
        /** Seat the rider on the mount again. */
        RESEAT,
        /** Give a seat that was just written time to appear. */
        WAIT,
        /** End the flight. */
        END
    }

    private MountedFlightSeatRecovery() {
    }

    /**
     * @param seatedElsewhere the rider has a seat, but on something other than the mount
     * @param distanceSquared squared distance between rider and mount, NaN when unknown
     * @param cooldownTicks   ticks left from the last re-seat
     * @param missingTicks    consecutive ticks without the seat, this one included
     * @param graceTicks      ticks a missing seat is tolerated before the flight ends
     */
    static Action decide(boolean seatedElsewhere,
                         double distanceSquared,
                         int cooldownTicks,
                         int missingTicks,
                         int graceTicks) {
        if (!seatedElsewhere && cooldownTicks <= 0 && distanceSquared <= RESEAT_RADIUS * RESEAT_RADIUS) {
            return Action.RESEAT;
        }
        return missingTicks > graceTicks ? Action.END : Action.WAIT;
    }
}
