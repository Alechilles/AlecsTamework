package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.codec.ExtraInfo;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountedFlightHudViewModelTest {
    private static final double EPSILON = 0.0001;

    @Test
    void hudRefreshesOnlyChangedStateAfterThrottleInterval() {
        MountedFlightHudViewModel previous = MountedFlightHudViewModel.visible(
                0.25, 3.0, 6.0, false, "NONE");
        MountedFlightHudViewModel changed = MountedFlightHudViewModel.visible(
                0.5, 3.0, 6.0, false, "NONE");

        assertFalse(MountedFlightHudSystem.shouldRefresh(null, 1_000L, changed, 1_100L, 100L));
        assertFalse(MountedFlightHudSystem.shouldRefresh(previous, 1_000L, previous, 2_000L, 100L));
        assertFalse(MountedFlightHudSystem.shouldRefresh(previous, 1_000L, changed, 1_099L, 100L));
        assertTrue(MountedFlightHudSystem.shouldRefresh(previous, 1_000L, changed, 1_100L, 100L));
    }

    @Test
    void combatCooldownCapsHudRefreshIntervalAtOneSecond() {
        MountedFlightHudViewModel ready = MountedFlightHudViewModel.visible(
                0.5, 3.0, 6.0, false, "NONE");
        MountedFlightHudViewModel coolingDown = MountedFlightHudViewModel.visible(
                0.5, 0.5, 0.0, 3.0, 6.0, false, "NONE", false, 0.0, 0.0,
                new MountedFlightHudViewModel.CombatGlyph(true, "FIRE", "E", "", true, 15),
                new MountedFlightHudViewModel.CombatGlyph(false, "", "R", "", false, 0));

        assertEquals(5_000L, MountedFlightHudSystem.hudRefreshIntervalMs(ready, ready, 5_000L));
        assertEquals(1_000L, MountedFlightHudSystem.hudRefreshIntervalMs(coolingDown, coolingDown, 5_000L));
        assertEquals(1_000L, MountedFlightHudSystem.hudRefreshIntervalMs(coolingDown, ready, 5_000L));
    }

    @Test
    void hiddenModelClearsAllRenderableValues() {
        MountedFlightHudViewModel model = MountedFlightHudViewModel.hidden();

        assertFalse(model.visible());
        assertEquals(0.0, model.speedRatio(), EPSILON);
        assertEquals(0.0, model.vigourCharges(), EPSILON);
        assertEquals(0.0, model.maxVigourCharges(), EPSILON);
        assertFalse(model.dimmed());
        assertEquals("NONE", model.rechargeMode());
        assertEquals(0.0, model.targetSpeedRatio(), EPSILON);
        assertEquals(0.0, model.pitchDegrees(), EPSILON);
        assertEquals("0\u00B0", model.pitchLabel());
        assertEquals(0.0, model.pipFill(0), EPSILON);
        assertFalse(model.launchChargeVisible());
        assertEquals(0.0, model.launchChargeRatio(), EPSILON);
        assertEquals(0.0, model.launchMinChargeRatio(), EPSILON);
    }

    @Test
    void partialChargesFillCurrentPipFractionally() {
        MountedFlightHudViewModel model = MountedFlightHudViewModel.visible(
                0.5,
                2.25,
                6.0,
                false,
                "FAST_FLIGHT"
        );

        assertEquals(1.0, model.pipFill(0), EPSILON);
        assertEquals(1.0, model.pipFill(1), EPSILON);
        assertEquals(0.25, model.pipFill(2), EPSILON);
        assertEquals(0.0, model.pipFill(3), EPSILON);
        assertEquals("FAST_FLIGHT", model.rechargeMode());
    }

    @Test
    void fullGroundedModelIsDimmed() {
        MountedFlightHudViewModel model = MountedFlightHudViewModel.visible(
                0.0,
                6.0,
                6.0,
                true,
                "GROUNDED"
        );

        assertTrue(model.visible());
        assertTrue(model.dimmed());
        assertEquals(1.0, model.pipFill(5), EPSILON);
    }

    @Test
    void expandedVigourCapacityKeepsTheBonusVisibleInSixPipHud() {
        MountedFlightHudViewModel partial = MountedFlightHudViewModel.visible(
                0.0, 6.0, 6.9, true, "GROUNDED");
        MountedFlightHudViewModel full = MountedFlightHudViewModel.visible(
                0.0, 6.9, 6.9, true, "GROUNDED");

        assertEquals(6.9, partial.maxVigourCharges(), EPSILON);
        assertEquals(6.0, partial.vigourCharges(), EPSILON);
        assertFalse(partial.dimmed(), "six base charges must not appear full when capacity is 6.9");
        assertTrue(partial.pipFill(5) > 0.0 && partial.pipFill(5) < 1.0,
                "the final pip must retain the visible fractional capacity bonus");
        assertTrue(full.dimmed());
        assertEquals(1.0, full.pipFill(5), EPSILON);
    }

    @Test
    void hudModelUsesTunedCapacityForFullState() {
        MountedFlightComponent flight = new MountedFlightComponent("default", 1000L);
        flight.setMode(MountedFlightMode.GROUNDED);
        flight.setVigourCharges(6.0);
        MountedFlightHudViewModel model = MountedFlightHudSystem.buildModel(
                flight,
                new MountedFlightInputComponent(),
                TwMountedFlightConfig.defaultConfig(),
                new MountedFlightProgressionTuning(1.15, 1.0, 1.0, 1.0, 1.0, 1.0),
                1000L
        );

        assertEquals(6.9, model.maxVigourCharges(), EPSILON);
        assertFalse(model.dimmed());
    }

    @Test
    void clampingKeepsInitialSixPipAssetInBounds() {
        MountedFlightHudViewModel high = MountedFlightHudViewModel.visible(
                2.0,
                12.0,
                10.0,
                true,
                "grounded"
        );

        assertEquals(1.0, high.speedRatio(), EPSILON);
        assertEquals(10.0, high.vigourCharges(), EPSILON);
        assertEquals(10.0, high.maxVigourCharges(), EPSILON);
        assertEquals(1.0, high.pipFill(5), EPSILON);
        assertEquals(0.0, high.pipFill(6), EPSILON);
        assertTrue(high.dimmed());
        assertEquals("GROUNDED", high.rechargeMode());

        MountedFlightHudViewModel low = MountedFlightHudViewModel.visible(
                -1.0,
                -2.0,
                -4.0,
                true,
                ""
        );

        assertEquals(0.0, low.speedRatio(), EPSILON);
        assertEquals(0.0, low.vigourCharges(), EPSILON);
        assertEquals(0.0, low.maxVigourCharges(), EPSILON);
        assertEquals(0.0, low.pipFill(0), EPSILON);
        assertFalse(low.dimmed());
        assertEquals("NONE", low.rechargeMode());
    }

    @Test
    void visibleModelFormatsPitchAndClampsTargetSpeedMarker() {
        MountedFlightHudViewModel positive = MountedFlightHudViewModel.visible(
                0.5,
                1.4,
                Math.toRadians(30.4),
                2.25,
                6.0,
                false,
                "FAST_FLIGHT"
        );
        MountedFlightHudViewModel negative = MountedFlightHudViewModel.visible(
                0.5,
                0.25,
                Math.toRadians(-29.6),
                2.25,
                6.0,
                false,
                "FAST_FLIGHT"
        );
        MountedFlightHudViewModel flat = MountedFlightHudViewModel.visible(
                0.5,
                Double.NaN,
                Double.POSITIVE_INFINITY,
                2.25,
                6.0,
                false,
                "FAST_FLIGHT"
        );

        assertEquals(1.0, positive.targetSpeedRatio(), EPSILON);
        assertEquals(30.4, positive.pitchDegrees(), EPSILON);
        assertEquals("+30\u00B0", positive.pitchLabel());
        assertEquals(0.25, negative.targetSpeedRatio(), EPSILON);
        assertEquals("-30\u00B0", negative.pitchLabel());
        assertEquals(0.0, flat.targetSpeedRatio(), EPSILON);
        assertEquals(0.0, flat.pitchDegrees(), EPSILON);
        assertEquals("0\u00B0", flat.pitchLabel());
    }

    @Test
    void visibleModelClampsLaunchChargeValues() {
        MountedFlightHudViewModel model = MountedFlightHudViewModel.visible(
                0.5,
                0.75,
                Math.toRadians(3.0),
                2.25,
                6.0,
                false,
                "FAST_FLIGHT",
                true,
                1.25,
                -0.5
        );

        assertTrue(model.launchChargeVisible());
        assertEquals(1.0, model.launchChargeRatio(), EPSILON);
        assertEquals(0.0, model.launchMinChargeRatio(), EPSILON);
    }

    @Test
    void launchChargeCanBeHiddenWhileHudRemainsVisible() {
        MountedFlightHudViewModel model = MountedFlightHudViewModel.visible(
                0.5,
                0.75,
                0.0,
                2.25,
                6.0,
                false,
                "FAST_FLIGHT",
                false,
                0.6,
                0.2
        );

        assertTrue(model.visible());
        assertFalse(model.launchChargeVisible());
        assertEquals(0.6, model.launchChargeRatio(), EPSILON);
        assertEquals(0.2, model.launchMinChargeRatio(), EPSILON);
    }

    @Test
    void hudModelShowsConfiguredCombatGlyphsWithNativeSlotBindings() {
        MountedFlightComponent flight = new MountedFlightComponent("default", 1_000L);
        TwMountedFlightConfig config = TwMountedFlightConfig.CODEC.decode(BsonDocument.parse("""
                { "CombatAbilities": {
                  "Ability2": {
                    "RootInteraction": "Root_Fire",
                    "Glyph": "FIRE",
                    "GlyphTexturePath": " MyDragon/MountedFlightIcons/Arcane_Fireball.png "
                  },
                  "Ability3": { "RootInteraction": "Root_Breath", "Glyph": "BREATH" }
                } }
                """), new ExtraInfo());

        MountedFlightHudViewModel model = MountedFlightHudSystem.buildModel(
                flight, new MountedFlightInputComponent(), config,
                MountedFlightProgressionTuning.neutral(), 1_000L);

        assertTrue(model.ability2().visible());
        assertEquals("FIRE", model.ability2().glyph());
        assertEquals("MyDragon/MountedFlightIcons/Arcane_Fireball.png", model.ability2().iconTexturePath(),
                "a config-supplied glyph texture must override the built-in FIRE artwork");
        assertEquals("E", model.ability2().bindingLabel());
        assertTrue(model.ability3().visible());
        assertEquals("BREATH", model.ability3().glyph());
        assertEquals("R", model.ability3().bindingLabel());
    }

    @Test
    void hudModelShowsCustomCombatTextureWithoutFallbackGlyphText() {
        MountedFlightComponent flight = new MountedFlightComponent("default", 1_000L);
        TwMountedFlightConfig config = TwMountedFlightConfig.CODEC.decode(BsonDocument.parse("""
                { "CombatAbilities": {
                  "Ability2": {
                    "RootInteraction": "Root_Ice",
                    "GlyphTexturePath": "MyDragon/MountedFlightIcons/Ice_Blast.png"
                  }
                } }
                """), new ExtraInfo());

        MountedFlightHudViewModel model = MountedFlightHudSystem.buildModel(
                flight, new MountedFlightInputComponent(), config,
                MountedFlightProgressionTuning.neutral(), 1_000L);

        assertTrue(model.ability2().visible());
        assertEquals("", model.ability2().glyph());
        assertEquals("MyDragon/MountedFlightIcons/Ice_Blast.png", model.ability2().iconTexturePath());
    }

    @Test
    void combatGlyphsDimAndCountDownIndependentlyByWholeSecond() {
        MountedFlightComponent flight = new MountedFlightComponent("default", 1_000L);
        flight.setNextAbility2CombatAtMs(16_000L);
        flight.setNextAbility3CombatAtMs(4_500L);
        TwMountedFlightConfig config = TwMountedFlightConfig.CODEC.decode(BsonDocument.parse("""
                { "CombatAbilities": {
                  "Ability2": { "RootInteraction": "Root_Fire", "Glyph": "FIRE", "CooldownSeconds": 15 },
                  "Ability3": { "RootInteraction": "Root_Breath", "Glyph": "BREATH", "CooldownSeconds": 15 }
                } }
                """), new ExtraInfo());

        MountedFlightHudViewModel started = MountedFlightHudSystem.buildModel(
                flight, new MountedFlightInputComponent(), config,
                MountedFlightProgressionTuning.neutral(), 1_000L);
        MountedFlightHudViewModel oneSecondLater = MountedFlightHudSystem.buildModel(
                flight, new MountedFlightInputComponent(), config,
                MountedFlightProgressionTuning.neutral(), 2_000L);
        MountedFlightHudViewModel ready = MountedFlightHudSystem.buildModel(
                flight, new MountedFlightInputComponent(), config,
                MountedFlightProgressionTuning.neutral(), 16_000L);

        assertTrue(started.ability2().coolingDown());
        assertEquals("15", started.ability2().cooldownLabel());
        assertTrue(started.ability3().coolingDown());
        assertEquals("4", started.ability3().cooldownLabel());
        assertEquals("14", oneSecondLater.ability2().cooldownLabel());
        assertFalse(ready.ability2().coolingDown());
        assertEquals("", ready.ability2().cooldownLabel());
    }

    @Test
    void hudModelHidesMissingCombatGlyphAndHiddenHudClearsGlyphState() {
        MountedFlightComponent flight = new MountedFlightComponent("default", 1_000L);
        TwMountedFlightConfig config = TwMountedFlightConfig.CODEC.decode(BsonDocument.parse("""
                { "CombatAbilities": {
                  "Ability2": { "RootInteraction": "Root_Fire", "Glyph": "FIRE" }
                } }
                """), new ExtraInfo());

        MountedFlightHudViewModel visible = MountedFlightHudSystem.buildModel(
                flight, new MountedFlightInputComponent(), config,
                MountedFlightProgressionTuning.neutral(), 1_000L);
        MountedFlightHudViewModel hidden = MountedFlightHudViewModel.hidden();

        assertTrue(visible.ability2().visible());
        assertFalse(visible.ability3().visible());
        assertEquals("", visible.ability3().glyph());
        assertFalse(hidden.ability2().visible());
        assertEquals("", hidden.ability2().glyph());
        assertFalse(hidden.ability3().visible());
        assertEquals("", hidden.ability3().glyph());
    }
}
