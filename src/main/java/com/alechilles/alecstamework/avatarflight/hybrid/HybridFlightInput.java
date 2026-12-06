package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.avatarflight.AvatarFlightHeldKeys;
import com.alechilles.alecstamework.avatarflight.AvatarFlightInputComponent;
import com.alechilles.alecstamework.config.assets.AvatarFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.AvatarFlightHybridSettings;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import com.hypixel.hytale.protocol.InputActionTrigger;
import java.util.List;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Maps the hybrid flight input actions to held keys and applies them to the avatar-flight input.
 *
 * <p>A passenger's movement keys do not reach the server as movement, so hybrid flight binds its
 * own input actions. Each press and release arrives as an event; the held set lives on the input
 * component and the hybrid tick re-applies it every tick, so a held key keeps its intent alive.</p>
 */
public final class HybridFlightInput {
    public static final String FORWARD_ACTION = "Tamework_Flight_Forward";
    public static final String BACK_ACTION = "Tamework_Flight_Back";
    public static final String ASCEND_ACTION = "Tamework_Flight_Ascend";
    public static final String DESCEND_ACTION = "Tamework_Flight_Descend";
    public static final String SPRINT_ACTION = "Tamework_Flight_Sprint";
    public static final String LEFT_ACTION = "Tamework_Flight_Left";
    public static final String RIGHT_ACTION = "Tamework_Flight_Right";
    /**
     * Ends the flight. The client ignores its interact key while its camera is attached to the
     * mount, so the usual dismount never reaches the server in hybrid flight.
     */
    public static final String DISMOUNT_ACTION = "Tamework_Flight_Dismount";
    /** Held to look around the mount without steering it. */
    public static final String FREELOOK_ACTION = "Tamework_Flight_Freelook";
    /**
     * A forward boost on each press, the talisman boost of avatar mode. The client starts no item
     * interactions while its player is a passenger, so the talisman key itself never arrives.
     */
    public static final String BOOST_ACTION = "Tamework_Flight_Boost";
    /** Fires the flight config's Ability2 combat ability from the mount. */
    public static final String ABILITY2_ACTION = "Tamework_Flight_Ability2";
    /** Fires the flight config's Ability3 combat ability from the mount. */
    public static final String ABILITY3_ACTION = "Tamework_Flight_Ability3";
    /** Held to walk on the ground instead of the default run. */
    public static final String WALK_ACTION = "Tamework_Flight_Walk";
    /** Switches between the follow camera and the rider's-eye view on each press. */
    public static final String VIEW_ACTION = "Tamework_Flight_View";
    public static final List<String> ACTION_IDS = List.of(FORWARD_ACTION, BACK_ACTION, ASCEND_ACTION,
            DESCEND_ACTION, SPRINT_ACTION, LEFT_ACTION, RIGHT_ACTION, DISMOUNT_ACTION, FREELOOK_ACTION,
            BOOST_ACTION, ABILITY2_ACTION, ABILITY3_ACTION, WALK_ACTION, VIEW_ACTION);
    /** How far above the seat the rider's-eye view sits when the config names no height. */
    static final double RIDER_EYE_ABOVE_SEAT = 1.5;
    /**
     * How far ahead of the head's centre the rider's-eye view looks from, in blocks at a model
     * scale of one. A little more than the corner of the stand-in rider's head is from its centre.
     */
    static final double RIDER_VIEW_FORWARD = 0.45;
    /**
     * How long after mounting a dismount press is ignored. The dismount key defaults to the
     * interact key, so the press that mounted would otherwise end the flight at once.
     */
    static final long DISMOUNT_GRACE_MS = 750L;
    /** Forward speed in blocks per second below which a flight with no key held counts as stopped. */
    static final double GLIDE_MIN_FORWARD_SPEED = 0.25;

    static final int FORWARD = 1;
    static final int BACK = 1 << 1;
    static final int ASCEND = 1 << 2;
    static final int DESCEND = 1 << 3;
    static final int SPRINT = 1 << 4;
    static final int LEFT = 1 << 5;
    static final int RIGHT = 1 << 6;
    static final int FREELOOK = 1 << 7;
    static final int WALK = 1 << 8;

    private HybridFlightInput() {
    }

