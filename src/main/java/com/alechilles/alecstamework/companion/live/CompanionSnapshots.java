package com.alechilles.alecstamework.companion.live;

import com.alechilles.alecstamework.companion.store.SnapshotEnvelope;
import com.alechilles.alecstamework.npc.progression.AnimalProgressionClock;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.bson.BsonDocument;
import org.bson.BsonDouble;
import org.bson.BsonInt64;
import org.bson.BsonString;

/**
 * Full-entity snapshots of companion bodies (spec 6.5). Runs on the body's world thread.
 * Each call builds a fresh top-level document, so a later capture never overwrites a queued
 * one. Data of unregistered third-party components may still share nested documents with the
 * live entity (engine behavior), so treat a snapshot's data as read-only. The readers below
 * expect {@link #FORMAT}; check the envelope's format before calling them.
 */
public final class CompanionSnapshots {
    public static final int FORMAT = 1;
    private static final String NEW_FORM = "NewForm";
    private static final String HEALTH_PERCENT = "HealthPercent";
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    private final Function<Holder<EntityStore>, BsonDocument> serializer;
    @Nullable private final SnapshotProgressionClock.OwnerClock ownerClock;

    /** Snapshots that record no owner clock reading (tests). */
    public CompanionSnapshots(@Nonnull Function<Holder<EntityStore>, BsonDocument> serializer) {
        this(serializer, null);
    }

    public CompanionSnapshots(@Nonnull Function<Holder<EntityStore>, BsonDocument> serializer,
                              @Nullable SnapshotProgressionClock.OwnerClock ownerClock) {
        this.serializer = Objects.requireNonNull(serializer, "serializer");
        this.ownerClock = ownerClock;
    }

    /** Snapshots of bodies that stay in a world (unload saves, recalls, coops): growth goes on as before. */
    @Nonnull
    public static CompanionSnapshots production() {
        return new CompanionSnapshots(EntityStore.REGISTRY::serialize);
    }

    /**
     * Snapshots of bodies leaving the world (capture into an item, store, death, loss): they record the owner's
     * progression clock, so growth pauses until the companion is restored, on any server.
     */
    @Nonnull
    public static CompanionSnapshots leavingWorld() {
        return new CompanionSnapshots(EntityStore.REGISTRY::serialize, AnimalProgressionClock.get()::current);
    }

    /**
     * Returns the snapshot, or null when the entity could not be copied or serialized
     * (logged as WARN with the profile id). {@code worldGameTimeMs} is the source world's game
     * time, kept so phase 3 can re-base alarms after a cross-world respawn. The owner's progression
     * clock is recorded too ({@link SnapshotProgressionClock}), so growth pauses until the restore.
     */
    @Nullable
    public SnapshotEnvelope capture(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store,
                                    @Nonnull UUID profileId, long generation,
                                    @Nonnull String worldName, long worldGameTimeMs) {
        try {
            Holder<EntityStore> copy = store.copySerializableEntity(ref);
            BsonDocument entity = serializer.apply(copy);
            BsonDocument data = new BsonDocument("Entity", entity)
                    .append("World", new BsonString(worldName))
                    .append("GameTimeMs", new BsonInt64(worldGameTimeMs));
            if (ownerClock != null) {
                SnapshotProgressionClock.withReading(data, entity, ownerClock);
            }
            return new SnapshotEnvelope(profileId, FORMAT, generation, data);
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.at(Level.WARNING).withCause(failure).log("Companion snapshot failed for profile %s", profileId);
            return null;
        }
    }

    @Nonnull
    public static BsonDocument entity(@Nonnull SnapshotEnvelope envelope) {
        return envelope.data().getDocument("Entity");
    }

    @Nonnull
    public static String world(@Nonnull SnapshotEnvelope envelope) {
        return envelope.data().getString("World").getValue();
    }

    public static long gameTimeMs(@Nonnull SnapshotEnvelope envelope) {
        return envelope.data().get("GameTimeMs").asNumber().longValue();
    }

    /**
     * The mark of a companion whose role was changed while it was stored: its saved model is still the old one.
     * The snapshot taken of the restored body has no mark, so the new form is set up once.
     *
     * @param healthPercent the health to come back with, or null to leave it as saved
     */
    public record NewForm(@Nullable Double healthPercent) {
    }

    /** The snapshot with {@code entity}, marked as a {@link NewForm}. */
    @Nonnull
    public static SnapshotEnvelope withNewForm(@Nonnull SnapshotEnvelope envelope, @Nonnull BsonDocument entity,
                                               @Nullable Double healthPercent) {
        BsonDocument data = envelope.data().clone();
        data.put("Entity", entity);
        data.put(NEW_FORM, healthPercent == null ? new BsonDocument()
                : new BsonDocument(HEALTH_PERCENT, new BsonDouble(healthPercent)));
        return new SnapshotEnvelope(envelope.profileId(), envelope.format(), envelope.generation(), data);
    }

    /** The snapshot's mark, or null when its body comes back in the form it was saved in. */
    @Nullable
    public static NewForm newForm(@Nonnull SnapshotEnvelope envelope) {
        if (!envelope.data().isDocument(NEW_FORM)) {
            return null;
        }
        BsonDocument mark = envelope.data().getDocument(NEW_FORM);
        return new NewForm(mark.isNumber(HEALTH_PERCENT) ? mark.getNumber(HEALTH_PERCENT).doubleValue() : null);
    }
}
