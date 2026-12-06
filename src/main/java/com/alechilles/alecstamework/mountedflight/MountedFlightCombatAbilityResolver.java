package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightCombatAbilitySettings;
import com.alechilles.alecstamework.config.assets.MountedFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Resolves a configured mounted-flight combat root without executing gameplay effects. */
public final class MountedFlightCombatAbilityResolver {
    /** Resolves the slot's ability from the flight's config, or unavailable when it has none. */
    @Nonnull
    public Resolution resolve(@Nullable MountedFlightComponent flight,
                              @Nullable TwMountedFlightConfig config,
                              @Nullable MountedFlightCombatAbilitySlot slot) {
        if (flight == null || config == null || !config.isEnabled() || slot == null) {
            return Resolution.unavailable();
        }
        MountedFlightCombatAbilitySettings ability = config.getCombatAbility(slot);
        return ability == null ? Resolution.unavailable()
                : Resolution.available(ability.getRootInteraction(), ability.getCooldownSeconds());
    }

    /** Immutable outcome that intentionally contains no executable interaction object. */
    public record Resolution(@Nonnull String rootInteractionId, double cooldownSeconds) {
        private static final Resolution UNAVAILABLE = new Resolution("", 0.0);

        @Nonnull
        public static Resolution unavailable() {
            return UNAVAILABLE;
        }

        @Nonnull
        public static Resolution available(@Nullable String rootInteractionId, double cooldownSeconds) {
            if (rootInteractionId == null || rootInteractionId.isBlank()) return unavailable();
            double normalizedCooldown = Double.isFinite(cooldownSeconds) ? Math.max(0.0, cooldownSeconds) : 0.0;
            return new Resolution(rootInteractionId.trim(), normalizedCooldown);
        }

        public boolean isAvailable() {
            return !rootInteractionId.isEmpty();
        }
    }
}
