package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountedFlightVigourServiceTest {
    private static final double EPSILON = 0.00001;
    private static final TwMountedFlightConfig CONFIG = TwMountedFlightConfig.defaultConfig();

    @Test
    void groundedRechargeRecoversOneDefaultCharge() {
        MountedFlightVigourService.Result result = MountedFlightVigourService.recharge(
                new MountedFlightVigourService.State(2.0, 1000L, 0L),
                CONFIG,
                true,
                0.0,
                5000L
        );

        assertEquals(MountedFlightVigourService.RechargeMode.GROUNDED, result.mode());
        assertEquals(3.0, result.state().charges(), EPSILON);
        assertEquals(5000L, result.state().lastUpdateAtMs());
        assertEquals(0L, result.state().rechargeBlockedUntilMs());
    }

    @Test
    void capacityMultiplierClampsAllChargeStateToExpandedCapacity() {
        MountedFlightProgressionTuning tuning = new MountedFlightProgressionTuning(1.15, 1.0, 1.0, 1.0, 1.0, 1.0);

        MountedFlightVigourService.Result result = MountedFlightVigourService.recharge(
                new MountedFlightVigourService.State(99.0, 1000L, 0L), CONFIG, tuning, true, 0.0, 5000L);

        assertEquals(CONFIG.getVigour().getMaxCharges() * 1.15, result.state().charges(), EPSILON);
    }

    @Test
    void rechargeRateMultiplierDividesSecondsPerCharge() {
        MountedFlightProgressionTuning tuning = new MountedFlightProgressionTuning(1.0, 1.15, 1.0, 1.0, 1.0, 1.0);

        MountedFlightVigourService.Result result = MountedFlightVigourService.recharge(
                new MountedFlightVigourService.State(2.0, 1000L, 0L), CONFIG, tuning, true, 0.0, 3000L);

        assertEquals(2.575, result.state().charges(), EPSILON);
    }

    @Test
    void boostCostMultiplierAppliesOnlyToForwardBoostCost() {
        MountedFlightProgressionTuning tuning = new MountedFlightProgressionTuning(1.0, 1.0, 0.88, 1.0, 1.0, 1.0);
        double boostCost = CONFIG.getVigour().getForwardBoostCost() * tuning.forwardBoostCostMultiplier();

        MountedFlightVigourService.State spent = MountedFlightVigourService.spend(
                new MountedFlightVigourService.State(2.0, 1000L, 0L), CONFIG, tuning, boostCost, 2000L);

        assertEquals(2.0 - boostCost, spent.charges(), EPSILON);
    }

    @Test
    void fastFlightRechargeRecoversOneDefaultCharge() {
        MountedFlightVigourService.Result result = MountedFlightVigourService.recharge(
                new MountedFlightVigourService.State(2.0, 1000L, 0L),
                CONFIG,
                false,
                17.0,
                9000L
        );

        assertEquals(MountedFlightVigourService.RechargeMode.FAST_FLIGHT, result.mode());
        assertEquals(3.0, result.state().charges(), EPSILON);
        assertEquals(9000L, result.state().lastUpdateAtMs());
    }

    @Test
    void sustainedAirborneCruiseRecharges() {
        MountedFlightVigourService.Result result = MountedFlightVigourService.recharge(
                new MountedFlightVigourService.State(2.0, 1000L, 0L),
                CONFIG,
                false,
                14.0,
                9000L
        );

        assertEquals(MountedFlightVigourService.RechargeMode.FAST_FLIGHT, result.mode());
        assertEquals(3.0, result.state().charges(), EPSILON);
        assertEquals(9000L, result.state().lastUpdateAtMs());
    }

    @Test
    void slowAirborneFlightDoesNotRecharge() {
        MountedFlightVigourService.Result result = MountedFlightVigourService.recharge(
                new MountedFlightVigourService.State(2.0, 1000L, 0L),
                CONFIG,
                false,
                11.0,
                9000L
        );

        assertEquals(MountedFlightVigourService.RechargeMode.NONE, result.mode());
        assertEquals(2.0, result.state().charges(), EPSILON);
    }

    @Test
    void spendDelayBlocksRechargeUntilOrderingPassesBlockedTimestamp() {
        MountedFlightVigourService.State spent = MountedFlightVigourService.spend(
                new MountedFlightVigourService.State(5.0, 1000L, 1000L),
                CONFIG,
                1.0,
                1000L
        );

        assertEquals(4.0, spent.charges(), EPSILON);
        assertEquals(1000L, spent.lastUpdateAtMs());
        assertEquals(1750L, spent.rechargeBlockedUntilMs());

        MountedFlightVigourService.Result delayed = MountedFlightVigourService.recharge(
                spent,
                CONFIG,
                false,
                17.0,
                1700L
        );

        assertEquals(MountedFlightVigourService.RechargeMode.DELAYED, delayed.mode());
        assertEquals(4.0, delayed.state().charges(), EPSILON);
        assertEquals(1700L, delayed.state().lastUpdateAtMs());
        assertEquals(1750L, delayed.state().rechargeBlockedUntilMs());

        MountedFlightVigourService.Result directRecovery = MountedFlightVigourService.recharge(
                spent,
                CONFIG,
                false,
                17.0,
                9750L
        );
        assertEquals(5.0, directRecovery.state().charges(), EPSILON,
                "fast recharge must start at blockedUntil even without an intermediate delayed tick");

        MountedFlightVigourService.Result recovered = MountedFlightVigourService.recharge(
                delayed.state(),
                CONFIG,
                false,
                17.0,
                9750L
        );

        assertEquals(MountedFlightVigourService.RechargeMode.FAST_FLIGHT, recovered.mode());
        assertEquals(5.0, recovered.state().charges(), EPSILON);
        assertTrue(recovered.state().charges() < 6.0, "post-delay fast recharge must not restore two charges");
        assertEquals(9750L, recovered.state().lastUpdateAtMs());
    }

    @Test
    void spendGatesAtZeroAndInsufficientCharges() throws Exception {
        MountedFlightVigourService.State empty = new MountedFlightVigourService.State(0.0, 1000L, 0L);

        assertTrue(MountedFlightVigourService.canSpend(empty, CONFIG, 0.0));
        assertTrue(MountedFlightVigourService.canSpend(empty, CONFIG, -1.0));
        assertFalse(MountedFlightVigourService.canSpend(empty, CONFIG, 1.0));

        MountedFlightVigourService.State insufficient = MountedFlightVigourService.spend(empty, CONFIG, 1.0, 2000L);
        assertEquals(0.0, insufficient.charges(), EPSILON);
        assertEquals(2000L, insufficient.lastUpdateAtMs());
        assertEquals(0L, insufficient.rechargeBlockedUntilMs());

        TwMountedFlightConfig disabled = TwMountedFlightConfig.defaultConfig();
        setNestedField(disabled, "vigour", "enabled", false);
        assertTrue(MountedFlightVigourService.canSpend(empty, disabled, 10.0));

        MountedFlightVigourService.State freeSpend = MountedFlightVigourService.spend(
                new MountedFlightVigourService.State(2.0, 1000L, 0L),
                disabled,
                1.0,
                2000L
        );
        assertEquals(2.0, freeSpend.charges(), EPSILON);
        assertEquals(2000L, freeSpend.lastUpdateAtMs());
        assertEquals(0L, freeSpend.rechargeBlockedUntilMs());
    }

    @Test
    void negativeTimestampsPreserveSpendDelayOrdering() {
        MountedFlightVigourService.State spent = MountedFlightVigourService.spend(
                new MountedFlightVigourService.State(5.0, -5000L, 0L),
                CONFIG,
                1.0,
                -4000L
        );

        assertEquals(4.0, spent.charges(), EPSILON);
        assertEquals(-4000L, spent.lastUpdateAtMs());
        assertEquals(-3250L, spent.rechargeBlockedUntilMs());

        MountedFlightVigourService.Result delayed = MountedFlightVigourService.recharge(
                spent,
                CONFIG,
                false,
                17.0,
                -3500L
        );

        assertEquals(MountedFlightVigourService.RechargeMode.DELAYED, delayed.mode());
        assertEquals(4.0, delayed.state().charges(), EPSILON);
        assertEquals(-3500L, delayed.state().lastUpdateAtMs());
        assertEquals(-3250L, delayed.state().rechargeBlockedUntilMs());

        MountedFlightVigourService.Result afterDelay = MountedFlightVigourService.recharge(
                delayed.state(),
                CONFIG,
                false,
                17.0,
                -3000L
        );

        assertEquals(MountedFlightVigourService.RechargeMode.FAST_FLIGHT, afterDelay.mode());
        assertEquals(4.03125, afterDelay.state().charges(), EPSILON);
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