    /** The held-key bit for an action id, or 0 for an action hybrid flight does not use. */
    static int keyFor(@Nullable String actionId) {
        if (actionId == null) {
            return 0;
        }
        return switch (actionId) {
            case FORWARD_ACTION -> FORWARD;
            case BACK_ACTION -> BACK;
            case ASCEND_ACTION -> ASCEND;
            case DESCEND_ACTION -> DESCEND;
            case SPRINT_ACTION -> SPRINT;
            case LEFT_ACTION -> LEFT;
            case RIGHT_ACTION -> RIGHT;
            case FREELOOK_ACTION -> FREELOOK;
            case WALK_ACTION -> WALK;
            default -> 0;
        };
    }

    /** Started presses a key; Completed and Canceled release it. */
    static int update(int held, int key, @Nullable InputActionTrigger trigger) {
        if (key == 0 || trigger == null) {
            return held;
        }
        return trigger == InputActionTrigger.Started ? held | key : held & ~key;
    }

    /** Forward and back cancel out when both are held. */
    static double forwardAxis(int held) {
        boolean forward = (held & FORWARD) != 0;
        boolean back = (held & BACK) != 0;
        return forward == back ? 0.0 : forward ? 1.0 : -1.0;
    }

    /** The combat ability slot a fresh press of an ability action asks for, or null. */
    @Nullable
    static AvatarFlightCombatAbilitySlot abilityRequest(@Nullable String actionId,
                                                        @Nullable InputActionTrigger trigger) {
        if (trigger != InputActionTrigger.Started || actionId == null) {
            return null;
        }
        return switch (actionId) {
            case ABILITY2_ACTION -> AvatarFlightCombatAbilitySlot.ABILITY_2;
            case ABILITY3_ACTION -> AvatarFlightCombatAbilitySlot.ABILITY_3;
            default -> null;
        };
    }

    /** True for a fresh press of the dismount action once the mounting press has passed. */
    static boolean isDismountRequest(@Nullable String actionId,
                                     @Nullable InputActionTrigger trigger,
                                     long mountedAtMs,
                                     long now) {
        return DISMOUNT_ACTION.equals(actionId) && trigger == InputActionTrigger.Started
                && now - mountedAtMs >= DISMOUNT_GRACE_MS;
    }

    /**
     * Vertical speed to carry into the next flight step. The flight controller sinks at the
     * descend speed while the descend key is held and then lets that sink decay like any other
     * momentum, which reads as a descent that only a flap ends. A released descent drops its sink
     * here, so the mount levels off and glides on from there.
     */
    static double verticalSpeedAfterDescent(boolean wasDescending, boolean descendHeld, double verticalSpeed) {
        return wasDescending && !descendHeld && verticalSpeed < 0.0 ? 0.0 : verticalSpeed;
    }

    /** Positive is right. Left and right cancel out when both are held. */
    static double strafeAxis(int held) {
        boolean left = (held & LEFT) != 0;
        boolean right = (held & RIGHT) != 0;
        return left == right ? 0.0 : right ? 1.0 : -1.0;
    }

    /**
     * Whether an ascend-key event asks for a ground hop. With a charged launch the ascend key
     * charges it while held on the ground, so a hop is a release before the charge reaches
     * {@code Launch.MinChargeMs}; a longer hold is a launch. Without a launch the press itself
     * hops.
     *
     * @param chargedMs how long the launch had charged before this event, or negative when no
     *                  charge was running
     */
    static boolean isHopRequest(@Nullable InputActionTrigger trigger,
                                boolean grounded,
                                boolean launchEnabled,
                                long chargedMs,
                                double minChargeMs) {
        if (trigger == null) {
            return false;
        }
        if (!launchEnabled) {
            return trigger == InputActionTrigger.Started && grounded;
        }
        return trigger != InputActionTrigger.Started && chargedMs >= 0L && chargedMs < minChargeMs;
    }

    /**
     * Whether a launch charge holds the mount still. A charge shorter than
     * {@code Launch.MinChargeMs} may still turn out to be a hop, and a running jump must not
     * stall, so the walk stops only once the hold has become a launch.
     */
    static boolean chargeLocksWalk(@Nonnull AvatarFlightInputComponent input,
                                   @Nonnull TwAvatarFlightConfig config,
                                   long now) {
        return input.isLaunchCharging()
                && now - input.getLaunchChargeStartedAtMs() >= config.getLaunch().getMinChargeMs();
    }

    /**
     * Height of the rider's-eye view above the mount's origin when no stand-in rider's head
     * marks the spot: {@code Hybrid.RiderViewHeight} when set, else the seat height plus a
     * seated rider's eye height.
     */
    static double riderViewHeight(double configuredHeight, double seatOffsetY) {
        return configuredHeight > 0.0 ? configuredHeight : Math.max(0.0, seatOffsetY) + RIDER_EYE_ABOVE_SEAT;
    }

