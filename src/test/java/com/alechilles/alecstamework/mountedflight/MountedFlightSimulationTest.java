package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.activity.ActivityRuntime;
import com.alechilles.alecstamework.api.ActivityIds;
import com.alechilles.alecstamework.api.ActivityView;
import com.alechilles.alecstamework.api.MountedFlightActivityView;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.alechilles.alecstamework.api.CompanionXpSource;
import com.alechilles.alecstamework.config.managed.ManagedActivityConfigRegistry;
import com.alechilles.alecstamework.config.population.PopulationGroupConfigRegistry;
import com.hypixel.hytale.component.Ref;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountedFlightSimulationTest {
    private static final double EPSILON = 0.00001;
    private static final UUID PLAYER = UUID.fromString(
            "10000000-0000-0000-0000-000000000701");

    @AfterEach
    void clearActivityRuntime() {
        ActivityRuntime.clear();
    }

    @Test
    void acceptedControllerActionsPublishOneActivityEach() {
        List<ActivityView> activities = new ArrayList<>();
        ActivityRuntime.install(
                activities::add,
                new ManagedActivityConfigRegistry(
                        new PopulationGroupConfigRegistry()));

        MountedFlightTickEffects.publishAcceptedActions(
                activityOutput(true, true, true, true),
                PLAYER,
                "NordicDrakeFlight");

        assertEquals(List.of(
                        ActivityIds.FLIGHT_LAUNCH,
                        ActivityIds.FLIGHT_FLAP,
                        ActivityIds.FLIGHT_BOOST,
                        ActivityIds.FLIGHT_AIRBRAKE),
                activities.stream()
                        .map(activity -> activity.header().actionId())
                        .toList());
        for (ActivityView activity : activities) {
            MountedFlightActivityView flightActivity =
                    (MountedFlightActivityView) activity;
            assertEquals(PLAYER, flightActivity.playerId());
            assertEquals("NordicDrakeFlight",
                    flightActivity.flightConfigId());
        }
    }

    @Test
    void rejectedControllerOutputsPublishNothing() {
        List<ActivityView> activities = new ArrayList<>();
        ActivityRuntime.install(
                activities::add,
                new ManagedActivityConfigRegistry(
                        new PopulationGroupConfigRegistry()));

        MountedFlightTickEffects.publishAcceptedActions(
                activityOutput(false, false, false, false),
                PLAYER,
                "NordicDrakeFlight");

        assertTrue(activities.isEmpty());
    }

    @Test
    void authorizeVigourPrefersFlapWhenSameTickBoostWouldExceedCharges() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        MountedFlightComponent flight = new MountedFlightComponent("default", 1000L);
        flight.setVigourCharges(config.getVigour().getUpwardFlapCost());
        flight.setLastVigourUpdateAtMs(1000L);
        flight.setNextJumpAtMs(0L);
        flight.setNextBoostAtMs(0L);

        MountedFlightController.Input authorized = authorizeVigour(
                input(true, true, false),
                flight,
                config,
                1000L
        );

        assertTrue(authorized.flapAllowed());
        assertFalse(authorized.boostAllowed(),
                "same-tick boost must be blocked when flap consumes the only available charge");
    }

    @Test
    void authorizeVigourDoesNotReserveCooldownBlockedFlapCostAgainstBoost() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        MountedFlightComponent flight = new MountedFlightComponent("default", 1000L);
        flight.setVigourCharges(config.getVigour().getForwardBoostCost());
        flight.setLastVigourUpdateAtMs(1000L);
        flight.setNextJumpAtMs(2000L);
        flight.setNextBoostAtMs(0L);

        MountedFlightController.Input authorized = authorizeVigour(
                input(true, true, false),
                flight,
                config,
                1000L
        );

        assertTrue(authorized.boostAllowed(),
                "holding jump during flap cooldown must not reserve charge away from an eligible boost");
    }

    @Test
    void authorizeVigourDoesNotReserveUnaffordableFlapCostAgainstBoost() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        setNestedField(config, "vigour", "upwardFlapCost", 2.0);
        setNestedField(config, "vigour", "forwardBoostCost", 1.0);
        MountedFlightComponent flight = new MountedFlightComponent("default", 1000L);
        flight.setVigourCharges(1.0);
        flight.setLastVigourUpdateAtMs(1000L);
        flight.setNextJumpAtMs(0L);
        flight.setNextBoostAtMs(0L);

        MountedFlightController.Input authorized = authorizeVigour(
                input(true, true, false),
                flight,
                config,
                1000L
        );

        assertFalse(authorized.flapAllowed());
        assertTrue(authorized.boostAllowed(),
                "an unaffordable same-tick flap must not block an otherwise affordable boost");
    }

    @Test
    void disabledVigourSpendLeavesFreeResourceStateAtNoneMode() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        setNestedField(config, "vigour", "enabled", false);
        MountedFlightComponent flight = new MountedFlightComponent("default", 1000L);
        flight.setVigourCharges(config.getVigour().getMaxCharges());
        flight.setLastVigourUpdateAtMs(1000L);
        flight.setVigourRechargeBlockedUntilMs(0L);
        flight.setVigourRechargeMode(MountedFlightVigourService.RechargeMode.NONE.name());

        spendAppliedVigour(flight, config, output(true, true), 1000L);

        assertEquals(config.getVigour().getMaxCharges(), flight.getVigourCharges(), EPSILON);
        assertEquals(0L, flight.getVigourRechargeBlockedUntilMs());
        assertEquals(MountedFlightVigourService.RechargeMode.NONE.name(), flight.getVigourRechargeMode());
    }

    @Test
    void launchIsBlockedWhenVigourCannotPayCost() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        MountedFlightComponent flight = new MountedFlightComponent("default", 1000L);
        flight.setVigourCharges(0.0);
        flight.setLastVigourUpdateAtMs(1000L);
        MountedFlightController.Input input = new MountedFlightController.Input(
                0.0,
                0.0,
                0.0,
                false,
                false,
                false,
                false,
                true,
                0.0,
                0.0,
                true,
                true,
                true,
                3000L
        );

        MountedFlightController.Input authorized = authorizeVigour(input, flight, config, 2000L);

        assertFalse(authorized.launchAllowed());
    }

    @Test
    void boostCostMultiplierChangesOnlyForwardBoostSpend() throws Exception {
        TwMountedFlightConfig config = TwMountedFlightConfig.defaultConfig();
        MountedFlightProgressionTuning tuning = new MountedFlightProgressionTuning(1.0, 1.0, 0.88, 1.0, 1.0, 1.0);
        MountedFlightComponent flight = new MountedFlightComponent("default", 1000L);
        flight.setVigourCharges(config.getVigour().getMaxCharges());

        spendAppliedVigour(flight, config, tuning, output(true, true), 1000L);

        assertEquals(config.getVigour().getMaxCharges()
                        - config.getVigour().getUpwardFlapCost()
                        - config.getVigour().getForwardBoostCost() * 0.88,
                flight.getVigourCharges(), EPSILON);
    }

    @Test
    void flightXpSourceRequiresCurrentSessionWorldAndValidParkedSource() {
        MountedFlightMountSessionComponent validSession = new MountedFlightMountSessionComponent(
                "00000000-0000-0000-0000-000000000001", "world-a", "default", 1000L);
        validSession.setPhase(MountedFlightMountPhase.ACTIVE);
        MountedFlightSourceComponent validSource = new MountedFlightSourceComponent("player-uuid", "Original_Role", 4);
        validSource.setPhase(MountedFlightMountPhase.ACTIVE);

        assertTrue(MountedFlightTickEffects.hasValidFlightXpSource(
                validSession, validSource, "player-uuid", "world-a", true));
        assertFalse(MountedFlightTickEffects.hasValidFlightXpSource(
                null, validSource, "player-uuid", "world-a", true));
        assertFalse(MountedFlightTickEffects.hasValidFlightXpSource(
                validSession, validSource, "player-uuid", "world-b", true));
        assertFalse(MountedFlightTickEffects.hasValidFlightXpSource(
                validSession, validSource, "other-player", "world-a", true));
        assertFalse(MountedFlightTickEffects.hasValidFlightXpSource(
                validSession, validSource, "player-uuid", "world-a", false));
    }

    @Test
    void flightXpRejectsStaleOrRestoringSessionRelationships() {
        MountedFlightMountSessionComponent session = new MountedFlightMountSessionComponent(
                "00000000-0000-0000-0000-000000000001", "world-a", "default", 1000L);
        session.setPhase(MountedFlightMountPhase.ACTIVE);
        MountedFlightSourceComponent source = new MountedFlightSourceComponent("player-uuid", "Original_Role", 4);
        source.setPhase(MountedFlightMountPhase.ACTIVE);

        session.setRuntimeEpoch("stale-runtime");
        assertFalse(MountedFlightTickEffects.hasValidFlightXpSource(
                session, source, "player-uuid", "world-a", true));

        session.setRuntimeEpoch(MountedFlightRuntimeEpoch.current());
        source.setRuntimeEpoch("stale-runtime");
        assertFalse(MountedFlightTickEffects.hasValidFlightXpSource(
                session, source, "player-uuid", "world-a", true));

        source.setRuntimeEpoch(MountedFlightRuntimeEpoch.current());
        source.setPhase(MountedFlightMountPhase.RESTORING);
        assertFalse(MountedFlightTickEffects.hasValidFlightXpSource(
                session, source, "player-uuid", "world-a", true));
    }

    @Test
    void flightXpAwardUsesParkedSourceAndOriginalRoleBucket() {
        Ref<com.hypixel.hytale.server.core.universe.world.storage.EntityStore> sourceRef = new Ref<>(null);
        MountedFlightMountSessionComponent session = new MountedFlightMountSessionComponent(
                "00000000-0000-0000-0000-000000000001", "world-a", "default", 1000L);
        session.setPhase(MountedFlightMountPhase.ACTIVE);
        MountedFlightSourceComponent source = new MountedFlightSourceComponent("player-uuid", "Original_Role", 4);
        source.setPhase(MountedFlightMountPhase.ACTIVE);
        MountedFlightTickEffects.FlightXpSourceResolution resolved =
                MountedFlightTickEffects.resolveValidatedFlightXpSource(
                        session, sourceRef, source, "player-uuid", "world-a");
        AtomicReference<Ref<com.hypixel.hytale.server.core.universe.world.storage.EntityStore>> awardedRef =
                new AtomicReference<>();
        AtomicReference<String> awardedRole = new AtomicReference<>();
        AtomicReference<CompanionXpSource> awardedSource = new AtomicReference<>();

        MountedFlightTickEffects.awardQualifiedFlightXp(
                resolved.recipient(),
                resolved.originalRoleId(),
                2.5d,
                (recipient, roleId, xpSource, amount) -> {
                    awardedRef.set(recipient);
                    awardedRole.set(roleId);
                    awardedSource.set(xpSource);
                }
        );

        assertEquals(sourceRef, resolved.recipient());
        assertEquals(sourceRef, awardedRef.get());
        assertEquals("Original_Role", awardedRole.get());
        assertEquals(CompanionXpSource.MOUNTED_FLIGHT, awardedSource.get());
    }

    @Test
    void flightXpQualificationRequiresAppliedFastFlightAndValidSource() {
        MountedFlightController.Output fastOutput = output(false, true);
        MountedFlightController.Output slowOutput = new MountedFlightController.Output(
                MountedFlightMode.FORWARD_FLIGHT, 0.0, 0.0, 0.0, 0L, 0L,
                true, false, false, false, false, 0.0, 0.0);

        assertTrue(MountedFlightTickEffects.qualifiesForFlightXp(fastOutput, true));
        assertFalse(MountedFlightTickEffects.qualifiesForFlightXp(slowOutput, true));
        assertFalse(MountedFlightTickEffects.qualifiesForFlightXp(fastOutput, false));
    }

    private static MountedFlightController.Input authorizeVigour(MountedFlightController.Input input,
                                                               MountedFlightComponent flight,
                                                               TwMountedFlightConfig config,
                                                               long now) throws Exception {
        Method method = MountedFlightSimulation.class.getDeclaredMethod(
                "authorizeVigour",
                MountedFlightController.Input.class,
                MountedFlightComponent.class,
                TwMountedFlightConfig.class,
                MountedFlightProgressionTuning.class,
                long.class
        );
        method.setAccessible(true);
        return (MountedFlightController.Input) method.invoke(
                null, input, flight, config, MountedFlightProgressionTuning.neutral(), now);
    }

    private static void spendAppliedVigour(MountedFlightComponent flight,
                                           TwMountedFlightConfig config,
                                           MountedFlightController.Output output,
                                           long now) throws Exception {
        spendAppliedVigour(flight, config, MountedFlightProgressionTuning.neutral(), output, now);
    }

    private static void spendAppliedVigour(MountedFlightComponent flight,
                                           TwMountedFlightConfig config,
                                           MountedFlightProgressionTuning tuning,
                                           MountedFlightController.Output output,
                                           long now) throws Exception {
        Method method = MountedFlightSimulation.class.getDeclaredMethod(
                "spendAppliedVigour",
                MountedFlightComponent.class,
                TwMountedFlightConfig.class,
                MountedFlightProgressionTuning.class,
                MountedFlightController.Output.class,
                long.class
        );
        method.setAccessible(true);
        method.invoke(null, flight, config, tuning, output, now);
    }

    private static MountedFlightController.Input input(boolean jump, boolean sprint, boolean airbrake) {
        return new MountedFlightController.Input(
                1.0,
                0.0,
                0.0,
                jump,
                false,
                sprint,
                airbrake,
                false,
                0.0,
                0.0,
                true,
                true
        );
    }

    private static MountedFlightController.Output output(boolean jumpApplied, boolean boostApplied) {
        return new MountedFlightController.Output(
                MountedFlightMode.FORWARD_FLIGHT,
                0.0,
                0.0,
                0.0,
                0L,
                0L,
                true,
                jumpApplied,
                boostApplied,
                false,
                boostApplied,
                0.0,
                0.0
        );
    }

    private static MountedFlightController.Output activityOutput(
            boolean launchApplied,
            boolean flapApplied,
            boolean boostApplied,
            boolean airbrakeApplied
    ) {
        return new MountedFlightController.Output(
                MountedFlightMode.FORWARD_FLIGHT,
                0.0,
                0.0,
                0.0,
                0L,
                0L,
                0L,
                0.0,
                0.0,
                true,
                flapApplied,
                boostApplied,
                launchApplied,
                launchApplied ? 1.0 : 0.0,
                false,
                false,
                0.0,
                0.0,
                0.0,
                airbrakeApplied);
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
