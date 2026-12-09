package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.codec.ExtraInfo;
import com.hypixel.hytale.codec.validation.ValidationResults;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies durable mount linkage and recovery snapshots survive ECS cloning. */
class MountedFlightMountComponentsTest {
    @Test
    void playerSessionClonePreservesPairAndSafeGround() {
        MountedFlightMountSessionComponent session = new MountedFlightMountSessionComponent(
                "npc-uuid", "world", "flight-config", 42L);
        session.setPhase(MountedFlightMountPhase.ACTIVE);
        session.captureOrigin(1.0, 2.0, 3.0, 0.4f);
        session.captureLastSafeGround(4.0, 5.0, 6.0, 0.7f);
        session.setDismountHoldStartedAtMs(99L);

        MountedFlightMountSessionComponent copy = session.clone();

        assertEquals("npc-uuid", copy.getSourceNpcUuid());
        assertEquals(MountedFlightMountPhase.ACTIVE, copy.getPhase());
        assertTrue(copy.isLastSafeGroundValid());
        assertEquals(6.0, copy.getLastSafeGroundZ());
        assertEquals(99L, copy.getDismountHoldStartedAtMs());
        assertTrue(MountedFlightRuntimeEpoch.isCurrent(copy.getRuntimeEpoch()));
    }

    @Test
    void sourceCloneAndCodecPreserveRecoverySnapshot() {
        MountedFlightSourceComponent source = new MountedFlightSourceComponent("rider", "Tamed_Drake", 7);
        source.setPreviousState("Idle");
        source.setPreviousSubState("Default");
        source.setPreviousMotionController("Walk");
        source.setWasInteractable(true);
        source.setWasVisible(true);
        source.setWasFrozen(true);
        source.setWasIntangible(true);
        source.setWasInvulnerable(true);
        source.captureOrigin(1.0, 2.0, 3.0, 0.1f, 0.2f, 0.3f);

        MountedFlightSourceComponent copy = source.clone();
        MountedFlightSourceComponent persisted = MountedFlightSourceComponent.CODEC.decode(
                MountedFlightSourceComponent.CODEC.encode(copy, new ExtraInfo()),
                new ExtraInfo());

        assertEquals("rider", copy.getRiderUuid());
        assertEquals("Tamed_Drake", copy.getOriginalRoleId());
        assertEquals(7, copy.getOriginalRoleIndex());
        assertTrue(copy.wasInteractable());
        assertTrue(copy.wasVisible());
        assertTrue(persisted.wasFrozen());
        assertTrue(persisted.wasIntangible());
        assertTrue(persisted.wasInvulnerable());
        assertEquals(0.3f, copy.getOriginRoll());
        assertTrue(MountedFlightRuntimeEpoch.isCurrent(copy.getRuntimeEpoch()));
    }

    /** Protects crash recovery for components decoded from saves written by an earlier process. */
    @Test
    void decodedLegacyComponentsAreStaleUntilCreatedByCurrentRuntime() {
        ExtraInfo extraInfo = new ExtraInfo(ExtraInfo.UNSET_VERSION, ValidationResults::new);
        MountedFlightMountSessionComponent legacySession = MountedFlightMountSessionComponent.CODEC.decode(
                BsonDocument.parse("{}"), extraInfo);
        MountedFlightSourceComponent previousSource = MountedFlightSourceComponent.CODEC.decode(
                BsonDocument.parse("{\"RuntimeEpoch\":\"previous-process\"}"), extraInfo);

        assertFalse(MountedFlightRuntimeEpoch.isCurrent(legacySession.getRuntimeEpoch()));
        assertFalse(MountedFlightRuntimeEpoch.isCurrent(previousSource.getRuntimeEpoch()));
        assertFalse(MountedFlightRuntimeEpoch.isCurrent("previous-process"));
    }

    /**
     * Covers the crash path where disconnect cleanup persisted its in-progress marker before the
     * process died. A new server must resume that cleanup rather than leave the player transformed.
     */
    @Test
    void staleRestoringSessionIsNotTreatedAsActiveCleanup() {
        MountedFlightMountSessionComponent session = new MountedFlightMountSessionComponent(
                "npc-uuid", "world", "flight-config", 42L);
        session.setPhase(MountedFlightMountPhase.RESTORING);
        session.setRuntimeEpoch("previous-process");

        assertFalse(MountedFlightMountLifecycleService.isRestorationInProgress(session));
    }
}
