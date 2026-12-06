package com.alechilles.alecstamework.avatarflight;

import com.alechilles.alecstamework.config.assets.AvatarFlightLaunchSettings;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import javax.annotation.Nonnull;

/**
 * Turns held jump, crouch and sprint keys into avatar-flight input, including the shared
 * hold-to-launch charge. Packet capture (avatar mode) and input actions (hybrid mode) both use it
 * so the launch charge behaves the same in both modes.
 */
public final class AvatarFlightHeldKeys {
    private AvatarFlightHeldKeys() {
    }

    /**
     * Applies one sample of held keys. When {@code stateObserved} is false the sample carries no
     * key state, so only a grounded launch hold is honoured and the jump, crouch and sprint flags
     * are left as they were.
     */
    public static void apply(@Nonnull AvatarFlightInputComponent input,
                             @Nonnull TwAvatarFlightConfig config,
                             long now,
                             boolean jumpHeld,
                             boolean crouchHeld,
                             boolean sprintHeld,
                             boolean grounded,
                             boolean stateObserved) {
        boolean launchEnabled = launchEnabled(config);
        apply(input, now, jumpHeld, crouchHeld, sprintHeld, grounded, stateObserved,
                launchEnabled && usesJumpHoldLaunch(config), launchEnabled && usesCrouchHoldLaunch(config));
    }

    /** True when the config has a charged launch at all. */
    public static boolean launchEnabled(@Nonnull TwAvatarFlightConfig config) {
        return !config.isUnderwater() && config.getLaunch().isEnabled();
    }

    /**
     * Applies one sample of held keys with the launch key named by the caller instead of read
     * from {@code Launch.PreferredInput}. Hybrid mode uses it to put the launch on its ascend key.
     */
    public static void apply(@Nonnull AvatarFlightInputComponent input,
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
            input.updateJumping(!suppressLaunchJump && jumpHeld, now, grounded);
            input.setCrouching(!suppressLaunchCrouch && crouchHeld);
            input.updateSprinting(sprintHeld, now);
        }
    }

    /**
     * Starts a charge while the launch key is held on the ground, queues the release when an
     * observed sample shows the key up, and cancels a charge when launch input is not configured.
     */
    static void handleLaunchCharge(@Nonnull AvatarFlightInputComponent input,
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

    private static boolean usesJumpHoldLaunch(@Nonnull TwAvatarFlightConfig config) {
        return AvatarFlightLaunchSettings.INPUT_JUMP_HOLD.equalsIgnoreCase(config.getLaunch().getPreferredInput())
                || AvatarFlightLaunchSettings.INPUT_JUMP_HOLD.equalsIgnoreCase(config.getLaunch().getFallbackInput());
    }

    private static boolean usesCrouchHoldLaunch(@Nonnull TwAvatarFlightConfig config) {
        return AvatarFlightLaunchSettings.INPUT_CROUCH_HOLD.equalsIgnoreCase(config.getLaunch().getPreferredInput())
                || AvatarFlightLaunchSettings.INPUT_CROUCH_HOLD.equalsIgnoreCase(config.getLaunch().getFallbackInput());
    }
}
