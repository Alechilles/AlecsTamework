package com.alechilles.alecstamework.companion.admission;

import com.alechilles.alecstamework.companion.index.CompanionLocation;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.index.DomainClaim;
import com.alechilles.alecstamework.companion.index.StoredReason;
import com.alechilles.alecstamework.companion.population.group.PopulationGroupPolicy;
import com.alechilles.alecstamework.companion.population.group.PopulationGroupScope;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CompanionAdmissionTest {
    private final UUID owner = UUID.randomUUID();
    private static final PopulationGroupPolicy DRAGONS =
            new PopulationGroupPolicy("dragons", PopulationGroupScope.GLOBAL, 2, 1, 1);

    private static final CompanionAdmission.Provided NONE = CompanionAdmission.Provided.none();
    private static final String PASTURE = "runeteria:husbandry_deployable";
    private static final String BARN = "runeteria:husbandry_owned";
    private static final CompanionLocation LIVE = CompanionLocation.live("w", 1, 64, 1);

    private static DomainClaim deployable(int weight) {
        return new DomainClaim(PASTURE, weight, false, true);
    }

    private static DomainClaim ownedClaim(int weight) {
        return new DomainClaim(BARN, weight, true, false);
    }

    private static CompanionAdmission.Provided provided(DomainClaim claim, int limit) {
        return new CompanionAdmission.Provided(List.of(claim), Map.of(claim.domainId(), limit));
    }

    private CompanionRecord claiming(CompanionLocation at, DomainClaim... claims) {
        return rec("Cow", at).toBuilder().domainClaims(List.of(claims)).build();
    }

    private CompanionRecord rec(String role, CompanionLocation at) {
        return CompanionRecord.builder(UUID.randomUUID(), role, at).ownerUuid(owner).homeWorld("w").build();
    }

    private CompanionAdmission.Rules rules(int owned, boolean perWorld) {
        return new CompanionAdmission.Rules(owned, perWorld,
                role -> role.startsWith("Dragon") ? List.of(DRAGONS) : List.of());
    }

    @Test
    void aNewCompanionPastTheOwnedLimitIsRefused() {
        List<CompanionRecord> mine = List.of(rec("Sheep", CompanionLocation.item()), rec("Sheep", CompanionLocation.stored(StoredReason.ROSTER)));
        assertEquals(CompanionAdmission.Refusal.OWNED,
                CompanionAdmission.check(mine, null, rec("Sheep", CompanionLocation.live("w", 1, 64, 1)), rules(2, false), NONE));
        assertNull(CompanionAdmission.check(mine, null, rec("Sheep", CompanionLocation.live("w", 1, 64, 1)), rules(3, false), NONE));
    }

    @Test
    void aMoveThatAddsNothingIsAllowedEvenOverALoweredLimit() {
        CompanionRecord stored = rec("Sheep", CompanionLocation.stored(StoredReason.ROSTER));
        List<CompanionRecord> mine = List.of(stored, rec("Sheep", CompanionLocation.item()), rec("Sheep", CompanionLocation.item()));
        CompanionRecord summoned = stored.toBuilder().location(CompanionLocation.live("w", 1, 64, 1)).build();
        assertNull(CompanionAdmission.check(mine, stored, summoned, rules(1, false), NONE));
    }

    @Test
    void aCompanionThatHasBeenInNoWorldEntersItsFirstWorldLikeOneThatWasTamedThere() {
        // A provisioned or granted companion has no home world until its first summon. The owner
        // is over a per-world limit that was lowered, as a captured companion's owner can be.
        CompanionRecord captured = rec("Sheep", CompanionLocation.stored(StoredReason.BONDED));
        CompanionRecord provisioned = CompanionRecord.builder(UUID.randomUUID(), "Sheep",
                CompanionLocation.stored(StoredReason.PROVISIONED)).ownerUuid(owner).build();
        CompanionRecord dead = CompanionRecord.builder(UUID.randomUUID(), "Dragon_Fire",
                CompanionLocation.dead("UNKNOWN")).ownerUuid(owner).build();
        List<CompanionRecord> mine = List.of(captured, provisioned, dead,
                rec("Sheep", CompanionLocation.live("w", 1, 64, 1)), rec("Dragon_Ice", CompanionLocation.item()));
        PopulationGroupPolicy perWorld = new PopulationGroupPolicy("dragons", PopulationGroupScope.PER_WORLD, 1, 0, 1);
        CompanionAdmission.Rules rules = new CompanionAdmission.Rules(1, true,
                role -> role.startsWith("Dragon") ? List.of(perWorld) : List.of());

        for (CompanionRecord stored : List.of(captured, provisioned, dead)) {
            CompanionRecord summoned = stored.toBuilder().location(CompanionLocation.live("w", 1, 64, 1)).build();
            assertNull(CompanionAdmission.check(mine, stored, summoned, rules, NONE), stored.location().toString());
        }
        // A companion that has a home counts there, so another world's limit still applies to it.
        CompanionRecord elsewhere = captured.toBuilder().location(CompanionLocation.live("other", 1, 64, 1)).build();
        List<CompanionRecord> withOther = List.of(captured, rec("Sheep", CompanionLocation.live("other", 1, 64, 1)));
        assertEquals(CompanionAdmission.Refusal.OWNED,
                CompanionAdmission.check(withOther, captured, elsewhere, rules, NONE));
    }

    @Test
    void perWorldOwnedLimitsCountOnlyThatWorld() {
        List<CompanionRecord> mine = List.of(rec("Sheep", CompanionLocation.live("other", 1, 64, 1)));
        assertNull(CompanionAdmission.check(mine, null, rec("Sheep", CompanionLocation.live("w", 1, 64, 1)), rules(1, true), NONE));
        assertEquals(CompanionAdmission.Refusal.OWNED,
                CompanionAdmission.check(mine, null, rec("Sheep", CompanionLocation.live("other", 1, 64, 1)), rules(1, true), NONE));
    }

    @Test
    void groupLimitsCountOnlyTheirGroupAndActiveCountsOnlyLive() {
        CompanionRecord storedDragon = rec("Dragon_Fire", CompanionLocation.stored(StoredReason.ROSTER));
        List<CompanionRecord> mine = List.of(rec("Dragon_Ice", CompanionLocation.live("w", 1, 64, 1)), storedDragon,
                rec("Sheep", CompanionLocation.live("w", 1, 64, 1)));
        assertEquals(CompanionAdmission.Refusal.GROUP_OWNED,
                CompanionAdmission.check(mine, null, rec("Dragon_Ice", CompanionLocation.item()), rules(0, false), NONE));
        CompanionRecord summoned = storedDragon.toBuilder().location(CompanionLocation.live("w", 1, 64, 1)).build();
        assertEquals(CompanionAdmission.Refusal.GROUP_DEPLOYED, CompanionAdmission.check(mine, storedDragon, summoned, rules(0, false), NONE));
    }

    @Test
    void aDeployableClaimCountsTheWeightsOfTheOwnersDeployedRecords() {
        List<CompanionRecord> mine = List.of(
                claiming(LIVE, deployable(2)),
                claiming(CompanionLocation.stored(StoredReason.ROSTER), deployable(5)),
                rec("Sheep", LIVE));
        CompanionRecord tamed = rec("Cow", LIVE);

        assertNull(CompanionAdmission.check(mine, null, tamed, rules(0, false), provided(deployable(1), 3)));
        assertEquals(CompanionAdmission.Refusal.PROVIDER_DENIED,
                CompanionAdmission.check(mine, null, tamed, rules(0, false), provided(deployable(2), 3)));
        assertEquals(new CompanionAdmission.DomainRefusal(PASTURE, "tamework.ui.population.deployedLimit"),
                CompanionAdmission.checkDomains(mine, null, tamed, provided(deployable(2), 3)));
    }

    @Test
    void aDeployableClaimIsCheckedWhenTheRecordBecomesLiveNotWhileItStaysLiveOrStored() {
        CompanionRecord stored = claiming(CompanionLocation.stored(StoredReason.ROSTER), deployable(1));
        CompanionRecord live = stored.toBuilder().location(LIVE).build();
        CompanionRecord other = claiming(LIVE, deployable(1));
        CompanionAdmission.Provided full = provided(deployable(1), 1);

        assertEquals(CompanionAdmission.Refusal.PROVIDER_DENIED,
                CompanionAdmission.check(List.of(stored, other), stored, live, rules(0, false), full));
        assertNull(CompanionAdmission.check(List.of(live, other), live,
                live.toBuilder().location(CompanionLocation.live("w", 5, 0, 5)).build(), rules(0, false), full));
        assertNull(CompanionAdmission.check(List.of(other), null,
                rec("Cow", CompanionLocation.item()), rules(0, false), full));
    }

    @Test
    void anOwnedClaimCountsStoredRecordsAndIsCheckedForANewOwnerOnly() {
        CompanionRecord stored = claiming(CompanionLocation.stored(StoredReason.ROSTER), ownedClaim(1));
        List<CompanionRecord> mine = List.of(stored);
        CompanionAdmission.Provided full = provided(ownedClaim(1), 1);

        assertEquals(new CompanionAdmission.DomainRefusal(BARN, "tamework.ui.population.ownedLimit"),
                CompanionAdmission.checkDomains(mine, null, rec("Cow", CompanionLocation.item()), full));
        assertNull(CompanionAdmission.check(mine, stored, stored.toBuilder().location(LIVE).build(),
                rules(0, false), full));

        CompanionRecord theirs = claiming(LIVE, ownedClaim(1)).toBuilder().ownerUuid(UUID.randomUUID()).build();
        assertEquals(CompanionAdmission.Refusal.PROVIDER_DENIED, CompanionAdmission.check(mine, theirs,
                theirs.toBuilder().ownerUuid(owner).build(), rules(0, false), full));
    }

    @Test
    void aDomainLimitOfZeroAdmitsNothingAndAClaimWithoutALimitIsRefused() {
        CompanionRecord tamed = rec("Cow", LIVE);

        assertEquals(CompanionAdmission.Refusal.PROVIDER_DENIED,
                CompanionAdmission.check(List.of(), null, tamed, rules(0, false), provided(deployable(1), 0)));
        assertEquals(CompanionAdmission.Refusal.PROVIDER_DENIED,
                CompanionAdmission.check(List.of(), null, tamed, rules(0, false),
                        new CompanionAdmission.Provided(List.of(deployable(1)), Map.of())));
    }

    @Test
    void aRecordThatAlreadyHoldsTheClaimIsCheckedOnlyWhenItsWeightGrows() {
        CompanionRecord mine = claiming(LIVE, deployable(2));
        CompanionRecord other = claiming(LIVE, deployable(2));
        CompanionRecord moved = mine.toBuilder().location(CompanionLocation.live("w", 9, 0, 9)).build();
        List<CompanionRecord> all = List.of(mine, other);

        // The owner is already over a lowered limit: the same or a smaller weight adds nothing.
        assertNull(CompanionAdmission.check(all, mine, moved, rules(0, false), provided(deployable(2), 3)));
        assertNull(CompanionAdmission.check(all, mine, moved, rules(0, false), provided(deployable(1), 3)));
        assertEquals(CompanionAdmission.Refusal.PROVIDER_DENIED,
                CompanionAdmission.check(all, mine, moved, rules(0, false), provided(deployable(3), 4)));
        assertNull(CompanionAdmission.check(all, mine, moved, rules(0, false), provided(deployable(3), 5)));
    }

    // --- The per-player deployed limit ---

    private static CompanionAdmission.Rules limits(int owned, int deployed, boolean perWorld) {
        return new CompanionAdmission.Rules(owned, deployed, perWorld, role -> List.of());
    }

    private static CompanionRecord movedTo(CompanionRecord record, CompanionLocation at) {
        return record.toBuilder().location(at).build();
    }

    @Test
    void atTheDeployedLimitNothingMoreIsPutOutInTheWorldButCapturesAndStoresPass() {
        CompanionRecord out = rec("Sheep", LIVE);
        CompanionRecord stored = rec("Sheep", CompanionLocation.stored(StoredReason.ROSTER));
        CompanionRecord inItem = rec("Sheep", CompanionLocation.item());
        CompanionRecord dead = rec("Sheep", CompanionLocation.dead("UNKNOWN"));
        CompanionRecord lost = rec("Sheep", CompanionLocation.lost("UNKNOWN"));
        List<CompanionRecord> mine = List.of(out, stored, inItem, dead, lost);
        CompanionAdmission.Rules rules = limits(0, 1, false);

        // A summon, a release from an item, a revive and a recover.
        for (CompanionRecord before : List.of(stored, inItem, dead, lost)) {
            assertEquals(CompanionAdmission.Refusal.DEPLOYED,
                    CompanionAdmission.check(mine, before, movedTo(before, LIVE), rules, NONE),
                    before.location().toString());
        }
        assertEquals(CompanionAdmission.Refusal.DEPLOYED,
                CompanionAdmission.check(mine, null, rec("Sheep", LIVE), rules, NONE), "a tame");

        assertNull(CompanionAdmission.check(mine, null, rec("Sheep", CompanionLocation.item()), rules, NONE),
                "a capture into an item");
        assertNull(CompanionAdmission.check(mine, out,
                movedTo(out, CompanionLocation.stored(StoredReason.ROSTER)), rules, NONE), "a store");
        assertNull(CompanionAdmission.check(mine, out,
                movedTo(out, CompanionLocation.live("w", 9, 64, 9)), rules, NONE), "a move of the one that is out");
        assertNull(CompanionAdmission.check(mine, stored, movedTo(stored, LIVE), limits(0, 2, false), NONE));
    }

    @Test
    void atTheOwnedLimitATameOrCaptureIsRefusedButASummonOfAnOwnedCompanionIsNot() {
        CompanionRecord stored = rec("Sheep", CompanionLocation.stored(StoredReason.ROSTER));
        List<CompanionRecord> mine = List.of(stored, rec("Sheep", CompanionLocation.item()));
        CompanionAdmission.Rules rules = limits(2, 0, false);

        assertEquals(CompanionAdmission.Refusal.OWNED,
                CompanionAdmission.check(mine, null, rec("Sheep", LIVE), rules, NONE));
        assertEquals(CompanionAdmission.Refusal.OWNED,
                CompanionAdmission.check(mine, null, rec("Sheep", CompanionLocation.item()), rules, NONE));
        assertNull(CompanionAdmission.check(mine, stored, movedTo(stored, LIVE), rules, NONE));
    }

    /** An import that was never seen may have no body at all, so it holds no place out in the world. */
    @Test
    void anImportNotSeenSinceTheImportCountsAsOwnedButNotAsDeployed() {
        CompanionLocation importedWithoutPosition = CompanionLocation.live("w", 0, 0, 0);
        CompanionRecord unseen = rec("Sheep", importedWithoutPosition);
        CompanionRecord unseenDragon = rec("Dragon_Ice", importedWithoutPosition);
        CompanionRecord stored = rec("Sheep", CompanionLocation.stored(StoredReason.ROSTER));
        CompanionRecord storedDragon = rec("Dragon_Fire", CompanionLocation.stored(StoredReason.ROSTER));
        List<CompanionRecord> mine = List.of(unseen, unseenDragon, stored, storedDragon);

        assertNull(CompanionAdmission.check(mine, stored, movedTo(stored, LIVE), limits(0, 1, false), NONE));
        assertNull(CompanionAdmission.check(mine, storedDragon, movedTo(storedDragon, LIVE), rules(0, false), NONE),
                "the group's deployed limit of 1");
        assertEquals(CompanionAdmission.Refusal.OWNED,
                CompanionAdmission.check(mine, null, rec("Sheep", LIVE), limits(4, 0, false), NONE));

        // The body is matched: the record gets its real position and holds its place from then on.
        CompanionRecord seen = movedTo(unseen, LIVE);
        CompanionRecord seenDragon = movedTo(unseenDragon, LIVE);
        List<CompanionRecord> full = List.of(rec("Sheep", LIVE), unseen, stored);
        assertNull(CompanionAdmission.check(full, unseen, seen, limits(0, 1, false), NONE),
                "matching a body is never refused");
        assertEquals(CompanionAdmission.Refusal.DEPLOYED, CompanionAdmission.check(
                List.of(seen, stored), stored, movedTo(stored, LIVE), limits(0, 1, false), NONE));
        assertEquals(CompanionAdmission.Refusal.GROUP_DEPLOYED, CompanionAdmission.check(
                List.of(seenDragon, storedDragon), storedDragon, movedTo(storedDragon, LIVE), rules(0, false), NONE));
    }

    @Test
    void perWorldDeployedLimitsCountOnlyThatWorld() {
        CompanionLocation other = CompanionLocation.live("other", 1, 64, 1);
        List<CompanionRecord> mine = List.of(rec("Sheep", other));

        assertNull(CompanionAdmission.check(mine, null, rec("Sheep", LIVE), limits(0, 1, true), NONE));
        assertEquals(CompanionAdmission.Refusal.DEPLOYED,
                CompanionAdmission.check(mine, null, rec("Sheep", other), limits(0, 1, true), NONE));
        assertEquals(CompanionAdmission.Refusal.DEPLOYED,
                CompanionAdmission.check(mine, null, rec("Sheep", LIVE), limits(0, 1, false), NONE));
    }

    @Test
    void anUnownedOrReleasedResultIsAlwaysAllowed() {
        CompanionRecord wild = CompanionRecord.builder(UUID.randomUUID(), "Sheep", CompanionLocation.live("w", 1, 64, 1)).build();
        assertNull(CompanionAdmission.check(List.of(), null, wild, rules(0, false), NONE));
    }

    // --- Coop residents hold their deployed slot overnight ---

    private static final CompanionLocation COOP = CompanionLocation.coop("w", 4, 64, 4, 0);

    @Test
    void aCoopResidentKeepsItsDeployedSlotSoItsNightCannotBeUsedToTameMore() {
        CompanionRecord out = rec("Sheep", LIVE);
        CompanionRecord asleep = rec("Chicken", COOP);
        List<CompanionRecord> mine = List.of(out, asleep);

        assertEquals(CompanionAdmission.Refusal.DEPLOYED,
                CompanionAdmission.check(mine, null, rec("Cow", LIVE), limits(0, 2, false), NONE));
        // Its morning release takes back its own slot.
        assertNull(CompanionAdmission.check(mine, asleep, movedTo(asleep, LIVE), limits(0, 2, false), NONE));
        // Walking into the coop at night is never refused.
        assertNull(CompanionAdmission.check(mine, out, movedTo(out, COOP), limits(0, 1, false), NONE));
    }

    /** An owner over the limit with everything asleep could otherwise never get one animal out. */
    @Test
    void anOwnerOverTheLimitStillGetsEveryCoopResidentOut() {
        CompanionRecord asleep = claiming(COOP, deployable(1));
        List<CompanionRecord> mine = List.of(claiming(COOP, deployable(1)), claiming(COOP, deployable(1)), asleep);

        assertNull(CompanionAdmission.check(mine, asleep, movedTo(asleep, LIVE), limits(0, 1, false), NONE));
        assertNull(CompanionAdmission.check(mine, asleep, movedTo(asleep, LIVE), rules(0, false),
                provided(deployable(1), 1)));
        // Another world is another bucket of a per-world limit, so that move is checked.
        List<CompanionRecord> elsewhere = List.of(rec("Cow", CompanionLocation.live("w2", 1, 64, 1)), asleep);
        assertEquals(CompanionAdmission.Refusal.DEPLOYED, CompanionAdmission.check(elsewhere, asleep,
                movedTo(asleep, CompanionLocation.live("w2", 4, 64, 4)), limits(0, 1, true), NONE));
    }

    /** Crating animals, taming more and dropping the crates into coops must not pass the limit. */
    @Test
    void aCaptureItemGoingIntoACoopTakesADeployedSlot() {
        CompanionRecord crated = rec("Chicken", CompanionLocation.item());
        List<CompanionRecord> mine = List.of(claiming(LIVE, deployable(1)), crated);

        assertEquals(CompanionAdmission.Refusal.DEPLOYED,
                CompanionAdmission.check(mine, crated, movedTo(crated, COOP), limits(0, 1, false), NONE));
        assertEquals(CompanionAdmission.Refusal.PROVIDER_DENIED, CompanionAdmission.check(mine, crated,
                movedTo(crated, COOP), rules(0, false), provided(deployable(1), 1)));
        assertNull(CompanionAdmission.check(mine, crated, movedTo(crated, COOP), limits(0, 2, false), NONE));
    }

    @Test
    void aCoopResidentKeepsItsDeployableClaimSoAProviderLimitCountsIt() {
        CompanionRecord asleep = claiming(COOP, deployable(1));
        List<CompanionRecord> mine = List.of(claiming(LIVE, deployable(1)), asleep);
        CompanionAdmission.Provided two = provided(deployable(1), 2);

        assertEquals(CompanionAdmission.Refusal.PROVIDER_DENIED,
                CompanionAdmission.check(mine, null, rec("Cow", LIVE), rules(0, false), two));
        assertNull(CompanionAdmission.check(mine, asleep, movedTo(asleep, LIVE), rules(0, false), two));
    }
}
