package com.alechilles.alecstamework.avatarflight;

import com.alechilles.alecstamework.config.assets.AvatarFlightCombatAbilitySettings;
import com.alechilles.alecstamework.config.assets.AvatarFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.TwAvatarFlightConfig;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Resolves a configured avatar-flight combat root without executing gameplay effects. */
public final class AvatarFlightCombatAbilityResolver {
    /** Resolves the slot's ability from the flight's config, or unavailable when it has none. */
    @Nonnull
    public Resolution resolve(@Nullable AvatarFlightComponent flight,
                              @Nullable TwAvatarFlightConfig config,
                              @Nullable AvatarFlightCombatAbilitySlot slot) {
        if (flight == null || config == null || !config.isEnabled() || slot == null) {
            return Resolution.unavailable();
        }
        AvatarFlightCombatAbilitySettings ability = config.getCombatAbility(slot);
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
