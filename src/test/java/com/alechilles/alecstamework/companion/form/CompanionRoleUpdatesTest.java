package com.alechilles.alecstamework.companion.form;

import com.alechilles.alecstamework.api.CompanionRoleChangeResult;
import com.alechilles.alecstamework.api.CompanionRoleChangeStatus;
import com.alechilles.alecstamework.companion.admission.CompanionAdmission;
import com.alechilles.alecstamework.companion.admission.CompanionAdmissionGate;
import com.alechilles.alecstamework.companion.bonded.BondedCompanionPolicy;
import com.alechilles.alecstamework.companion.bonded.BondedTalentUpdates;
import com.alechilles.alecstamework.companion.flow.SnapshotPatch;
import com.alechilles.alecstamework.companion.index.CompanionIndex;
import com.alechilles.alecstamework.companion.index.CompanionLocation;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.index.StoredReason;
import com.alechilles.alecstamework.companion.live.CompanionSnapshots;
import com.alechilles.alecstamework.companion.store.SnapshotEnvelope;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.config.assets.TwTalentConfig;
import com.alechilles.alecstamework.npc.components.TameworkLevelingComponent;
import com.alechilles.alecstamework.npc.components.TameworkLifeStageComponent;
import com.alechilles.alecstamework.npc.components.TameworkTalentsComponent;
import com.hypixel.hytale.codec.EmptyExtraInfo;
import com.hypixel.hytale.codec.ExtraInfo;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bson.BsonDocument;
import org.bson.BsonInt64;
import org.bson.BsonString;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Role changes on companions that may move between a body and a snapshot meanwhile. */
class CompanionRoleUpdatesTest {
    private static final String OLD = "Test_Rookie";
    private static final String NEW = "Test_Champion";
    private static final String STRANGER = "Test_Stranger";
    private static final String ROSTER = "test:roster";

    private final CompanionIndex index = new CompanionIndex(() -> 1_000_000L, (b, a) -> { });
    /** 100 XP a level for the old role, 1000 for the new one. */
    private final Map<String, TwLevelingConfig> curves = Map.of(OLD, curve("rookie", 100), NEW, curve("champion", 1000));
    private final TwTalentConfig newTree = TwTalentConfig.CODEC.decode(BsonDocument.parse("{\"Enabled\":true}"),
            new ExtraInfo());
    private SnapshotEnvelope saved;
    private CompletableFuture<SnapshotEnvelope> heldRead;
    private boolean loaded;
    private boolean groupFull;
    private final CompanionRoleUpdates updates = new CompanionRoleUpdates(index, id -> {
        CompletableFuture<SnapshotEnvelope> held = heldRead;
        heldRead = null;
        return held != null ? held : CompletableFuture.completedFuture(saved);
    }, snapshot -> saved = snapshot,
            (id, form, commit) -> loaded ? CompletableFuture.completedFuture(commit.get()) : null,
            new CompanionRoleUpdates.Rules() {
                @Override
                public CompanionRoleUpdates.Form form(String roleId) {
                    return Set.of(OLD, NEW, STRANGER).contains(roleId)
                            ? new CompanionRoleUpdates.Form(roleId, "name." + roleId, "Icons/" + roleId + ".png") : null;
                }

                @Override
                public TwLevelingConfig leveling(String roleId) {
                    return curves.get(roleId);
                }

                @Override
                public TwTalentConfig talents(String roleId) {
                    return NEW.equals(roleId) ? newTree : null;
                }
            },
            (before, after) -> new CompanionAdmissionGate.Admission(groupFull ? new CompanionAdmissionGate.Denial(
                    CompanionAdmission.Refusal.GROUP_OWNED, "group.full") : null, after),
            (rosterId, roleId) -> !ROSTER.equals(rosterId) ? null : new BondedCompanionPolicy(1L, ROSTER,
                    STRANGER.equals(roleId) ? "test:others" : "test:line", Set.of(roleId), 0, 0, 0L, 0L, null,
                    new BondedCompanionPolicy.FeatureFlags(true, true, true, true, true)));