    static boolean freelookHeld(int held) {
        return (held & FREELOOK) != 0;
    }

    static boolean sprintHeld(int held) {
        return (held & SPRINT) != 0;
    }

    /**
     * How a mount covers ground: its share of {@code Movement.GroundedMoveSpeed} and whether
     * that pace is a run. The client plays the Walk animation for the walking movement state
     * and Run otherwise, so the pace also picks the animation.
     */
    record GroundGait(double speedMultiplier, boolean run) {
    }

    /**
     * The gait of a mount moving on the ground. It runs by default, as a player on foot does.
     * Backing up is slower and cannot sprint; the walk key slows it to a walk and wins over the
     * sprint key.
     */
    @Nonnull
    static GroundGait groundGait(int held, boolean backing, @Nonnull AvatarFlightHybridSettings hybrid) {
        if (backing) {
            return new GroundGait(hybrid.getGroundBackwardMultiplier(), false);
        }
        if ((held & WALK) != 0) {
            return new GroundGait(hybrid.getGroundWalkMultiplier(), false);
        }
        return new GroundGait(sprintHeld(held) ? hybrid.getGroundSprintMultiplier() : 1.0, true);
    }

    /**
     * Forward intent for the flight controller. A held forward or back key decides it. With
     * neither held, a mount that is flying forward keeps gliding, as avatar mode does when it
     * reads the intent from the player's own motion; a stopped or backward-drifting mount
     * hovers. On the ground only the keys count.
     */
    static double flightForwardAxis(int held, boolean flying, double forwardSpeed) {
        if ((held & (FORWARD | BACK)) != 0 || !flying) {
            return forwardAxis(held);
        }
        return forwardSpeed > GLIDE_MIN_FORWARD_SPEED ? 1.0 : 0.0;
    }

    /**
     * Records a press or release and applies the resulting held keys at once, so a launch
     * release is seen on the event rather than a tick later.
     */
    public static void onAction(@Nonnull AvatarFlightInputComponent input,
                                @Nonnull TwAvatarFlightConfig config,
                                @Nullable String actionId,
                                @Nullable InputActionTrigger trigger,
                                long now) {
        if (BOOST_ACTION.equals(actionId)) {
            if (trigger == InputActionTrigger.Started) {
                input.queueReinsBoost(now);
                input.setLastInputAtMs(now);
            }
            return;
        }
        if (VIEW_ACTION.equals(actionId)) {
            if (trigger == InputActionTrigger.Started) {
                // The hybrid tick sends the camera for the view picked here.
                input.setHybridRiderView(!input.isHybridRiderView());
                input.setLastInputAtMs(now);
            }
            return;
        }
        int key = keyFor(actionId);
        if (key == 0) {
            return;
        }
        boolean grounded = input.isOnGround();
        long chargedMs = input.isLaunchCharging() ? now - input.getLaunchChargeStartedAtMs() : -1L;
        input.setHybridHeldKeys(update(input.getHybridHeldKeys(), key, trigger));
        applyHeld(input, config, grounded, now);
        if (key == ASCEND && isHopRequest(trigger, grounded, AvatarFlightHeldKeys.launchEnabled(config),
                chargedMs, config.getLaunch().getMinChargeMs())) {
            input.queueHybridHop(now);
        }
        input.setLastInputAtMs(now);
    }

    /**
     * Writes the held keys into the input: forward and strafe axes, ascend as jump, descend as
     * crouch and sprint, through the launch-charge rules avatar mode uses. The ascend key is
     * always the launch key here, whatever {@code Launch.PreferredInput} names for avatar
     * mode: held on the ground it charges the launch. Stamps the input time while any key is
     * held so held intent does not go stale.
     */
    public static void applyHeld(@Nonnull AvatarFlightInputComponent input,
                                 @Nonnull TwAvatarFlightConfig config,
                                 boolean grounded,
                                 long now) {
        int held = input.getHybridHeldKeys();
        input.setForwardAxis(forwardAxis(held));
        input.setStrafeAxis(strafeAxis(held));
        input.setVerticalAxis(0.0);
        AvatarFlightHeldKeys.apply(input, now,
                (held & ASCEND) != 0, (held & DESCEND) != 0, (held & SPRINT) != 0, grounded, true,
                AvatarFlightHeldKeys.launchEnabled(config), false);
        if (held != 0) {
            input.setLastInputAtMs(now);
        }
    }
}
