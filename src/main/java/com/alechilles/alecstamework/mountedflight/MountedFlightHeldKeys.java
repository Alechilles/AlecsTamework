package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import javax.annotation.Nonnull;

/**
 * Turns held jump, crouch and sprint keys into flight input, including the hold-to-launch
 * charge.
 */
public final class MountedFlightHeldKeys {
    private MountedFlightHeldKeys() {
    }

    /** True when the config has a charged launch at all. */
    public static boolean launchEnabled(@Nonnull TwMountedFlightConfig config) {
        return config.getLaunch().isEnabled();
    }

    /**
     * Applies one sample of held keys; the caller names the launch key. When {@code stateObserved}
     * is false the sample carries no key state, so only a grounded launch hold is honoured and the
     * jump, crouch and sprint flags are left as they were.
     */
    public static void apply(@Nonnull MountedFlightInputComponent input,
                             long now,
                             boolean jumpHeld,
                             boolean crouchHeld,
                             boolean sprintHeld,
                             boolean grounded,
                             boolean stateObserved,
                             boolean jumpHoldLaunchInput,
                             boolean crouchHoldLaunchInput) {
        boolean launchHeld = (jumpHoldLaunchInput && jumpHeld) || (crouchHoldLaunchInput && crouchHeld);
        handleLaunchCharge(input, now, jumpHoldLaunchInput || crouchHoldLaunchInput, launchHeld, grounded,
                stateObserved);
        boolean suppressLaunchJump = jumpHoldLaunchInput
                && (input.isLaunchCharging() || input.getLaunchReleasedAtMs() != 0L || (grounded && jumpHeld));
        boolean suppressLaunchCrouch = crouchHoldLaunchInput
                && (input.isLaunchCharging() || input.getLaunchReleasedAtMs() != 0L || (grounded && crouchHeld));
        if (stateObserved) {
            input.setJumping(!suppressLaunchJump && jumpHeld);
            input.setCrouching(!suppressLaunchCrouch && crouchHeld);
            input.updateSprinting(sprintHeld, now);
        }
    }

    /**
     * Starts a charge while the launch key is held on the ground, queues the release when an
     * observed sample shows the key up, and cancels a charge when launch input is not configured.
     */
    static void handleLaunchCharge(@Nonnull MountedFlightInputComponent input,
                                   long now,
                                   boolean launchInputConfigured,
                                   boolean launchHeld,
                                   boolean grounded,
                                   boolean launchStateObserved) {
        if (launchInputConfigured) {
            if (launchHeld && grounded) {
                input.beginLaunchCharge(now);
            } else if (launchStateObserved && !launchHeld && input.isLaunchCharging()) {
                input.queueLaunchRelease(now);
            }
        } else if (input.isLaunchCharging()) {
            input.cancelLaunchCharge();
        }
    }

}