    private static TwLevelingConfig curve(String id, int xpPerLevel) {
        return named(TwLevelingConfig.CODEC.decode(BsonDocument.parse("{\"Enabled\":true,\"Levels\":{\"MaxLevel\":20,"
                + "\"BaseXp\":" + xpPerLevel + ".0,\"GrowthFactor\":1.0}}"), new ExtraInfo()), id);
    }

    private static <T> T named(T config, String id) {
        try {
            Field field = config.getClass().getDeclaredField("id");
            field.setAccessible(true);
            field.set(config, id);
            return config;
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    CompanionRoleUpdatesTest() {
        named(newTree, "champion-tree");
    }

    private static TameworkLifeStageComponent stage(String stage) {
        TameworkLifeStageComponent component = new TameworkLifeStageComponent();
        component.setStage(stage);
        component.setAdultRoleId(OLD);
        component.setBabyRoleId("Test_Baby");
        return component;
    }

    /** A stored bonded companion halfway through level 5 with one talent. */
    private UUID store(TameworkLifeStageComponent lifeStage) {
        CompanionRecord record = CompanionRecord.builder(UUID.randomUUID(), OLD,
                        CompanionLocation.stored(StoredReason.BONDED)).ownerUuid(UUID.randomUUID()).generation(4)
                .bonded(true).rosterId(ROSTER).build();
        index.insert(record);
        BsonDocument components = new BsonDocument("TameworkLeveling", TameworkLevelingComponent.CODEC.encode(
                new TameworkLevelingComponent("rookie", 5, 50.0, 450.0, 77L), EmptyExtraInfo.EMPTY))
                .append("TameworkTalents", TameworkTalentsComponent.CODEC.encode(
                        new TameworkTalentsComponent("rookie-tree", 1, new String[] {"swift"}, 1), EmptyExtraInfo.EMPTY))
                .append("TameworkLifeStage", TameworkLifeStageComponent.CODEC.encode(lifeStage, EmptyExtraInfo.EMPTY))
                .append("TameworkTraits", new BsonDocument("Kept", new BsonString("yes")))
                .append("NPC", new BsonDocument("RoleName", new BsonString(OLD))
                        .append("ActiveMC", new BsonString("Walk")));
        saved = new SnapshotEnvelope(record.profileId(), CompanionSnapshots.FORMAT, 4,
                new BsonDocument("Entity", new BsonDocument("Components", components))
                        .append("World", new BsonString("default")).append("GameTimeMs", new BsonInt64(0)));
        return record.profileId();
    }

    private BsonDocument components() {
        return CompanionSnapshots.entity(saved).getDocument("Components");
    }

    @Test
    void aStoredCompanionComesBackInItsNewRoleWithItsLevelAndEverythingElse() {
        UUID id = store(stage("Adult"));

        CompanionRoleChangeResult result = updates.apply(id, NEW).join();

        assertEquals(CompanionRoleChangeResult.applied(OLD, NEW, true), result);
        CompanionRecord record = index.get(id);
        assertEquals(NEW, record.roleId());
        assertEquals("name." + NEW, record.summary().nameKey());
        assertEquals("Icons/" + NEW + ".png", record.summary().iconId());
        assertEquals(5, record.summary().level());
        assertEquals(0, record.summary().talentPointsSpent());

        assertEquals(NEW, components().getDocument("NPC").getString("RoleName").getValue());
        assertFalse(components().getDocument("NPC").containsKey("ActiveMC"), "the old role's movement must not return");
        assertEquals("yes", components().getDocument("TameworkTraits").getString("Kept").getValue());
        BondedTalentUpdates.Stored progress = BondedTalentUpdates.decode(saved);
        assertEquals(5, progress.leveling().getLevel());
        assertEquals(4000.0, progress.leveling().getTotalXp(), 0.001, "level 5 on the new role's curve");
        assertEquals(0, progress.talents().getSpentPoints());
        TameworkLifeStageComponent lifeStage = TameworkLifeStageComponent.CODEC.decode(
                SnapshotPatch.lifeStage(CompanionSnapshots.entity(saved)), new ExtraInfo());
        assertEquals(NEW, lifeStage.getAdultRoleId(), "growth would switch it back otherwise");
        assertNull(lifeStage.getBabyRoleId());
        assertTrue(CompanionSnapshots.newForm(saved) != null, "the restore must replace the old model");
    }

    @Test
    void aCompanionSummonedMeanwhileIsChangedOnItsBodyAndItsSnapshotIsLeftAlone() {
        UUID id = store(stage("Adult"));
        SnapshotEnvelope old = saved;
        CompletableFuture<SnapshotEnvelope> slowRead = heldRead = new CompletableFuture<>();

        CompletableFuture<CompanionRoleChangeResult> change = updates.apply(id, NEW);
        index.update(id, index.get(id).revision(), b -> b.location(CompanionLocation.live("default", 0, 0, 0)));
        loaded = true;
        slowRead.complete(old);

        assertTrue(change.join().applied());
        assertEquals(NEW, index.get(id).roleId());
        assertSame(old, saved);
    }

    @Test
    void aFullGroupRefusesWithItsMessageAndChangesNothing() {
        UUID id = store(stage("Adult"));
        SnapshotEnvelope old = saved;
        groupFull = true;

        CompanionRoleChangeResult result = updates.apply(id, NEW).join();

        assertEquals(CompanionRoleChangeStatus.LIMIT_REACHED, result.status());
        assertEquals("group.full", result.messageKey());
        assertUnchanged(id, old);
    }

    @Test
    void growingRiddenAndOutOfFamilyCompanionsAreRefusedAndChangeNothing() {
        UUID growing = store(stage("Adolescent"));
        SnapshotEnvelope old = saved;
        assertEquals(CompanionRoleChangeStatus.UNSUPPORTED, updates.apply(growing, NEW).join().status());
        assertUnchanged(growing, old);

        UUID ridden = store(stage("Adult"));
        components().append("Mount", new BsonDocument());
        old = saved;
        assertEquals(CompanionRoleChangeStatus.UNSUPPORTED, updates.apply(ridden, NEW).join().status());
        assertUnchanged(ridden, old);

        UUID bonded = store(stage("Adult"));
        old = saved;
        assertEquals(CompanionRoleChangeStatus.UNSUPPORTED, updates.apply(bonded, STRANGER).join().status());
        assertUnchanged(bonded, old);
    }

    @Test
    void whatCannotBeChangedSaysWhy() {
        UUID id = store(stage("Adult"));
        SnapshotEnvelope old = saved;

        assertEquals(CompanionRoleChangeStatus.INVALID_ARGUMENT, updates.apply(id, "No_Such_Role").join().status());
        assertEquals(CompanionRoleChangeStatus.INVALID_ARGUMENT, updates.apply(id, null).join().status());
        assertEquals(CompanionRoleChangeStatus.NOT_FOUND, updates.apply(UUID.randomUUID(), NEW).join().status());
        saved = null;
        assertEquals(CompanionRoleChangeStatus.NOT_LOADED, updates.apply(id, NEW).join().status());
        saved = old;
        index.update(id, index.get(id).revision(), b -> b.location(CompanionLocation.live("default", 0, 0, 0)));
        assertEquals(CompanionRoleChangeStatus.NOT_LOADED, updates.apply(id, NEW).join().status());
        assertUnchanged(id, old);
    }

    private void assertUnchanged(UUID id, SnapshotEnvelope old) {
        assertSame(old, saved);
        assertEquals(OLD, index.get(id).roleId());
    }
}
