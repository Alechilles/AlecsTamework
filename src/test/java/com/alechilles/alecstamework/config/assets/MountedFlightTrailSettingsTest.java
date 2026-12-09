package com.alechilles.alecstamework.config.assets;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers defaults and nested parent fallback for mounted-flight trail settings. */
class MountedFlightTrailSettingsTest {

    @Test
    void defaultsAreInertAndUseFastGlideHysteresis() {
        MountedFlightTrailSettings settings = new MountedFlightTrailSettings();

        assertTrue(settings.isEnabled());
        assertEquals("", settings.getLaunchRootInteraction());
        assertEquals("", settings.getFlapRootInteraction());
        assertEquals("", settings.getBoostRootInteraction());
        assertEquals("", settings.getFastGlideRootInteraction());
        assertEquals(0.92, settings.getFastGlideStartSpeedRatio(), 0.00001);
        assertEquals(0.86, settings.getFastGlideStopSpeedRatio(), 0.00001);
    }

    @Test
    void explicitNestedRootWinsAndMissingTrailKeysInherit() {
        MountedFlightTrailSettings parent = new MountedFlightTrailSettings();
        parent.launchRootInteraction = "Parent_Launch";
        parent.flapRootInteraction = "Parent_Flap";
        parent.fastGlideRootInteraction = "Parent_Glide";
        parent.fastGlideStartSpeedRatio = 0.95;
        parent.fastGlideStopSpeedRatio = 0.8;
        MountedFlightTrailSettings child = new MountedFlightTrailSettings();
        child.flapRootInteraction = "";

        child.inheritMissingFrom(parent, Set.of("FlapRootInteraction"));

        assertEquals("Parent_Launch", child.getLaunchRootInteraction());
        assertEquals("", child.getFlapRootInteraction());
        assertEquals("Parent_Glide", child.getFastGlideRootInteraction());
        assertEquals(0.95, child.getFastGlideStartSpeedRatio(), 0.00001);
        assertEquals(0.8, child.getFastGlideStopSpeedRatio(), 0.00001);
    }

    @Test
    void flightConfigTracksTopLevelAndNestedTrailOverrides() {
        TwMountedFlightConfig parent = new TwMountedFlightConfig();
        parent.trails.launchRootInteraction = "Parent_Launch";
        parent.trails.fastGlideRootInteraction = "Parent_Glide";
        parent.trails.fastGlideStartSpeedRatio = 0.95;
        TwMountedFlightConfig child = new TwMountedFlightConfig();
        child.trails.launchRootInteraction = "Child_Launch";

        child.inheritMissingTopLevelFrom(
                parent,
                Set.of("Trails"),
                Map.of("Trails", Set.of("LaunchRootInteraction"))
        );

        assertEquals("Child_Launch", child.getTrails().getLaunchRootInteraction());
        assertEquals("Parent_Glide", child.getTrails().getFastGlideRootInteraction());
        assertEquals(0.95, child.getTrails().getFastGlideStartSpeedRatio(), 0.00001);
    }

    @Test
    void omittedTrailSectionInheritsCompleteParentSection() {
        TwMountedFlightConfig parent = new TwMountedFlightConfig();
        parent.trails.launchRootInteraction = "Parent_Launch";
        parent.trails.fastGlideRootInteraction = "Parent_Glide";
        parent.trails.fastGlideStartSpeedRatio = 0.97;
        TwMountedFlightConfig child = new TwMountedFlightConfig();

        child.inheritMissingTopLevelFrom(parent, Set.of());

        assertEquals("Parent_Launch", child.getTrails().getLaunchRootInteraction());
        assertEquals("Parent_Glide", child.getTrails().getFastGlideRootInteraction());
        assertEquals(0.97, child.getTrails().getFastGlideStartSpeedRatio(), 0.00001);
    }

    @Test
    void stopRatioCannotExceedStartRatio() {
        MountedFlightTrailSettings settings = new MountedFlightTrailSettings();
        settings.fastGlideStartSpeedRatio = 0.7;
        settings.fastGlideStopSpeedRatio = 0.9;

        assertEquals(0.7, settings.getFastGlideStopSpeedRatio(), 0.00001);
    }
}
