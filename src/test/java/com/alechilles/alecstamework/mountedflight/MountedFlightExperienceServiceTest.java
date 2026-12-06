package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MountedFlightExperienceServiceTest {
    private static final double EPSILON = 0.00001;

    @Test
    void firstSampleInitializesTimestampWithoutAwardingXp() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();

        MountedFlightExperienceService.Result result = service.tick(
                service.reset(1_000L), settings(0.15, 10.0, 9.0), true, 1_000L);

        assertEquals(0.0, result.awardedXp(), EPSILON);
        assertEquals(0.0, result.state().qualifiedSeconds(), EPSILON);
        assertEquals(1_000L, result.state().lastSampleAtMs());
    }

    @Test
    void tenQualifiedSecondsAwardOneFullInterval() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();
        MountedFlightExperienceService.State state = service.reset(1_000L);
        TwLevelingConfig.FlightXpSourceSettings settings = settings(0.15, 10.0, 9.0);

        state = service.tick(state, settings, true, 1_000L).state();
        MountedFlightExperienceService.Result result = tickQualified(service, state, settings, 1_000L, 40);

        assertEquals(1.5, result.awardedXp(), EPSILON);
        assertEquals(0.0, result.state().qualifiedSeconds(), EPSILON);
    }

    @Test
    void nonQualifyingSamplesPauseAccumulationWithoutDiscardingPartialInterval() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();
        TwLevelingConfig.FlightXpSourceSettings settings = settings(0.15, 10.0, 9.0);
        MountedFlightExperienceService.State state = new MountedFlightExperienceService.State(9.8, 0.0, 1_000L, 10_800L);

        MountedFlightExperienceService.Result paused = service.tick(state, settings, false, 11_000L);
        MountedFlightExperienceService.Result result = service.tick(paused.state(), settings, true, 11_200L);

        assertEquals(0.0, paused.awardedXp(), EPSILON);
        assertEquals(9.8, paused.state().qualifiedSeconds(), EPSILON);
        assertEquals(1.5, result.awardedXp(), EPSILON);
        assertEquals(0.0, result.state().qualifiedSeconds(), EPSILON);
    }

    @Test
    void disabledOrZeroRateSettingsAwardNoXp() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();
        MountedFlightExperienceService.State state = new MountedFlightExperienceService.State(9.8, 0.0, 1_000L, 10_800L);

        MountedFlightExperienceService.Result disabled = service.tick(
                state, settings(false, 0.15, 10.0, 9.0), true, 11_000L);
        MountedFlightExperienceService.Result zeroRate = service.tick(
                state, settings(true, 0.0, 10.0, 9.0), true, 11_000L);

        assertEquals(0.0, disabled.awardedXp(), EPSILON);
        assertEquals(0.0, zeroRate.awardedXp(), EPSILON);
    }

    @Test
    void minuteCapLimitsAwardToNineXp() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();

        MountedFlightExperienceService.Result result = service.tick(
                new MountedFlightExperienceService.State(59.8, 0.0, 1_000L, 10_800L),
                settings(0.15, 10.0, 9.0), true, 11_000L);

        assertEquals(9.0, result.awardedXp(), EPSILON);
        assertEquals(0.0, result.state().qualifiedSeconds(), EPSILON);
        assertEquals(9.0, result.state().windowAwardedXp(), EPSILON);
    }

    @Test
    void capDoesNotRefreshUntilSixtySecondsAfterFirstAward() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();
        TwLevelingConfig.FlightXpSourceSettings settings = settings(0.15, 10.0, 9.0);
        MountedFlightExperienceService.Result firstAward = service.tick(
                new MountedFlightExperienceService.State(59.8, 0.0, 1_000L, 10_800L),
                settings, true, 11_000L);
        MountedFlightExperienceService.State state = firstAward.state();
        double totalAwardedXp = firstAward.awardedXp();

        for (long nowMs = 11_250L; nowMs <= 61_000L; nowMs += 250L) {
            MountedFlightExperienceService.Result result = service.tick(state, settings, true, nowMs);
            totalAwardedXp += result.awardedXp();
            state = result.state();
        }

        assertEquals(9.0, totalAwardedXp, EPSILON);
        assertEquals(0.0, state.qualifiedSeconds(), EPSILON);
        assertEquals(9.0, state.windowAwardedXp(), EPSILON);
    }

    @Test
    void backwardClockDoesNotRefreshCurrentMinuteAllowance() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();

        MountedFlightExperienceService.Result result = service.tick(
                new MountedFlightExperienceService.State(9.8, 9.0, 11_000L, 10_800L),
                settings(0.15, 10.0, 9.0), true, 9_000L);

        assertEquals(0.0, result.awardedXp(), EPSILON);
        assertEquals(9.8, result.state().qualifiedSeconds(), EPSILON);
        assertEquals(9.0, result.state().windowAwardedXp(), EPSILON);
        assertEquals(11_000L, result.state().windowStartedAtMs());
    }

    @Test
    void continuousQualifiedFlightAwardsAgainAtOriginalWindowExpiry() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();
        TwLevelingConfig.FlightXpSourceSettings settings = settings(0.15, 10.0, 9.0);
        MountedFlightExperienceService.State state = service.reset(1_000L);
        state = service.tick(state, settings, true, 1_000L).state();
        MountedFlightExperienceService.Result result = null;

        for (long nowMs = 1_250L; nowMs <= 71_000L; nowMs += 250L) {
            result = service.tick(state, settings, true, nowMs);
            state = result.state();
        }

        assertEquals(1.5, result.awardedXp(), EPSILON);
        assertEquals(1.5, result.state().windowAwardedXp(), EPSILON);
        assertEquals(71_000L, result.state().windowStartedAtMs());
    }

    @Test
    void largeClockJumpContributesAtMostOneTickOfQualifiedTime() throws Exception {
        MountedFlightExperienceService service = new MountedFlightExperienceService();

        MountedFlightExperienceService.Result result = service.tick(
                new MountedFlightExperienceService.State(0.0, 0.0, 1_000L, 1_000L),
                settings(0.15, 10.0, 9.0), true, 31_000L);

        assertEquals(0.0, result.awardedXp(), EPSILON);
        assertEquals(0.25, result.state().qualifiedSeconds(), EPSILON);
    }

    private static MountedFlightExperienceService.Result tickQualified(MountedFlightExperienceService service,
                                                                       MountedFlightExperienceService.State state,
                                                                       TwLevelingConfig.FlightXpSourceSettings settings,
                                                                       long firstSampleAtMs,
                                                                       int ticks) {
        MountedFlightExperienceService.Result result = null;
        for (int tick = 1; tick <= ticks; tick++) {
            result = service.tick(state, settings, true, firstSampleAtMs + tick * 250L);
            state = result.state();
        }
        return result;
    }

    private static TwLevelingConfig.FlightXpSourceSettings settings(double xpPerQualifiedSecond,
                                                                      double awardIntervalSeconds,
                                                                      double maxXpPerMinute) throws Exception {
        return settings(true, xpPerQualifiedSecond, awardIntervalSeconds, maxXpPerMinute);
    }

    private static TwLevelingConfig.FlightXpSourceSettings settings(boolean enabled,
                                                                      double xpPerQualifiedSecond,
                                                                      double awardIntervalSeconds,
                                                                      double maxXpPerMinute) throws Exception {
        TwLevelingConfig.FlightXpSourceSettings settings = new TwLevelingConfig.FlightXpSourceSettings();
        setField(settings, "enabled", enabled);
        setField(settings, "xpPerQualifiedSecond", xpPerQualifiedSecond);
        setField(settings, "awardIntervalSeconds", awardIntervalSeconds);
        setField(settings, "maxXpPerMinute", maxXpPerMinute);
        return settings;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
