package com.alechilles.alecstamework.companion.leveling;

import com.alechilles.alecstamework.api.CompanionLevelingResult;
import com.alechilles.alecstamework.api.ProgressionMutationStatus;
import com.alechilles.alecstamework.companion.bonded.BondedTalentUpdates;
import com.alechilles.alecstamework.companion.index.CompanionIndex;
import com.alechilles.alecstamework.companion.index.CompanionLocation;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.index.StoredReason;
import com.alechilles.alecstamework.companion.leveling.CompanionLevelingUpdates.Change;
import com.alechilles.alecstamework.companion.live.CompanionSnapshots;
import com.alechilles.alecstamework.companion.store.SnapshotEnvelope;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.npc.components.TameworkLevelingComponent;
import com.alechilles.alecstamework.npc.components.TameworkTalentsComponent;
import com.hypixel.hytale.codec.EmptyExtraInfo;
import com.hypixel.hytale.codec.ExtraInfo;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bson.BsonDocument;
import org.bson.BsonInt64;
import org.bson.BsonString;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** XP awards and level changes on companions that may move between a body and a snapshot meanwhile. */
class CompanionLevelingUpdatesTest {
    private static final String ROLE = "Test_Companion";

    private final CompanionIndex index = new CompanionIndex(() -> 1_000_000L, (b, a) -> { });
    private final TwLevelingConfig curve = curve();
    private final List<Change> liveChanges = new ArrayList<>();
    /** What is saved for the one companion; queued snapshots replace it, as the writer's do. */
    private SnapshotEnvelope saved;
    private CompletableFuture<SnapshotEnvelope> heldRead;
    private boolean loaded;
    private final CompanionLevelingUpdates updates = new CompanionLevelingUpdates(index, id -> {
        CompletableFuture<SnapshotEnvelope> held = heldRead;
        heldRead = null;
        return held != null ? held : CompletableFuture.completedFuture(saved);
    }, snapshot -> saved = snapshot, (id, change) -> {
        if (!loaded) {
            return null;
        }
        liveChanges.add(change);
        return CompletableFuture.completedFuture(
                new CompanionLevelingResult(ProgressionMutationStatus.APPLIED, "", null, null, false));
    }, role -> curve, role -> null);

