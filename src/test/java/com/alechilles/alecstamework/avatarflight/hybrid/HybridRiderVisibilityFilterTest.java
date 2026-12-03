package com.alechilles.alecstamework.avatarflight.hybrid;

import com.alechilles.alecstamework.avatarflight.AvatarFlightComponent;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers who can see a hybrid rider. */
class HybridRiderVisibilityFilterTest {
    private final Ref<EntityStore> rider = new Ref<>(null, 1);
    private final Ref<EntityStore> otherPlayer = new Ref<>(null, 2);

    @Test
    void hybridRiderWithStandInIsHiddenFromOthersButNotFromThemselves() {
        AvatarFlightComponent flight = new AvatarFlightComponent();
        flight.setHybrid(true);
        flight.setHybridStandInShown(true);

        assertTrue(HybridRiderVisibilityFilter.hides(otherPlayer, rider, flight));
        assertFalse(HybridRiderVisibilityFilter.hides(rider, rider, flight));
    }

    @Test
    void hybridRiderWithoutStandInStaysVisible() {
        AvatarFlightComponent flight = new AvatarFlightComponent();
        flight.setHybrid(true);

        assertFalse(HybridRiderVisibilityFilter.hides(otherPlayer, rider, flight));
    }

    @Test
    void avatarRiderAndPlayersWithoutFlightStayVisible() {
        assertFalse(HybridRiderVisibilityFilter.hides(otherPlayer, rider, new AvatarFlightComponent()));
        assertFalse(HybridRiderVisibilityFilter.hides(otherPlayer, rider, null));
    }
}
