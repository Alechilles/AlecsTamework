package com.alechilles.alecstamework.companion.flow;

import com.alechilles.alecstamework.api.CompanionReservation;
import com.alechilles.alecstamework.api.CompanionReservationResult;
import com.alechilles.alecstamework.api.CompanionReservationStatus;
import com.alechilles.alecstamework.companion.index.CompanionIndex;
import com.alechilles.alecstamework.companion.index.CompanionLocation;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.index.CompanionSummary;
import com.alechilles.alecstamework.companion.index.LocationKind;
import com.alechilles.alecstamework.companion.index.StoredReason;
import com.alechilles.alecstamework.companion.live.CompanionSnapshots;
import com.alechilles.alecstamework.companion.live.LoadedBodies;
import com.alechilles.alecstamework.companion.store.SnapshotEnvelope;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Holds over the real store flow and restore rules, with fake files and bodies. */
class CompanionReservationsTest {
    private static final long NOW = 5_000L;
    private static final BsonDocument ENTITY = new BsonDocument("Entity", new BsonDocument("Components", new BsonDocument()));

    private final CompanionIndex index = new CompanionIndex(() -> NOW, (b, a) -> { });
    private final LoadedBodies<String> loaded = new LoadedBodies<>();
    private final List<String> removed = new ArrayList<>();
    private final UUID owner = UUID.randomUUID();
    private CompletableFuture<Void> flush = CompletableFuture.completedFuture(null);
    private CompletableFuture<Boolean> fresh = CompletableFuture.completedFuture(true);
    private SnapshotEnvelope snapshot;
    private final StoreFlow<String> store = new StoreFlow<>(index, loaded,
            body -> CompletableFuture.completedFuture(new StoreFlow.CapturedBody(ENTITY, CompanionSummary.EMPTY)),
            id -> CompletableFuture.completedFuture(snapshot), (id, envelope) -> { }, who -> flush,
            (id, body) -> removed.add(body), () -> NOW);
    private final CompanionReservations reservations = new CompanionReservations(index, who -> flush,
            store::storeReserved, id -> fresh, () -> NOW);

    private CompanionRecord insert(CompanionLocation at) {
        CompanionRecord record = CompanionRecord.builder(UUID.randomUUID(), "Tamed_Sheep", at).ownerUuid(owner)
                .generation(4).summonCooldownUntilMs(9_000L).build();
        index.insert(record);
        return index.get(record.profileId());
    }

    private CompanionRecord stored() {
        return insert(CompanionLocation.stored(StoredReason.ROSTER));
    }

    private CompanionReservationStatus reserve(CompanionRecord record, String mod) {
        return reservations.reserve(record.profileId(), mod, "mod.reason").join().status();
    }

    private RestoreRules.Verdict recover(CompanionRecord record) {
        return RestoreRules.forRecord(index.get(record.profileId()), RestoreRules.Reason.RECOVER, NOW);
    }

    @Test
    void aCompanionThatIsOutIsStoredReservedAndCannotComeBackUntilUnreserved() {
        CompanionRecord live = insert(CompanionLocation.live("default", 0, 0, 0));
        loaded.put(live.profileId(), "body");

        CompanionReservationResult result = reservations.reserve(live.profileId(), "fusion", "mod.reason").join();

        assertEquals(new CompanionReservationResult(CompanionReservationStatus.APPLIED, "Stored and reserved.",
                new CompanionReservation("fusion", "mod.reason", NOW)), result);
        assertEquals(LocationKind.STORED, index.get(live.profileId()).location().kind());
        assertEquals(List.of("body"), removed);
        assertEquals(9_000L, index.get(live.profileId()).summonCooldownUntilMs(), "reserving neither starts nor clears a cooldown");
        assertEquals(RestoreRules.Verdict.RESERVED, recover(live));

        assertEquals(CompanionReservationStatus.APPLIED, reservations.unreserve(live.profileId(), "fusion").join().status());

        assertNull(reservations.reservation(live.profileId()));
        assertEquals(LocationKind.STORED, index.get(live.profileId()).location().kind());
        assertEquals(RestoreRules.Verdict.ALLOWED, recover(live));
    }

    @Test
    void theFirstModKeepsTheHoldAndOnlyAnAdminCanEndIt() {
        CompanionRecord record = stored();
        assertEquals(CompanionReservationStatus.APPLIED, reserve(record, "fusion"));

        assertEquals(CompanionReservationStatus.RESERVED_BY_OTHER, reserve(record, "expedition"));
        assertEquals(CompanionReservationStatus.RESERVED_BY_OTHER,
                reservations.unreserve(record.profileId(), "expedition").join().status());
        assertEquals("fusion", reservations.reservation(record.profileId()).namespace());

        assertEquals(CompanionReservationStatus.APPLIED, reservations.unreserveAny(record.profileId()).join().status());
        assertNull(reservations.reservation(record.profileId()));
    }

