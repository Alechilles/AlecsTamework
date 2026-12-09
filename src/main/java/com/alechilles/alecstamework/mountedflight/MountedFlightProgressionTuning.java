package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.npc.progression.CompanionProgressionModifierService;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nullable;

/**
 * Effective, bounded source-companion modifiers for mounted flight.
 */
public record MountedFlightProgressionTuning(double vigourCapacityMultiplier,
                                            double vigourRechargeRateMultiplier,
                                            double forwardBoostCostMultiplier,
                                            double forwardBoostImpulseMultiplier,
                                            double glideSinkMultiplier,
                                            double climbLiftMultiplier) {
    public static final String VIGOUR_CAPACITY_EFFECT = "MountedFlightVigourCapacityMultiplier";
    public static final String VIGOUR_RECHARGE_RATE_EFFECT = "MountedFlightVigourRechargeRateMultiplier";
    public static final String FORWARD_BOOST_COST_EFFECT = "MountedFlightForwardBoostCostMultiplier";
    public static final String FORWARD_BOOST_IMPULSE_EFFECT = "MountedFlightForwardBoostImpulseMultiplier";
    public static final String GLIDE_SINK_EFFECT = "MountedFlightGlideSinkMultiplier";
    public static final String CLIMB_LIFT_EFFECT = "MountedFlightClimbLiftMultiplier";

    public MountedFlightProgressionTuning {
        vigourCapacityMultiplier = clamp(vigourCapacityMultiplier, 1.0, 1.35);
        vigourRechargeRateMultiplier = clamp(vigourRechargeRateMultiplier, 1.0, 1.35);
        forwardBoostCostMultiplier = clamp(forwardBoostCostMultiplier, 0.70, 1.0);
        forwardBoostImpulseMultiplier = clamp(forwardBoostImpulseMultiplier, 1.0, 1.25);
        glideSinkMultiplier = clamp(glideSinkMultiplier, 0.70, 1.0);
        climbLiftMultiplier = clamp(climbLiftMultiplier, 1.0, 1.25);
    }

    public static MountedFlightProgressionTuning neutral() {
        return new MountedFlightProgressionTuning(1.0, 1.0, 1.0, 1.0, 1.0, 1.0);
    }

    public static MountedFlightProgressionTuning resolve(@Nullable Ref<EntityStore> sourceRef,
                                                         @Nullable Store<EntityStore> store) {
        return new MountedFlightProgressionTuning(
                CompanionProgressionModifierService.resolveMultiplier(
                        sourceRef, store, VIGOUR_CAPACITY_EFFECT, 1.0d),
                CompanionProgressionModifierService.resolveMultiplier(
                        sourceRef, store, VIGOUR_RECHARGE_RATE_EFFECT, 1.0d),
                CompanionProgressionModifierService.resolveMultiplier(
                        sourceRef, store, FORWARD_BOOST_COST_EFFECT, 1.0d),
                CompanionProgressionModifierService.resolveMultiplier(
                        sourceRef, store, FORWARD_BOOST_IMPULSE_EFFECT, 1.0d),
                CompanionProgressionModifierService.resolveMultiplier(
                        sourceRef, store, GLIDE_SINK_EFFECT, 1.0d),
                CompanionProgressionModifierService.resolveMultiplier(
                        sourceRef, store, CLIMB_LIFT_EFFECT, 1.0d)
        );
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
