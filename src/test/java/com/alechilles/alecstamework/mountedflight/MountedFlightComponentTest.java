package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.MountedFlightCombatAbilitySlot;
import com.hypixel.hytale.codec.ExtraInfo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountedFlightComponentTest {
    private static final double EPSILON = 0.00001;

    @Test
    void clonePreservesVigourResourceState() {
        MountedFlightComponent component = new MountedFlightComponent("default", 1000L);
        component.setVigourCharges(3.25);
        component.setLastVigourUpdateAtMs(-2500L);
        component.setVigourRechargeBlockedUntilMs(-1750L);
        component.setVigourRechargeMode("fast_flight");

        MountedFlightComponent clone = component.clone();

        assertEquals(3.25, clone.getVigourCharges(), EPSILON);
        assertEquals(-2500L, clone.getLastVigourUpdateAtMs());
        assertEquals(-1750L, clone.getVigourRechargeBlockedUntilMs());
        assertEquals("FAST_FLIGHT", clone.getVigourRechargeMode());
    }

    @Test
    void clonePreservesFlightXpTrackerState() {
        MountedFlightComponent component = new MountedFlightComponent("default", 1000L);
        component.setFlightXpQualifiedSeconds(12.5d);
        component.setFlightXpWindowAwardedXp(3.75d);
        component.setFlightXpWindowStartedAtMs(2000L);
        component.setFlightXpLastSampleAtMs(2500L);

        MountedFlightComponent clone = component.clone();

        assertEquals(12.5d, clone.getFlightXpQualifiedSeconds(), EPSILON);
        assertEquals(3.75d, clone.getFlightXpWindowAwardedXp(), EPSILON);
        assertEquals(2000L, clone.getFlightXpWindowStartedAtMs());
        assertEquals(2500L, clone.getFlightXpLastSampleAtMs());
    }

    @Test
    void codecRoundTripPreservesFlightXpTrackerState() {
        MountedFlightComponent component = new MountedFlightComponent("default", 1000L);
        component.setFlightXpQualifiedSeconds(12.5d);
        component.setFlightXpWindowAwardedXp(3.75d);
        component.setFlightXpWindowStartedAtMs(2000L);
        component.setFlightXpLastSampleAtMs(2500L);

        MountedFlightComponent decoded = MountedFlightComponent.CODEC.decode(
                MountedFlightComponent.CODEC.encode(component, new ExtraInfo()), new ExtraInfo());

        assertEquals(12.5d, decoded.getFlightXpQualifiedSeconds(), EPSILON);
        assertEquals(3.75d, decoded.getFlightXpWindowAwardedXp(), EPSILON);
        assertEquals(2000L, decoded.getFlightXpWindowStartedAtMs());
        assertEquals(2500L, decoded.getFlightXpLastSampleAtMs());
    }

    @Test
    void maneuverLoadsAreFiniteAndClone() {
        MountedFlightComponent component = new MountedFlightComponent("default", 1000L);
        component.setDiveLoad(0.75);
        component.setClimbLoad(Double.NaN);
        component.setNextLaunchAtMs(1500L);

        MountedFlightComponent clone = component.clone();

        assertEquals(0.75, clone.getDiveLoad(), EPSILON);
        assertEquals(0.0, clone.getClimbLoad(), EPSILON);
        assertEquals(1500L, clone.getNextLaunchAtMs());
    }

    @Test
    void hudTelemetryIsFiniteClampedAndCloned() {
        MountedFlightComponent component = new MountedFlightComponent("default", 1000L);
        component.setHudPitchRadians(Math.toRadians(30.0));
        component.setHudTargetSpeedRatio(1.5);

        MountedFlightComponent clone = component.clone();

        assertEquals(Math.toRadians(30.0), clone.getHudPitchRadians(), EPSILON);
        assertEquals(1.0, clone.getHudTargetSpeedRatio(), EPSILON);

        component.setHudPitchRadians(Double.NaN);
        component.setHudTargetSpeedRatio(Double.NEGATIVE_INFINITY);

        assertEquals(0.0, component.getHudPitchRadians(), EPSILON);
        assertEquals(0.0, component.getHudTargetSpeedRatio(), EPSILON);
    }

    @Test
    void cloneAndClearPreserveLaunchAudioStateContract() {
        MountedFlightComponent component = new MountedFlightComponent("default", 1000L);
        component.setNextLaunchChargeAudioAtMs(-250L);
        component.setLaunchFullChargeAudioPlayed(true);

        MountedFlightComponent clone = component.clone();

        assertEquals(-250L, clone.getNextLaunchChargeAudioAtMs());
        assertTrue(clone.isLaunchFullChargeAudioPlayed());

        clone.clearLaunchAudioState();
        assertEquals(0L, clone.getNextLaunchChargeAudioAtMs());
        assertFalse(clone.isLaunchFullChargeAudioPlayed());
    }

    @Test
    void clonePreservesInventoryGuardState() {
        MountedFlightComponent component = new MountedFlightComponent("default", 1000L);
        component.setLockedHotbarSlot(3);
        component.setPreviousUtilitySlot(0);

        MountedFlightComponent clone = component.clone();

        assertEquals(3, clone.getLockedHotbarSlot());
        assertEquals(0, clone.getPreviousUtilitySlot());
    }

    @Test
    void combatCooldownsAreIndependentPerSlotAndPersistThroughClone() {
        MountedFlightComponent component = new MountedFlightComponent("default", 1000L);

        assertTrue(component.tryStartCombatAbilityCooldown(
                MountedFlightCombatAbilitySlot.ABILITY_2, 1_000L, 15.0));
        assertFalse(component.tryStartCombatAbilityCooldown(
                MountedFlightCombatAbilitySlot.ABILITY_2, 15_999L, 15.0));
        assertTrue(component.tryStartCombatAbilityCooldown(
                MountedFlightCombatAbilitySlot.ABILITY_3, 15_999L, 15.0));

        MountedFlightComponent clone = component.clone();
        assertFalse(clone.tryStartCombatAbilityCooldown(
                MountedFlightCombatAbilitySlot.ABILITY_2, 15_999L, 15.0));
        assertTrue(clone.tryStartCombatAbilityCooldown(
                MountedFlightCombatAbilitySlot.ABILITY_2, 16_000L, 15.0));
    }
}
