package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.avatarflight.AvatarFlightComponent;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers who can see a flying rider. */
class HybridRiderVisibilityFilterTest {
    private final Ref<EntityStore> rider = new Ref<>(null, 1);
    private final Ref<EntityStore> otherPlayer = new Ref<>(null, 2);

    @Test
    void riderWithStandInIsHiddenFromOthersButNotFromThemselves() {
        AvatarFlightComponent flight = new AvatarFlightComponent();
        flight.setHybridStandInShown(true);

        assertTrue(HybridRiderVisibilityFilter.hides(otherPlayer, rider, flight));
        assertFalse(HybridRiderVisibilityFilter.hides(rider, rider, flight));
    }

    @Test
    void riderWithoutStandInStaysVisible() {
        AvatarFlightComponent flight = new AvatarFlightComponent();

        assertFalse(HybridRiderVisibilityFilter.hides(otherPlayer, rider, flight));
    }

    @Test
    void playerWithoutFlightStaysVisible() {
        assertFalse(HybridRiderVisibilityFilter.hides(otherPlayer, rider, null));
    }
}
