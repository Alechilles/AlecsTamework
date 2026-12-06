package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers who can see a flying rider. */
class MountedFlightRiderVisibilityFilterTest {
    private final Ref<EntityStore> rider = new Ref<>(null, 1);
    private final Ref<EntityStore> otherPlayer = new Ref<>(null, 2);

    @Test
    void riderWithStandInIsHiddenFromOthersButNotFromThemselves() {
        MountedFlightComponent flight = new MountedFlightComponent();
        flight.setStandInShown(true);

        assertTrue(MountedFlightRiderVisibilityFilter.hides(otherPlayer, rider, flight));
        assertFalse(MountedFlightRiderVisibilityFilter.hides(rider, rider, flight));
    }

    @Test
    void riderWithoutStandInStaysVisible() {
        MountedFlightComponent flight = new MountedFlightComponent();

        assertFalse(MountedFlightRiderVisibilityFilter.hides(otherPlayer, rider, flight));
    }

    @Test
    void playerWithoutFlightStaysVisible() {
        assertFalse(MountedFlightRiderVisibilityFilter.hides(otherPlayer, rider, null));
    }
}
