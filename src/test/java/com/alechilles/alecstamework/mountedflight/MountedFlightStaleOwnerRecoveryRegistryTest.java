package com.alechilles.alecstamework.mountedflight;

import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression coverage for handing crash-recovered flight sources back to roster cleanup. */
class MountedFlightStaleOwnerRecoveryRegistryTest {
    @Test
    void staleOwnerIsClaimedOnlyOnce() {
        UUID owner = UUID.randomUUID();

        MountedFlightStaleOwnerRecoveryRegistry.record(owner);

        assertTrue(MountedFlightStaleOwnerRecoveryRegistry.claim(owner));
        assertFalse(MountedFlightStaleOwnerRecoveryRegistry.claim(owner));
    }
}
