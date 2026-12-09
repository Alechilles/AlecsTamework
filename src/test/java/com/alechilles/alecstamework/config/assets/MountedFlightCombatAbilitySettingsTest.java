package com.alechilles.alecstamework.config.assets;

import com.hypixel.hytale.codec.ExtraInfo;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers normalization and codec decoding for mounted-flight combat abilities. */
class MountedFlightCombatAbilitySettingsTest {
    @Test
    void codecDecodesConfiguredAbilityAndNormalizesValues() {
        MountedFlightCombatAbilitySettings settings = MountedFlightCombatAbilitySettings.CODEC.decode(
                BsonDocument.parse("""
                        {
                          "RootInteraction": " Root_NPC_NordicDrake_Avatar_Fire_Ball ",
                          "Glyph": " FIRE ",
                          "GlyphTexturePath": " MyDragon/MountedFlightIcons/Fireball.png ",
                          "CooldownSeconds": 15
                        }
                        """),
                new ExtraInfo()
        );

        assertEquals("Root_NPC_NordicDrake_Avatar_Fire_Ball", settings.getRootInteraction());
        assertEquals("FIRE", settings.getGlyph());
        assertEquals("MyDragon/MountedFlightIcons/Fireball.png", settings.getGlyphTexturePath());
        assertEquals(15.0, settings.getCooldownSeconds());
        assertTrue(settings.isConfigured());
    }

    @Test
    void codecRoundTripPreservesConfiguredAbility() {
        MountedFlightCombatAbilitySettings decoded = MountedFlightCombatAbilitySettings.CODEC.decode(
                BsonDocument.parse("""
                        {
                          "RootInteraction": "Root_NPC_NordicDrake_Avatar_Fire_Ball",
                          "Glyph": "FIRE",
                          "GlyphTexturePath": "MyDragon/MountedFlightIcons/Fireball.png",
                          "CooldownSeconds": 15
                        }
                        """),
                new ExtraInfo()
        );

        MountedFlightCombatAbilitySettings roundTripped = MountedFlightCombatAbilitySettings.CODEC.decode(
                MountedFlightCombatAbilitySettings.CODEC.encode(decoded, new ExtraInfo()),
                new ExtraInfo()
        );

        assertEquals("Root_NPC_NordicDrake_Avatar_Fire_Ball", roundTripped.getRootInteraction());
        assertEquals("FIRE", roundTripped.getGlyph());
        assertEquals("MyDragon/MountedFlightIcons/Fireball.png", roundTripped.getGlyphTexturePath());
        assertEquals(15.0, roundTripped.getCooldownSeconds());
        assertTrue(roundTripped.isConfigured());
    }

    @Test
    void blankOrMissingRootInteractionIsUnavailable() {
        MountedFlightCombatAbilitySettings blank = MountedFlightCombatAbilitySettings.CODEC.decode(
                BsonDocument.parse("{ \"RootInteraction\": \"   \", \"Glyph\": \"FIRE\" }"),
                new ExtraInfo()
        );
        MountedFlightCombatAbilitySettings missing = MountedFlightCombatAbilitySettings.CODEC.decode(
                BsonDocument.parse("{ \"Glyph\": \"FIRE\" }"),
                new ExtraInfo()
        );

        assertFalse(blank.isConfigured());
        assertFalse(missing.isConfigured());
    }

    @Test
    void cooldownIsClampedToZeroWhenMissingOrNegative() {
        MountedFlightCombatAbilitySettings missing = MountedFlightCombatAbilitySettings.CODEC.decode(
                BsonDocument.parse("{ \"RootInteraction\": \"Root_Test\" }"), new ExtraInfo());
        MountedFlightCombatAbilitySettings negative = MountedFlightCombatAbilitySettings.CODEC.decode(
                BsonDocument.parse("{ \"RootInteraction\": \"Root_Test\", \"CooldownSeconds\": -1 }"),
                new ExtraInfo());

        assertEquals(0.0, missing.getCooldownSeconds());
        assertEquals(0.0, negative.getCooldownSeconds());
    }
}
