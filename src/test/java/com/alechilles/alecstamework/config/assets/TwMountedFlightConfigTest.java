package com.alechilles.alecstamework.config.assets;

import com.hypixel.hytale.codec.ExtraInfo;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TwMountedFlightConfigTest {

    @Test
    void codecDecodesCombatAbilitiesAndIgnoresUnknownSlots() {
        TwMountedFlightConfig config = TwMountedFlightConfig.CODEC.decode(
                BsonDocument.parse("""
                        {
                          "CombatAbilities": {
                            "Ability2": {
                              "RootInteraction": "Root_NPC_NordicDrake_Avatar_Fire_Ball",
                              "Glyph": "FIRE"
                            },
                            "Ability3": {
                              "RootInteraction": "Root_NPC_NordicDrake_Avatar_Flying_Flame_Breath",
                              "Glyph": "BREATH"
                            },
                            "Unknown": {
                              "RootInteraction": "Ignored",
                              "Glyph": "IGNORED"
                            }
                          }
                        }
                        """),
                new ExtraInfo()
        );

        assertEquals("Root_NPC_NordicDrake_Avatar_Fire_Ball",
                config.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_2).getRootInteraction());
        assertEquals("FIRE", config.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_2).getGlyph());
        assertEquals("Root_NPC_NordicDrake_Avatar_Flying_Flame_Breath",
                config.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_3).getRootInteraction());
        assertEquals("BREATH", config.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_3).getGlyph());
        assertNull(config.getCombatAbility(null));
        assertEquals(3, config.getCombatAbilities().size());
        assertThrows(UnsupportedOperationException.class,
                () -> config.getCombatAbilities().put("Ability2", null));
    }

    @Test
    void combatAbilityCodecRoundTripPreservesKnownSlots() {
        TwMountedFlightConfig decoded = combatAbilityConfig("""
                {
                  "CombatAbilities": {
                    "Ability2": {
                      "RootInteraction": "Root_NPC_NordicDrake_Avatar_Fire_Ball",
                      "Glyph": "FIRE"
                    },
                    "Ability3": {
                      "RootInteraction": "Root_NPC_NordicDrake_Avatar_Flying_Flame_Breath",
                      "Glyph": "BREATH"
                    }
                  }
                }
                """);

        TwMountedFlightConfig roundTripped = TwMountedFlightConfig.CODEC.decode(
                TwMountedFlightConfig.CODEC.encode(decoded, new ExtraInfo()),
                new ExtraInfo()
        );

        assertEquals("Root_NPC_NordicDrake_Avatar_Fire_Ball",
                roundTripped.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_2).getRootInteraction());
        assertEquals("FIRE", roundTripped.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_2).getGlyph());
        assertEquals("Root_NPC_NordicDrake_Avatar_Flying_Flame_Breath",
                roundTripped.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_3).getRootInteraction());
        assertEquals("BREATH", roundTripped.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_3).getGlyph());
    }

    @Test
    void combatAbilityMapInheritanceCopiesOmittedMapAndReplacesExplicitMap() throws Exception {
        TwMountedFlightConfig parent = combatAbilityConfig("""
                {
                  "CombatAbilities": {
                    "Ability2": { "RootInteraction": "ParentFire", "Glyph": "FIRE" },
                    "Ability3": { "RootInteraction": "ParentBreath", "Glyph": "BREATH" }
                  }
                }
                """);
        TwMountedFlightConfig omitted = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig explicit = combatAbilityConfig("""
                {
                  "CombatAbilities": {
                    "Ability2": { "RootInteraction": "ChildFire", "Glyph": "FIRE" }
                  }
                }
                """);
        TwMountedFlightConfig empty = combatAbilityConfig("{ \"CombatAbilities\": {} }");

        omitted.inheritMissingTopLevelFrom(parent, Set.of());
        explicit.inheritMissingTopLevelFrom(parent, Set.of("CombatAbilities"));
        empty.inheritMissingTopLevelFrom(parent, Set.of("CombatAbilities"));

        assertEquals("ParentFire", omitted.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_2).getRootInteraction());
        assertEquals("ParentBreath", omitted.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_3).getRootInteraction());
        assertEquals("ChildFire", explicit.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_2).getRootInteraction());
        assertNull(explicit.getCombatAbility(MountedFlightCombatAbilitySlot.ABILITY_3));
        assertTrue(empty.getCombatAbilities().isEmpty());
    }

    private static TwMountedFlightConfig combatAbilityConfig(String json) {
        return TwMountedFlightConfig.CODEC.decode(BsonDocument.parse(json), new ExtraInfo());
    }

    @Test
    void omittedTopLevelSectionsInheritFromParent() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "movement", "maxForwardSpeed", 22.0);
        setNestedField(parent, "movement", "groundedMoveSpeed", 9.5);
        setNestedField(parent, "jump", "upwardImpulse", 9.0);
        setNestedField(parent, "vfx", "launchChargeEarlyIntervalMs", 725.0);
        setNestedField(parent, "audio", "launchChargeEarlyIntervalMs", 710.0);

        child.inheritMissingTopLevelFrom(parent, Set.of());

        assertEquals(22.0, child.getMovement().getMaxForwardSpeed(), 0.00001);
        assertEquals(9.5, child.getMovement().getGroundedMoveSpeed(), 0.00001);
        assertEquals(9.0, child.getJump().getUpwardImpulse(), 0.00001);
        assertEquals(725L, child.getVfx().getLaunchChargeEarlyIntervalMs());
        assertEquals(710L, child.getAudio().getLaunchChargeEarlyIntervalMs());
    }

    @Test
    void explicitAudioSectionInheritsMissingNestedKeys() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "audio", "launchChargeEarlyIntervalMs", 800.0);
        setNestedField(parent, "audio", "launchReleaseFullSoundEvent", "ParentFull");
        setNestedField(parent, "audio", "forwardBoostSoundEvent", "ParentBoostSound");
        setNestedField(child, "audio", "launchChargeEarlyIntervalMs", 300.0);
        setNestedField(child, "audio", "launchReleaseFullSoundEvent", "ChildFull");

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Audio"),
                Map.of("Audio", Set.of("LaunchChargeEarlyIntervalMs"))
        );

        assertEquals(300L, child.getAudio().getLaunchChargeEarlyIntervalMs());
        assertEquals("ParentFull", child.getAudio().getLaunchReleaseFullSoundEvent());
        assertEquals("ParentBoostSound", child.getAudio().getForwardBoostSoundEvent());
    }

    @Test
    void explicitBlankAudioCueDisablesOnlyThatCue() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(child, "audio", "launchReadySoundEvent", "");

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Audio"),
                Map.of("Audio", Set.of("LaunchReadySoundEvent"))
        );

        assertEquals("", child.getAudio().getLaunchReadySoundEvent());
        assertEquals(MountedFlightAudioSettings.DEFAULT_CANCEL_SOUND,
                child.getAudio().getLaunchCancelSoundEvent());
    }

    @Test
    void explicitVfxSectionInheritsMissingNestedKeys() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "vfx", "launchChargeEarlyIntervalMs", 800.0);
        setNestedField(parent, "vfx", "launchReleaseFullParticleSystem", "ParentFull");
        setNestedField(parent, "vfx", "forwardBoostParticleSystem", "ParentForwardBoost");
        setNestedField(parent, "vfx", "forwardBoostScale", 4.0);
        setNestedField(child, "vfx", "launchChargeEarlyIntervalMs", 300.0);
        setNestedField(child, "vfx", "launchReleaseFullParticleSystem", "ChildFull");

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Vfx"),
                Map.of("Vfx", Set.of("LaunchChargeEarlyIntervalMs"))
        );

        assertEquals(300L, child.getVfx().getLaunchChargeEarlyIntervalMs());
        assertEquals("ParentFull", child.getVfx().getLaunchReleaseFullParticleSystem());
        assertEquals("ParentForwardBoost", child.getVfx().getForwardBoostParticleSystem());
        assertEquals(4.0, child.getVfx().getForwardBoostScale(), 0.00001);
    }

    @Test
    void boostVfxScaleDefaultsToExistingSpeciesLaunchScale() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        setNestedField(config, "vfx", "launchReleaseMidScale", 6.0);

        assertEquals(6.0, config.getVfx().getForwardBoostScale(), 0.00001);
        assertEquals(6.0, config.getVfx().getUpwardBoostScale(), 0.00001);

        setNestedField(config, "vfx", "forwardBoostScale", 4.5);
        assertEquals(4.5, config.getVfx().getForwardBoostScale(), 0.00001);
        assertEquals(6.0, config.getVfx().getUpwardBoostScale(), 0.00001);
    }

    @Test
    void invalidVfxTimingScaleAndThresholdValuesClampSafely() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        setNestedField(config, "vfx", "launchChargeEarlyIntervalMs", 100.0);
        setNestedField(config, "vfx", "launchChargeFullIntervalMs", 900.0);
        setNestedField(config, "vfx", "launchChargeMinScale", -1.0);
        setNestedField(config, "vfx", "upwardBoostScale", -1.0);
        setNestedField(config, "vfx", "launchReleaseMidThreshold", 0.9);
        setNestedField(config, "vfx", "launchReleaseFullThreshold", 0.2);

        assertEquals(100L, config.getVfx().getLaunchChargeEarlyIntervalMs());
        assertEquals(100L, config.getVfx().getLaunchChargeFullIntervalMs());
        assertEquals(0.65, config.getVfx().getLaunchChargeMinScale(), 0.00001);
        assertEquals(1.0, config.getVfx().getUpwardBoostScale(), 0.00001);
        assertEquals(0.9, config.getVfx().getLaunchReleaseMidThreshold(), 0.00001);
        assertEquals(0.9, config.getVfx().getLaunchReleaseFullThreshold(), 0.00001);
    }

    @Test
    void explicitNestedMovementSectionOnlyKeepsExplicitKeys() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "movement", "groundedMoveSpeed", 9.5);
        setNestedField(child, "movement", "groundedMoveSpeed", 6.0);
        setNestedField(parent, "movement", "maxForwardSpeed", 20.0);
        setNestedField(parent, "movement", "maxGlideSpeed", 23.0);
        setNestedField(parent, "movement", "neutralGlideSpeed", 9.0);
        setNestedField(parent, "movement", "neutralGlideAcceleration", 7.0);
        setNestedField(parent, "movement", "neutralGlideDeceleration", 3.0);
        setNestedField(parent, "movement", "glideStartKickSpeed", 2.5);
        setNestedField(parent, "movement", "stallSpeedThreshold", 11.0);
        setNestedField(parent, "movement", "stallSinkSpeed", 6.0);
        setNestedField(child, "movement", "maxForwardSpeed", 12.0);
        setNestedField(child, "movement", "maxGlideSpeed", 13.0);
        setNestedField(child, "movement", "neutralGlideSpeed", 4.0);
        setNestedField(child, "movement", "neutralGlideAcceleration", 2.0);
        setNestedField(child, "movement", "neutralGlideDeceleration", 1.0);
        setNestedField(child, "movement", "glideStartKickSpeed", 0.5);
        setNestedField(child, "movement", "stallSpeedThreshold", 5.0);
        setNestedField(child, "movement", "stallSinkSpeed", 4.0);

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Movement"),
                Map.of("Movement", Set.of("MaxForwardSpeed"))
        );

        assertEquals(9.5, child.getMovement().getGroundedMoveSpeed(), 0.00001);
        assertEquals(12.0, child.getMovement().getMaxForwardSpeed(), 0.00001);
        assertEquals(23.0, child.getMovement().getMaxGlideSpeed(), 0.00001);
        assertEquals(9.0, child.getMovement().getNeutralGlideSpeed(), 0.00001);
        assertEquals(7.0, child.getMovement().getNeutralGlideAcceleration(), 0.00001);
        assertEquals(3.0, child.getMovement().getNeutralGlideDeceleration(), 0.00001);
        assertEquals(2.5, child.getMovement().getGlideStartKickSpeed(), 0.00001);
        assertEquals(11.0, child.getMovement().getStallSpeedThreshold(), 0.00001);
        assertEquals(6.0, child.getMovement().getStallSinkSpeed(), 0.00001);
    }

    @Test
    void explicitNestedModelSectionInheritsApplyModelWhenMissing() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "model", "applyModel", true);
        setNestedField(parent, "model", "modelId", "ParentDragon");
        setNestedField(child, "model", "modelId", "ChildDragon");

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Model"),
                Map.of("Model", Set.of("ModelId"))
        );

        assertTrue(child.getModel().isApplyModel());
        assertEquals("ChildDragon", child.getModel().getModelId());
    }

    @Test
    void explicitInputSectionInheritsMissingDeadzone() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "input", "intentTimeoutMs", 900.0);
        setNestedField(parent, "input", "forwardDeadzone", 0.4);
        setNestedField(child, "input", "intentTimeoutMs", 300.0);
        setNestedField(child, "input", "forwardDeadzone", 0.05);

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Input"),
                Map.of("Input", Set.of("IntentTimeoutMs"))
        );

        assertEquals(300L, child.getInput().getIntentTimeoutMs());
        assertEquals(0.4, child.getInput().getForwardDeadzone(), 0.00001);
    }

    @Test
    void explicitDebugSectionInheritsMissingBoolean() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "debug", "logControllerTicks", true);
        setNestedField(child, "debug", "logControllerTicks", false);

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Debug"),
                Map.of("Debug", Set.of())
        );

        assertTrue(child.getDebug().isLogControllerTicks());
    }

    @Test
    void explicitBoostSectionInheritsMissingDuration() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "boost", "forwardImpulse", 11.0);
        setNestedField(parent, "boost", "cooldownSeconds", 2.0);
        setNestedField(parent, "boost", "durationSeconds", 0.8);
        setNestedField(parent, "boost", "directional", false);
        setNestedField(parent, "boost", "upwardPitchLiftMultiplier", 0.25);
        setNestedField(parent, "boost", "upwardPitchLiftCap", 1.5);
        setNestedField(child, "boost", "forwardImpulse", 5.0);
        setNestedField(child, "boost", "cooldownSeconds", 0.5);
        setNestedField(child, "boost", "durationSeconds", 0.2);
        setNestedField(child, "boost", "directional", true);
        setNestedField(child, "boost", "upwardPitchLiftMultiplier", 0.5);
        setNestedField(child, "boost", "upwardPitchLiftCap", 2.5);

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Boost"),
                Map.of("Boost", Set.of("ForwardImpulse"))
        );

        assertEquals(5.0, child.getBoost().getForwardImpulse(), 0.00001);
        assertEquals(2.0, child.getBoost().getCooldownSeconds(), 0.00001);
        assertEquals(0.8, child.getBoost().getDurationSeconds(), 0.00001);
        assertFalse(child.getBoost().isDirectional());
        assertEquals(0.25, child.getBoost().getUpwardPitchLiftMultiplier(), 0.00001);
        assertEquals(1.5, child.getBoost().getUpwardPitchLiftCap(), 0.00001);
    }

    @Test
    void explicitCurveAndLaunchSectionsInheritMissingNestedKeys() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "curve", "diveLoadRampSeconds", 2.4);
        setNestedField(parent, "curve", "climbPitchExponent", 1.8);
        setNestedField(child, "curve", "diveLoadRampSeconds", 0.9);
        setNestedField(child, "curve", "climbPitchExponent", 1.1);
        setNestedField(parent, "launch", "maxUpImpulse", 22.0);
        setNestedField(parent, "launch", "partialChargeCost", 0.5);
        setNestedField(child, "launch", "maxUpImpulse", 12.0);
        setNestedField(child, "launch", "partialChargeCost", 3.0);

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Curve", "Launch"),
                Map.of(
                        "Curve", Set.of("DiveLoadRampSeconds"),
                        "Launch", Set.of("MaxUpImpulse")
                )
        );

        assertEquals(0.9, child.getCurve().getDiveLoadRampSeconds(), 0.00001);
        assertEquals(1.8, child.getCurve().getClimbPitchExponent(), 0.00001);
        assertEquals(12.0, child.getLaunch().getMaxUpImpulse(), 0.00001);
        assertEquals(0.5, child.getLaunch().getPartialChargeCost(), 0.00001);
    }

    @Test
    void explicitVigourSectionInheritsMissingNestedKeys() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "vigour", "maxCharges", 8.0);
        setNestedField(parent, "vigour", "fastFlightRechargeSecondsPerCharge", 10.0);
        setNestedField(parent, "vigour", "hudEnabled", false);
        setNestedField(child, "vigour", "maxCharges", 4.0);
        setNestedField(child, "vigour", "fastFlightRechargeSecondsPerCharge", 3.0);
        setNestedField(child, "vigour", "hudEnabled", true);

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Vigour"),
                Map.of("Vigour", Set.of("MaxCharges"))
        );

        assertEquals(4.0, child.getVigour().getMaxCharges(), 0.00001);
        assertEquals(10.0, child.getVigour().getFastFlightRechargeSecondsPerCharge(), 0.00001);
        assertFalse(child.getVigour().isHudEnabled());
    }

    @Test
    void explicitMovementSectionInheritsMissingGlideSinkKeys() throws Exception {
        TwMountedFlightConfig parent = TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig child = TwMountedFlightConfig.defaultConfig();
        setNestedField(parent, "movement", "glideSinkSpeed", 1.4);
        setNestedField(parent, "movement", "glideSinkAcceleration", 3.0);
        setNestedField(child, "movement", "glideSinkSpeed", 0.2);
        setNestedField(child, "movement", "glideSinkAcceleration", 0.3);

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Movement"),
                Map.of("Movement", Set.of("GlideSinkSpeed"))
        );

        assertEquals(0.2, child.getMovement().getGlideSinkSpeed(), 0.00001);
        assertEquals(3.0, child.getMovement().getGlideSinkAcceleration(), 0.00001);
    }

    private static void setNestedField(Object target, String nestedFieldName, String fieldName, Object value)
            throws Exception {
        Field nestedField = target.getClass().getDeclaredField(nestedFieldName);
        nestedField.setAccessible(true);
        Object nested = nestedField.get(target);
        Field field = nested.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(nested, value);
    }
}
