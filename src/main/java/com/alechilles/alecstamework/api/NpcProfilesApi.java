package com.alechilles.alecstamework.api;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public interface NpcProfilesApi {
    Optional<String> resolveProfileId(UUID npcUuid);

    Optional<NpcProfileView> getByProfileId(String profileId);

    Optional<NpcProfileView> getByNpcUuid(UUID npcUuid);

    Optional<String> getActiveSnapshot(String profileId, String snapshotType);

    Set<String> listActiveSnapshotTypes(String profileId);

    /**
     * Reads one bounded page of owner-scoped durable trait snapshots.
     *
     * <p>An empty optional means this API implementation cannot provide the
     * read. Rows with {@link OwnedTraitSnapshot#traitDataAvailable()} false
     * are still owned profiles, but have no valid saved trait presentation.
     * The saved snapshot timestamp is exposed so callers can present its
     * freshness without consulting a live NPC.</p>
     *
     * <p>The built-in implementation requires a non-null owner, offset >= 0,
     * and limit 1..64. Rows are ordered by profile ID. Captured and stored
     * companions are included; released and dead companions are excluded.
     * Ownership is checked again after asynchronous storage reads. Completion
     * can run off the world thread; revalidate the player on the original
     * world before updating UI.</p>
     */
    default CompletionStage<Optional<List<OwnedTraitSnapshot>>>
    getOwnedTraitSnapshots(UUID ownerUuid, int offset, int limit) {
        return CompletableFuture.completedFuture(Optional.empty());
    }

    /**
     * Holds a stored companion for your mod: an expedition, a daycare, a trade listing, the original of a
     * fusion. Its owner keeps it, sees it as reserved and cannot summon, recover or abandon it until
     * {@link #unreserve}. A companion that is out in the world is stored and reserved in one step.
     *
     * <p>Works for bonded and regular companions, in storage or out in the world. The companion keeps its
     * state, still counts toward its owner's owned limits, and does not count as out. XP, level, role and
     * profile data calls still work on it. There is no time limit: a mod that wants one keeps its own timer.
     * The hold survives restarts and moves with the companion between the servers of a network.</p>
     *
     * <p>Check {@link TameworkApiCapability#COMPANION_RESERVATION} first. May be called from any thread. The
     * future never fails and completes once the change is saved, possibly on another thread; go back to the
     * world thread before you touch the world.</p>
     *
     * @param namespace your mod's own id, by the rules of {@link ProfileDataApi}. Only this namespace can end
     *                  the hold. It is not checked against the calling plugin.
     * @param reasonKey your translation key for what the owner sees, such as "On an expedition"; null, or a key
     *                  that does not resolve, shows Tamework's own "Reserved"
     * @return {@code APPLIED}, also when your mod already holds it, and then with the new reason;
     *         {@code RESERVED_BY_OTHER} when another mod does; see {@link CompanionReservationStatus} for the rest
     */
    @Nonnull
    default CompletableFuture<CompanionReservationResult> reserve(String profileId, String namespace,
                                                                  @Nullable String reasonKey) {
        return reservationUnavailable();
    }

    /**
     * Ends your mod's hold. The companion stays stored, and its owner can bring it out as usual.
     *
     * @return {@code APPLIED}, also when nothing holds it; {@code RESERVED_BY_OTHER} when another mod does
     */
    @Nonnull
    default CompletableFuture<CompanionReservationResult> unreserve(String profileId, String namespace) {
        return reservationUnavailable();
    }

    /** The hold on a companion, from any thread; empty when it is not reserved. */
    @Nonnull
    default Optional<CompanionReservation> reservation(String profileId) {
        return Optional.empty();
    }

    private static CompletableFuture<CompanionReservationResult> reservationUnavailable() {
        return CompletableFuture.completedFuture(new CompanionReservationResult(
                CompanionReservationStatus.UNSUPPORTED, "Companion reservations are not available.", null));
    }
}

