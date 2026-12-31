package com.alechilles.alecstamework.companion.index;

import java.util.Objects;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.bson.BsonDocument;
import org.bson.BsonInt64;
import org.bson.BsonString;

/**
 * A mod's hold on a stored companion, saved as one extension entry in Tamework's own namespace, which
 * public profile data calls refuse. While it holds, the companion cannot be summoned, recovered or
 * abandoned.
 *
 * <p>{@code generation} is the record generation the hold was made at. A hold applies to that generation
 * only: a Tamework version that does not know reservations can bring the companion out, and the entry it
 * leaves behind must not lock the companion again later.</p>
 *
 * @param namespace the id of the mod that holds the companion
 * @param reasonKey the mod's translation key for the reason, or null
 */
public record CompanionReservationEntry(@Nonnull String namespace, @Nullable String reasonKey, long reservedAtMs,
                                        long generation) {
    public static final String KEY = ExtensionEntries.key(ExtensionEntries.TAMEWORK_NAMESPACE, "reservation");

    public CompanionReservationEntry {
        Objects.requireNonNull(namespace, "namespace");
    }

    /** The hold that applies to {@code record} now, or null when it is not reserved. */
    @Nullable
    public static CompanionReservationEntry of(@Nonnull CompanionRecord record) {
        ExtensionEntry entry = record.extensions().get(KEY);
        LocationKind kind = record.location().kind();
        if (entry == null || kind != LocationKind.STORED && kind != LocationKind.LOST) {
            return null;
        }
        CompanionReservationEntry held = parse(entry.json());
        return held != null && held.generation == record.generation() ? held : null;
    }

    public static boolean isReserved(@Nonnull CompanionRecord record) {
        return of(record) != null;
    }

    /** The value to store in place of {@code previous}, the record's current entry under {@link #KEY}. */
    @Nonnull
    public ExtensionEntry toEntry(@Nullable ExtensionEntry previous) {
        BsonDocument doc = new BsonDocument()
                .append("namespace", new BsonString(namespace))
                .append("reservedAtMs", new BsonInt64(reservedAtMs))
                .append("generation", new BsonInt64(generation));
        if (reasonKey != null) {
            doc.append("reasonKey", new BsonString(reasonKey));
        }
        return new ExtensionEntry(ExtensionEntries.storedRevision(previous) + 1L, doc.toJson());
    }

    @Nullable
    private static CompanionReservationEntry parse(String json) {
        try {
            BsonDocument doc = BsonDocument.parse(json);
            // A JSON writer may store a small long as a 32-bit number.
            return new CompanionReservationEntry(doc.getString("namespace").getValue(),
                    doc.containsKey("reasonKey") ? doc.getString("reasonKey").getValue() : null,
                    doc.getNumber("reservedAtMs").longValue(), doc.getNumber("generation").longValue());
        } catch (RuntimeException damaged) {
            return null;
        }
    }
}
