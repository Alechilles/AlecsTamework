package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightCombatAbilitySlot;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.codec.ExtraInfo;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers config-only resolution for native mounted-flight combat inputs. */
class MountedFlightCombatAbilityResolverTest {
    private final MountedFlightCombatAbilityResolver resolver = new MountedFlightCombatAbilityResolver();

    @Test
    void noActiveFlightStateIsUnavailable() {
        assertFalse(resolver.resolve(null, configuredAbility(), MountedFlightCombatAbilitySlot.ABILITY_2).isAvailable());
    }

    @Test
    void missingConfigIsUnavailable() {
        assertFalse(resolver.resolve(activeFlight(), null, MountedFlightCombatAbilitySlot.ABILITY_2).isAvailable());
    }

    @Test
    void configuredAbilityResolvesItsRootWithoutExecutingIt() {
        MountedFlightCombatAbilityResolver.Resolution resolution = resolver.resolve(
                activeFlight(), configuredAbility(), MountedFlightCombatAbilitySlot.ABILITY_2);

        assertTrue(resolution.isAvailable());
        assertEquals("Root_NPC_NordicDrake_Avatar_Fire_Ball", resolution.rootInteractionId());
        assertEquals(15.0, resolution.cooldownSeconds());
    }

    @Test
    void configuredButBlankRootIsUnavailable() {
        assertFalse(resolver.resolve(activeFlight(), blankAbility(), MountedFlightCombatAbilitySlot.ABILITY_2).isAvailable());
    }

    @Test
    void disabledCapturedConfigIsUnavailable() {
        TwMountedFlightConfig disabledConfig = TwMountedFlightConfig.CODEC.decode(BsonDocument.parse("""
                { "Enabled": false, "CombatAbilities": {
                  "Ability2": {
                    "RootInteraction": "Root_NPC_NordicDrake_Avatar_Fire_Ball",
                    "CooldownSeconds": 15
                  }
                } }
                """), new ExtraInfo());

        assertFalse(resolver.resolve(activeFlight(), disabledConfig,
                MountedFlightCombatAbilitySlot.ABILITY_2).isAvailable());
    }

    private static MountedFlightComponent activeFlight() {
        return new MountedFlightComponent("TestFlight", 1L);
    }

    private static TwMountedFlightConfig configuredAbility() {
        return TwMountedFlightConfig.CODEC.decode(BsonDocument.parse("""
                { "CombatAbilities": {
                  "Ability2": {
                    "RootInteraction": "Root_NPC_NordicDrake_Avatar_Fire_Ball",
                    "CooldownSeconds": 15
                  }
                } }
                """), new ExtraInfo());
    }

    private static TwMountedFlightConfig blankAbility() {
        return TwMountedFlightConfig.CODEC.decode(BsonDocument.parse("""
                { "CombatAbilities": {
                  "Ability2": { "RootInteraction": "   " }
                } }
                """), new ExtraInfo());
    }
}
