package com.alechilles.alecstamework.companion.flow;

import com.alechilles.alecstamework.api.CompanionReservation;
import com.alechilles.alecstamework.api.CompanionReservationResult;
import com.alechilles.alecstamework.api.CompanionReservationStatus;
import com.alechilles.alecstamework.companion.index.CompanionIndex;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.index.CompanionReservationEntry;
import com.alechilles.alecstamework.companion.index.ExtensionEntries;
import com.alechilles.alecstamework.companion.index.ExtensionEntry;
import com.alechilles.alecstamework.companion.index.LocationKind;
import com.alechilles.alecstamework.companion.index.StoredReason;
import com.hypixel.hytale.logger.HytaleLogger;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Lets one mod hold a stored companion, so its owner keeps it but cannot bring it out or abandon it.
 * A companion that is out is stored and reserved in one commit, so nothing can happen in between.
 * {@link RestoreRules} and the bonded abandon refuse a reserved companion.
 *
 * <p>May be called from any thread and never blocks. The futures never fail; they complete once the
 * owner file is written, and a failed write undoes the change.</p>
 */
public final class CompanionReservations {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    /** Each lost race means another change to the same companion succeeded, so a few tries are enough. */
    private static final int ATTEMPTS = 5;

    /** Stores a companion and writes the hold in the same commit; {@link StoreFlow#storeReserved} in production. */
    @FunctionalInterface
    public interface ReservedStore {
        @Nonnull
        CompletableFuture<StoreFlow.Result> store(@Nonnull UUID profileId, @Nonnull StoredReason reason,
                                                  @Nonnull StoreFlow.Hold hold);
    }

    private final CompanionIndex index;
    private final Function<UUID, CompletableFuture<Void>> flush;
    private final ReservedStore store;
    private final Function<UUID, CompletableFuture<Boolean>> refresh;
    private final LongSupplier clock;

