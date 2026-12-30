package com.alechilles.alecstamework.npc.systems;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.alechilles.alecstamework.npc.actions.BreedingPairAdmissionRegistry;
import com.alechilles.alecstamework.npc.actions.PassiveBreedingSweepService;
import com.alechilles.alecstamework.npc.progression.BreedingTimeService;
import com.alechilles.alecstamework.util.StoreScopedState;
import com.hypixel.hytale.assetstore.map.DefaultAssetMap;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Map;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Runs coarse passive breeding sweeps on an interval instead of evaluating every tick.
 */
public final class CompanionPassiveBreedingSystem extends TickingSystem<EntityStore> {
    private static final long SWEEP_INTERVAL_MS = 30_000L;
    private static final long RUNTIME_SETTINGS_REFRESH_INTERVAL_MS = 5_000L;

    private final PassiveBreedingSweepService sweepService;
    private final StoreScopedState<TickState> statesByStore = new StoreScopedState<>(TickState::new);

    public CompanionPassiveBreedingSystem() {
        this(new BreedingPairAdmissionRegistry());
    }

    public CompanionPassiveBreedingSystem(
            @Nonnull BreedingPairAdmissionRegistry admissionRegistry
    ) {
        this.sweepService = new PassiveBreedingSweepService(admissionRegistry);
    }

    @Override
    public void tick(float dt, int systemIndex, @Nonnull Store<EntityStore> store) {
        TickState tickState = statesByStore.get(store);
        SweepRuntimeSettings runtimeSettings = resolveRuntimeSettings(tickState, store);
        long schedulerNowMs = resolveSchedulerNowMs(store, runtimeSettings.basis());
        long intervalMs = resolveIntervalMs(runtimeSettings, store);
        if (!tickState.sweepSchedule.shouldRun(schedulerNowMs, intervalMs)) {
            return;
        }
        try {
            sweepService.runSweep(store, BreedingTimeService.resolveCurrentTimeMs(store));
        } catch (Throwable throwable) {
            log(Level.SEVERE, "Passive breeding sweep failed and was skipped this interval: " + throwable);
        }
    }

    @Nonnull
    private SweepRuntimeSettings resolveRuntimeSettings(@Nonnull TickState tickState,
                                                        @Nonnull Store<EntityStore> store) {
        SweepRuntimeSettings cached = tickState.cachedRuntimeSettings;
        if (cached == null) {
            return refreshRuntimeSettings(tickState, store);
        }
        long nowMs = resolveSchedulerNowMs(store, cached.basis());
        if (!tickState.runtimeSettingsRefreshSchedule.shouldRun(
                nowMs,
                RUNTIME_SETTINGS_REFRESH_INTERVAL_MS
        )) {
            return cached;
        }
        return refreshRuntimeSettings(tickState, store);
    }

    @Nonnull
    private SweepRuntimeSettings refreshRuntimeSettings(@Nonnull TickState tickState,
                                                        @Nonnull Store<EntityStore> store) {
        SweepRuntimeSettings resolved = computeRuntimeSettings();
        tickState.cachedRuntimeSettings = resolved;
        long nowMs = resolveSchedulerNowMs(store, resolved.basis());
        tickState.runtimeSettingsRefreshSchedule.restart(
                nowMs,
                RUNTIME_SETTINGS_REFRESH_INTERVAL_MS
        );
        return resolved;
    }

    @Nonnull
    private static SweepRuntimeSettings computeRuntimeSettings() {
        int intervalSeconds = (int) Math.max(1L, SWEEP_INTERVAL_MS / 1000L);
        @Nullable TwBreedingConfig.TimerBasis basis = null;
        DefaultAssetMap<String, TwBreedingConfig> assetMap = TwBreedingConfig.getAssetMap();
        if (assetMap == null || assetMap.getAssetMap() == null || assetMap.getAssetMap().isEmpty()) {
            return new SweepRuntimeSettings(intervalSeconds, TwBreedingConfig.TimerBasis.REAL_TIME);
        }
        for (Map.Entry<String, TwBreedingConfig> entry : assetMap.getAssetMap().entrySet()) {
            TwBreedingConfig config = entry.getValue();
            if (config == null || !config.isEnabled()) {
                continue;
            }
            TwBreedingConfig.PassiveBreedingSettings passive = config.resolvePassiveBreeding(null);
            if (passive == null || !passive.isEnabled()) {
                continue;
            }
            intervalSeconds = Math.min(intervalSeconds, passive.getSweepIntervalSeconds());
            if (basis == null) {
                basis = passive.getTimerBasis();
            } else if (basis != passive.getTimerBasis()) {
                basis = TwBreedingConfig.TimerBasis.REAL_TIME;
            }
        }
        if (basis == null) {
            basis = TwBreedingConfig.TimerBasis.REAL_TIME;
        }
        return new SweepRuntimeSettings(Math.max(1, intervalSeconds), basis);
    }

    private static long resolveSchedulerNowMs(@Nonnull Store<EntityStore> store,
                                              @Nonnull TwBreedingConfig.TimerBasis basis) {
        return basis == TwBreedingConfig.TimerBasis.REAL_TIME
                ? System.currentTimeMillis()
                : BreedingTimeService.resolveCurrentTimeMs(store);
    }

    private static long resolveIntervalMs(@Nonnull SweepRuntimeSettings settings,
                                          @Nonnull Store<EntityStore> store) {
        if (settings.basis() == TwBreedingConfig.TimerBasis.REAL_TIME) {
            return Math.max(1L, settings.intervalSeconds() * 1000L);
        }
        long gameDurationMs = BreedingTimeService.toGameDurationMs(
                settings.intervalSeconds(),
                settings.basis() == TwBreedingConfig.TimerBasis.WORLD_TIME
                        ? TwBreedingConfig.TimerBasis.WORLD_TIME
                        : TwBreedingConfig.TimerBasis.REAL_TIME,
                store
        );
        if (gameDurationMs <= 0L) {
            return Math.max(1L, settings.intervalSeconds() * 1000L);
        }
        return gameDurationMs;
    }

    private record SweepRuntimeSettings(int intervalSeconds, TwBreedingConfig.TimerBasis basis) {
    }

    private static final class TickState {
        private final SignedIntervalSchedule sweepSchedule = new SignedIntervalSchedule();
        private final SignedIntervalSchedule runtimeSettingsRefreshSchedule = new SignedIntervalSchedule();
        @Nullable
        private SweepRuntimeSettings cachedRuntimeSettings;
    }

    private static void log(@Nonnull Level level, @Nullable String message) {
        Tamework instance = Tamework.getInstance();
        if (instance == null || instance.getLogger() == null || message == null || message.isBlank()) {
            return;
        }
        instance.getLogger().at(level).log(message);
    }
}