    @Test
    void repeatingACallSucceedsWithoutAnotherChange() {
        CompanionRecord record = stored();
        reserve(record, "fusion");
        long revision = index.get(record.profileId()).revision();

        assertEquals(CompanionReservationStatus.APPLIED, reserve(record, "fusion"));
        assertEquals(revision, index.get(record.profileId()).revision());

        reservations.unreserve(record.profileId(), "fusion").join();
        assertEquals(CompanionReservationStatus.APPLIED,
                reservations.unreserve(record.profileId(), "fusion").join().status());
    }

    @Test
    void aFailedSaveLeavesTheCompanionAsItWas() {
        CompanionRecord live = insert(CompanionLocation.live("default", 0, 0, 0));
        loaded.put(live.profileId(), "body");
        CompanionRecord stored = stored();
        CompanionRecord held = stored();
        reserve(held, "fusion");
        flush = CompletableFuture.failedFuture(new RuntimeException("disk"));

        assertEquals(CompanionReservationStatus.ERROR, reserve(live, "fusion"));
        assertEquals(CompanionReservationStatus.ERROR, reserve(stored, "fusion"));
        assertEquals(CompanionReservationStatus.ERROR, reservations.unreserve(held.profileId(), "fusion").join().status());

        assertEquals(LocationKind.LIVE, index.get(live.profileId()).location().kind());
        assertTrue(index.get(live.profileId()).extensions().isEmpty());
        assertTrue(removed.isEmpty());
        assertNull(reservations.reservation(stored.profileId()));
        assertNotNull(reservations.reservation(held.profileId()));
    }

    @Test
    void aCompanionThatCannotBeReservedSaysWhy() {
        CompanionRecord unsaved = insert(CompanionLocation.live("default", 0, 0, 0));

        assertEquals(CompanionReservationStatus.NOT_STORABLE, reserve(unsaved, "fusion"));
        assertEquals(CompanionReservationStatus.UNSUPPORTED, reserve(insert(CompanionLocation.item()), "fusion"));
        assertEquals(CompanionReservationStatus.UNSUPPORTED, reserve(insert(CompanionLocation.dead(null)), "fusion"));
        assertEquals(CompanionReservationStatus.NOT_FOUND, reserve(insert(CompanionLocation.released(null)), "fusion"));
        assertEquals(CompanionReservationStatus.INVALID_ARGUMENT, reserve(stored(), "tamework"));
        fresh = CompletableFuture.completedFuture(false);
        assertEquals(CompanionReservationStatus.ERROR, reserve(stored(), "fusion"));
    }

    /** An older version brings a reserved companion out and leaves the entry behind. */
    @Test
    void anEntryLeftBehindByATripOutDoesNotLockTheCompanionAgain() {
        CompanionRecord record = stored();
        reserve(record, "fusion");
        CompanionRecord held = index.get(record.profileId());
        index.update(held.profileId(), held.revision(), b -> b.generation(held.generation() + 1)
                .location(CompanionLocation.live("default", 0, 0, 0)));
        CompanionRecord out = index.get(record.profileId());
        index.update(out.profileId(), out.revision(), b -> b.generation(out.generation() + 1)
                .location(CompanionLocation.stored(StoredReason.ROSTER)));

        assertNull(reservations.reservation(record.profileId()));
        assertEquals(RestoreRules.Verdict.ALLOWED, recover(record));
        assertEquals(CompanionReservationStatus.APPLIED, reserve(record, "expedition"));
    }

    @Test
    void aCompanionStoredByItsOwnerMeanwhileIsReservedWhereItIs() {
        CompanionRecord live = insert(CompanionLocation.live("default", 0, 0, 0));
        fresh = new CompletableFuture<>();
        CompletableFuture<CompanionReservationResult> pending =
                reservations.reserve(live.profileId(), "fusion", null);
        snapshot = new SnapshotEnvelope(live.profileId(), CompanionSnapshots.FORMAT, 4, ENTITY);
        assertEquals(StoreFlow.Result.STORED, store.store(live.profileId(), StoredReason.ROSTER, 0L).join());

        fresh.complete(true);

        assertEquals(CompanionReservationStatus.APPLIED, pending.join().status());
        assertEquals(RestoreRules.Verdict.RESERVED, recover(live));
    }
}