    /** 100 XP a level, 20 levels. */
    private static TwLevelingConfig curve() {
        TwLevelingConfig config = TwLevelingConfig.CODEC.decode(BsonDocument.parse(
                "{\"Enabled\":true,\"Levels\":{\"MaxLevel\":20,\"BaseXp\":100.0,\"GrowthFactor\":1.0}}"), new ExtraInfo());
        try {
            Field id = TwLevelingConfig.class.getDeclaredField("id");
            id.setAccessible(true);
            id.set(config, "test-leveling");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        return config;
    }

    /** A stored companion halfway through level 5 that has spent {@code points} talent points. */
    private UUID store(int points) {
        CompanionRecord record = CompanionRecord.builder(UUID.randomUUID(), ROLE,
                CompanionLocation.stored(StoredReason.BONDED)).ownerUuid(UUID.randomUUID()).generation(4).build();
        index.insert(record);
        String[] bought = points == 0 ? new String[0] : new String[] {"swift"};
        BsonDocument components = new BsonDocument("TameworkLeveling", TameworkLevelingComponent.CODEC.encode(
                new TameworkLevelingComponent("test-leveling", 5, 50.0, 450.0, 77L), EmptyExtraInfo.EMPTY))
                .append("TameworkTalents", TameworkTalentsComponent.CODEC.encode(
                        new TameworkTalentsComponent("tree", points, bought, 1), EmptyExtraInfo.EMPTY))
                .append("NPCComponent", new BsonDocument("RoleName", new BsonString(ROLE)));
        saved = new SnapshotEnvelope(record.profileId(), CompanionSnapshots.FORMAT, 4,
                new BsonDocument("Entity", new BsonDocument("Components", components))
                        .append("World", new BsonString("default")).append("GameTimeMs", new BsonInt64(0)));
        return record.profileId();
    }

    private BondedTalentUpdates.Stored state() {
        return BondedTalentUpdates.decode(saved);
    }

    @Test
    void xpForAStoredCompanionIsInItsSnapshotAndSummary() {
        UUID id = store(1);

        CompanionLevelingResult result = updates.apply(id, new Change.AwardXp(175.0)).join();

        assertTrue(result.applied());
        assertEquals(5, result.before().level());
        assertEquals(7, result.after().level());
        assertEquals(25.0, result.after().currentXp(), 0.001);
        assertEquals(625.0, state().leveling().getTotalXp(), 0.001);
        assertEquals(77L, state().leveling().getLastFeedXpAwardedAtMs());
        assertEquals(1, state().talents().getSpentPoints());
        assertEquals(ROLE, CompanionSnapshots.entity(saved).getDocument("Components")
                .getDocument("NPCComponent").getString("RoleName").getValue());
        assertEquals(7, index.get(id).summary().level());
        assertEquals(625.0, index.get(id).summary().totalXp(), 0.001);
    }

    @Test
    void twoAwardsAtOnceBothCount() {
        UUID id = store(0);
        CompletableFuture<SnapshotEnvelope> slowRead = heldRead = new CompletableFuture<>();
        SnapshotEnvelope old = saved;

        CompletableFuture<CompanionLevelingResult> first = updates.apply(id, new Change.AwardXp(100.0));
        assertTrue(updates.apply(id, new Change.AwardXp(10.0)).join().applied());
        slowRead.complete(old);

        assertTrue(first.join().applied());
        assertEquals(560.0, state().leveling().getTotalXp(), 0.001);
    }

    @Test
    void aCompanionSummonedMeanwhileGetsTheXpOnItsBodyOnly() {
        UUID id = store(0);
        CompletableFuture<SnapshotEnvelope> slowRead = heldRead = new CompletableFuture<>();
        SnapshotEnvelope old = saved;

        CompletableFuture<CompanionLevelingResult> award = updates.apply(id, new Change.AwardXp(100.0));
        index.update(id, index.get(id).revision(), b -> b.location(CompanionLocation.live("default", 0, 0, 0)));
        loaded = true;
        slowRead.complete(old);

        assertTrue(award.join().applied());
        assertEquals(List.of(new Change.AwardXp(100.0)), liveChanges);
        assertEquals(old, saved);
    }

    @Test
    void aLevelTooLowForItsTalentsRefundsThem() {
        UUID id = store(3);

        CompanionLevelingResult kept = updates.apply(id, new Change.SetLevel(4)).join();
        assertFalse(kept.talentsReset());
        assertEquals(3, state().talents().getSpentPoints());

        CompanionLevelingResult lowered = updates.apply(id, new Change.SetLevel(3)).join();
        assertTrue(lowered.talentsReset());
        assertEquals(200.0, state().leveling().getTotalXp(), 0.001);
        assertEquals(0, state().talents().getSpentPoints());
        assertEquals(0, state().talents().getPurchasedTalentIds().length);
        assertEquals(0, index.get(id).summary().talentPointsSpent());
    }

    @Test
    void whatCannotBeChangedSaysWhyAndChangesNothing() {
        UUID id = store(0);
        SnapshotEnvelope old = saved;
        index.update(id, index.get(id).revision(), b -> b.location(CompanionLocation.live("default", 0, 0, 0)));
        assertEquals(ProgressionMutationStatus.NOT_LOADED, updates.apply(id, new Change.AwardXp(5.0)).join().status());
        assertEquals(ProgressionMutationStatus.NOT_FOUND,
                updates.apply(UUID.randomUUID(), new Change.AwardXp(5.0)).join().status());
        heldRead = CompletableFuture.failedFuture(new java.io.IOException("unreadable"));
        index.update(id, index.get(id).revision(), b -> b.location(CompanionLocation.stored(StoredReason.BONDED)));
        assertEquals(ProgressionMutationStatus.ERROR, updates.apply(id, new Change.AwardXp(5.0)).join().status());
        assertEquals(old, saved);
    }
}