    /**
     * @param flush   writes an owner's file to disk; {@code CompanionWriter::flushNow}
     * @param refresh completes true once this server's copy is the network's latest; {@code PortableSync::refresh}
     * @param clock   wall clock
     */
    public CompanionReservations(@Nonnull CompanionIndex index, @Nonnull Function<UUID, CompletableFuture<Void>> flush,
                                 @Nonnull ReservedStore store,
                                 @Nonnull Function<UUID, CompletableFuture<Boolean>> refresh,
                                 @Nonnull LongSupplier clock) {
        this.index = Objects.requireNonNull(index, "index");
        this.flush = Objects.requireNonNull(flush, "flush");
        this.store = Objects.requireNonNull(store, "store");
        this.refresh = Objects.requireNonNull(refresh, "refresh");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Reserves the companion for {@code namespace}, storing it first when it is out. */
    @Nonnull
    public CompletableFuture<CompanionReservationResult> reserve(@Nonnull UUID profileId, @Nullable String namespace,
                                                                 @Nullable String reasonKey) {
        if (!ExtensionEntries.publicNamespace(namespace)) {
            return done(CompanionReservationStatus.INVALID_ARGUMENT, "The namespace is not valid.", null);
        }
        String holder = namespace.trim();
        String reason = reasonKey == null || reasonKey.isBlank() ? null : reasonKey.trim();
        return current(profileId, () -> reserve(profileId, holder, reason, ATTEMPTS));
    }

    /** Ends the hold of {@code namespace}. The companion stays stored. */
    @Nonnull
    public CompletableFuture<CompanionReservationResult> unreserve(@Nonnull UUID profileId, @Nullable String namespace) {
        if (!ExtensionEntries.publicNamespace(namespace)) {
            return done(CompanionReservationStatus.INVALID_ARGUMENT, "The namespace is not valid.", null);
        }
        String holder = namespace.trim();
        return current(profileId, () -> unreserve(profileId, holder, ATTEMPTS));
    }

    /** Ends the hold of whichever mod has it, for an admin. */
    @Nonnull
    public CompletableFuture<CompanionReservationResult> unreserveAny(@Nonnull UUID profileId) {
        return current(profileId, () -> unreserve(profileId, null, ATTEMPTS));
    }

    /** The hold on the companion, or null. */
    @Nullable
    public CompanionReservation reservation(@Nonnull UUID profileId) {
        CompanionRecord record = index.get(profileId);
        return record == null ? null : of(record);
    }

    /** Runs {@code change} on the network's latest copy, and turns any failure into an ERROR result. */
    private CompletableFuture<CompanionReservationResult> current(
            UUID profileId, Supplier<CompletableFuture<CompanionReservationResult>> change) {
        CompletableFuture<Boolean> latest;
        try {
            latest = refresh.apply(profileId);
        } catch (RuntimeException failure) {
            latest = CompletableFuture.failedFuture(failure);
        }
        return latest.thenCompose(fresh -> Boolean.TRUE.equals(fresh) ? change.get()
                : done(CompanionReservationStatus.ERROR, "The network's copy could not be read.", null))
                .exceptionally(failure -> {
                    LOGGER.at(Level.WARNING).withCause(failure)
                            .log("Could not change the reservation of companion %s", profileId);
                    return result(CompanionReservationStatus.ERROR, "The change failed.", null);
                });
    }

    private CompletableFuture<CompanionReservationResult> reserve(UUID profileId, String holder,
                                                                  @Nullable String reason, int attempts) {
        CompanionRecord record = index.get(profileId);
        if (record == null || record.location().kind() == LocationKind.RELEASED) {
            return notFound();
        }
        if (attempts <= 0) {
            return done(CompanionReservationStatus.ERROR, "The companion kept changing.", record);
        }
        CompanionReservationEntry held = CompanionReservationEntry.of(record);
        if (held != null && !held.namespace().equals(holder)) {
            return heldByOther(record);
        }
        LocationKind kind = record.location().kind();
        if (kind == LocationKind.LIVE) {
            StoredReason stored = record.bonded() ? StoredReason.BONDED
                    : record.summonedUntilMs() != 0L ? StoredReason.TIMED : StoredReason.ROSTER;
            return store.store(profileId, stored, new StoreFlow.Hold(holder, reason, clock.getAsLong()))
                    .thenCompose(result -> switch (result) {
                        case STORED -> done(CompanionReservationStatus.APPLIED, "Stored and reserved.",
                                index.get(profileId));
                        case NO_SNAPSHOT -> done(CompanionReservationStatus.NOT_STORABLE,
                                "The companion has no saved state to store.", null);
                        case COMMIT_FAILED -> done(CompanionReservationStatus.ERROR,
                                "The companion could not be stored.", null);
                        // Something else changed it first: look again at where it is now.
                        case CONFLICT, NOT_FOUND, NOT_LIVE -> reserve(profileId, holder, reason, attempts - 1);
                    });
        }
        if (kind != LocationKind.STORED && !(kind == LocationKind.LOST && record.bonded())) {
            return done(CompanionReservationStatus.UNSUPPORTED,
                    "A companion that is " + kind + " cannot be reserved.", record);
        }
        CompanionReservationEntry wanted = new CompanionReservationEntry(holder, reason,
                held == null ? clock.getAsLong() : held.reservedAtMs(), record.generation());
        ExtensionEntry before = record.extensions().get(CompanionReservationEntry.KEY);
        return write(record, wanted.equals(held) ? before : wanted.toEntry(before), "Reserved.",
                () -> reserve(profileId, holder, reason, attempts - 1));
    }

    /** {@code holder} is null to end any mod's hold. */
    private CompletableFuture<CompanionReservationResult> unreserve(UUID profileId, @Nullable String holder,
                                                                    int attempts) {
        CompanionRecord record = index.get(profileId);
        if (record == null || record.location().kind() == LocationKind.RELEASED) {
            return notFound();
        }
        if (attempts <= 0) {
            return done(CompanionReservationStatus.ERROR, "The companion kept changing.", record);
        }
        CompanionReservationEntry held = CompanionReservationEntry.of(record);
        if (held != null && holder != null && !held.namespace().equals(holder)) {
            return heldByOther(record);
        }
        return write(record, null, "Not reserved.", () -> unreserve(profileId, holder, attempts - 1));
    }

    /**
     * Writes the entry on the record as it was read, saves the owner file, and puts the old entry back
     * when that fails. An entry that is already the wanted one is only saved.
     */
    private CompletableFuture<CompanionReservationResult> write(
            CompanionRecord record, @Nullable ExtensionEntry wanted, String message,
            Supplier<CompletableFuture<CompanionReservationResult>> again) {
        UUID profileId = record.profileId();
        ExtensionEntry before = record.extensions().get(CompanionReservationEntry.KEY);
        boolean changes = !Objects.equals(before, wanted);
        if (changes && !index.update(profileId, record.revision(),
                b -> b.extension(CompanionReservationEntry.KEY, wanted)).applied()) {
            return again.get();
        }
        CompletableFuture<Void> flushed;
        try {
            flushed = flush.apply(record.ownerUuid());
        } catch (RuntimeException failure) {
            flushed = CompletableFuture.failedFuture(failure);
        }
        return flushed.handle((ignored, failure) -> {
            if (failure != null && changes) {
                index.atomically(() -> {
                    CompanionRecord now = index.get(profileId);
                    if (now != null && Objects.equals(wanted, now.extensions().get(CompanionReservationEntry.KEY))) {
                        index.update(profileId, now.revision(),
                                b -> b.extension(CompanionReservationEntry.KEY, before));
                    }
                    return null;
                });
            }
            CompanionRecord now = index.get(profileId);
            // A repeated call shares the first caller's entry, which a failed write takes back.
            boolean saved = failure == null && now != null
                    && Objects.equals(wanted, now.extensions().get(CompanionReservationEntry.KEY));
            return result(saved ? CompanionReservationStatus.APPLIED : CompanionReservationStatus.ERROR,
                    saved ? message : "The change was not saved.", now);
        });
    }

    private static CompletableFuture<CompanionReservationResult> notFound() {
        return done(CompanionReservationStatus.NOT_FOUND, "No companion has this profile id.", null);
    }

    private static CompletableFuture<CompanionReservationResult> heldByOther(CompanionRecord record) {
        return done(CompanionReservationStatus.RESERVED_BY_OTHER, "Another mod holds the companion.", record);
    }

    private static CompletableFuture<CompanionReservationResult> done(
            CompanionReservationStatus status, String message, @Nullable CompanionRecord record) {
        return CompletableFuture.completedFuture(result(status, message, record));
    }

    private static CompanionReservationResult result(CompanionReservationStatus status, String message,
                                                     @Nullable CompanionRecord record) {
        return new CompanionReservationResult(status, message, record == null ? null : of(record));
    }

    /** The hold on {@code record} now, or null. */
    @Nullable
    public static CompanionReservation of(@Nonnull CompanionRecord record) {
        CompanionReservationEntry held = CompanionReservationEntry.of(record);
        return held == null ? null
                : new CompanionReservation(held.namespace(), held.reasonKey(), held.reservedAtMs());
    }
}
