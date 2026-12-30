package com.alechilles.alecstamework.companion.leveling;

import com.alechilles.alecstamework.api.CompanionLevelingResult;
import com.alechilles.alecstamework.api.ProgressionMutationStatus;
import com.alechilles.alecstamework.api.ProgressionView;
import com.alechilles.alecstamework.companion.bonded.BondedTalentUpdates;
import com.alechilles.alecstamework.companion.flow.SnapshotPatch;
import com.alechilles.alecstamework.companion.index.CompanionIndex;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.index.CompanionSummary;
import com.alechilles.alecstamework.companion.index.LocationKind;
import com.alechilles.alecstamework.companion.live.CompanionSnapshots;
import com.alechilles.alecstamework.companion.store.SnapshotEnvelope;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.config.assets.TwTalentConfig;
import com.alechilles.alecstamework.npc.components.TameworkLevelingComponent;
import com.alechilles.alecstamework.npc.components.TameworkTalentsComponent;
import com.alechilles.alecstamework.npc.progression.CompanionLevelingService;
import com.alechilles.alecstamework.npc.progression.CompanionProgressionSettings;
import com.alechilles.alecstamework.npc.progression.CompanionTalentService;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.logger.HytaleLogger;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.bson.BsonDocument;

/**
 * Awards XP to a companion or sets its level, wherever the companion is. A companion out in the world
 * holds its level on its body, so the change is made there, on its world thread ({@link LiveBody}). Any
 * other companion keeps it in its stored snapshot, which is patched and queued for writing.
 *
 * <p>The stored change is fenced on the record revision, as {@link BondedTalentUpdates} is: when the
 * companion was summoned, stored or changed in between, nothing is queued and the change is tried again
 * on what the companion is now.</p>
 *
 * <p>May be called from any thread and never blocks.</p>
 */
public final class CompanionLevelingUpdates {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    /** The leveling member of the imported state JSON, as {@code CoopResidentStateSnapshotCodec} names it. */
    private static final String IMPORTED_LEVELING = "leveling";
    private static final Gson GSON = new Gson();
    /** Each lost race means another change to the same companion succeeded, so a few tries are enough. */
    private static final int ATTEMPTS = 5;

    /** What to do to a companion's level. */
    public sealed interface Change {
        /** Adds {@code xp}, which is finite and above zero. */
        record AwardXp(double xp) implements Change { }

        /** Moves to the start of {@code level}, which is at least 1. */
        record SetLevel(int level) implements Change { }
    }

    /** Changes the level of a loaded body on its own world thread. */
    @FunctionalInterface
    public interface LiveBody {
        /**
         * @return null when the profile has no loaded body; otherwise the result once the body's world
         *         thread has run the change, which is null when the body left the world before that
         */
        @Nullable
        CompletableFuture<CompanionLevelingResult> change(@Nonnull UUID profileId, @Nonnull Change change);
    }

    private final CompanionIndex index;
    private final Function<UUID, CompletableFuture<SnapshotEnvelope>> readSnapshot;
    private final Consumer<SnapshotEnvelope> queueSnapshot;
    private final LiveBody live;
    private final Function<String, TwLevelingConfig> levelingConfigs;
    private final Function<String, TwTalentConfig> talentTrees;

    /**
     * @param readSnapshot  a profile's latest snapshot, queued or on disk, without blocking;
     *                      {@code CompanionPersistenceModule::readSnapshot}
     * @param queueSnapshot {@code CompanionWriter::queueSnapshot}
     */
    public CompanionLevelingUpdates(@Nonnull CompanionIndex index,
                                    @Nonnull Function<UUID, CompletableFuture<SnapshotEnvelope>> readSnapshot,
                                    @Nonnull Consumer<SnapshotEnvelope> queueSnapshot, @Nonnull LiveBody live) {
        this(index, readSnapshot, queueSnapshot, live, CompanionLevelingUpdates::enabledConfig,
                CompanionLevelingUpdates::enabledTree);
    }

    /**
     * @param levelingConfigs a role's enabled leveling config, or null
     * @param talentTrees     a role's enabled talent tree, or null
     */
    CompanionLevelingUpdates(@Nonnull CompanionIndex index,
                             @Nonnull Function<UUID, CompletableFuture<SnapshotEnvelope>> readSnapshot,
                             @Nonnull Consumer<SnapshotEnvelope> queueSnapshot, @Nonnull LiveBody live,
                             @Nonnull Function<String, TwLevelingConfig> levelingConfigs,
                             @Nonnull Function<String, TwTalentConfig> talentTrees) {
        this.index = Objects.requireNonNull(index, "index");
        this.readSnapshot = Objects.requireNonNull(readSnapshot, "readSnapshot");
        this.queueSnapshot = Objects.requireNonNull(queueSnapshot, "queueSnapshot");
        this.live = Objects.requireNonNull(live, "live");
        this.levelingConfigs = Objects.requireNonNull(levelingConfigs, "levelingConfigs");
        this.talentTrees = Objects.requireNonNull(talentTrees, "talentTrees");
    }

    /** Applies {@code change} to the profile. The future never fails; the result says what happened. */
    @Nonnull
    public CompletableFuture<CompanionLevelingResult> apply(@Nonnull UUID profileId, @Nonnull Change change) {
        return attempt(profileId, change, ATTEMPTS).exceptionally(failure -> {
            LOGGER.at(Level.WARNING).withCause(failure).log("Could not change the level of companion %s", profileId);
            return CompanionLevelingResult.notApplied(ProgressionMutationStatus.ERROR,
                    "Unexpected error while changing the level of profile '" + profileId + "'.");
        });
    }

    private CompletableFuture<CompanionLevelingResult> attempt(UUID profileId, Change change, int attemptsLeft) {
        if (attemptsLeft == 0) {
            return done(ProgressionMutationStatus.ERROR,
                    "Profile '" + profileId + "' kept changing while its level was updated. Nothing was applied.");
        }
        CompletableFuture<CompanionLevelingResult> outcome;
        try {
            CompanionRecord record = index.get(profileId);
            if (record == null || record.location().kind() == LocationKind.RELEASED) {
                return done(ProgressionMutationStatus.NOT_FOUND, "No profile found for id '" + profileId + "'.");
            }
            if (record.location().kind() == LocationKind.LIVE) {
                outcome = live.change(profileId, change);
                if (outcome == null) {
                    return done(ProgressionMutationStatus.NOT_LOADED,
                            "Profile '" + profileId + "' is out in the world but not loaded.");
                }
            } else {
                outcome = readSnapshot.apply(profileId).thenApply(snapshot -> stored(record, change, snapshot));
            }
        } catch (RuntimeException | LinkageError failure) {
            return CompletableFuture.failedFuture(failure);
        }
        // Null is a lost race: the companion moved between a body and its snapshot, or changed.
        return outcome.thenCompose(result -> result != null ? CompletableFuture.completedFuture(result)
                : attempt(profileId, change, attemptsLeft - 1));
    }

    /** Changes the snapshot; null when the record changed after {@code record} was read. */
    @Nullable
    private CompanionLevelingResult stored(CompanionRecord record, Change change, @Nullable SnapshotEnvelope snapshot) {
        TwLevelingConfig config = levelingConfigs.apply(record.roleId());
        if (config == null) {
            return unsupported(record.roleId());
        }
        BondedTalentUpdates.Stored state = snapshot == null ? null : BondedTalentUpdates.decode(snapshot);
        if (state == null) {
            // Right after a store the record can be newer than the snapshot; only a settled record has none.
            CompanionRecord now = index.get(record.profileId());
            return now == null || now.revision() != record.revision() ? null
                    : CompanionLevelingResult.notApplied(ProgressionMutationStatus.NOT_LOADED, "Profile '"
                            + record.profileId() + "' has no readable saved state. Summon it once first.");
        }
        TameworkLevelingComponent leveling = switch (change) {
            case Change.AwardXp award -> CompanionLevelingService.withAwardedXp(state.leveling(), config, award.xp());
            case Change.SetLevel set -> CompanionLevelingService.withLevel(state.leveling(), config, set.level());
        };
        TameworkTalentsComponent refunded = change instanceof Change.SetLevel
                ? refundedTalents(record.roleId(), state.talents(), leveling) : null;
        SnapshotEnvelope patched = withLeveling(snapshot, leveling);
        CompanionSummary summary = withLeveling(record.summary(), leveling);
        if (refunded != null) {
            patched = BondedTalentUpdates.withTalents(patched, refunded);
            summary = BondedTalentUpdates.withTalents(summary, refunded);
        }
        SnapshotEnvelope toQueue = patched;
        CompanionSummary newSummary = summary;
        boolean queued = index.atomically(() -> {
            if (!index.update(record.profileId(), record.revision(), b -> b.summary(newSummary)).applied()) {
                return false;
            }
            queueSnapshot.accept(toQueue);
            return true;
        });
        return !queued ? null : applied(CompanionLevelingService.snapshotOf(state.leveling(), config),
                CompanionLevelingService.snapshotOf(leveling, config), refunded != null);
    }

    /** The talents given back because the new level does not allow them, or null to leave them alone. */
    @Nullable
    private TameworkTalentsComponent refundedTalents(String roleId, @Nullable TameworkTalentsComponent talents,
                                                     TameworkLevelingComponent leveling) {
        if (talents == null || !CompanionProgressionSettings.isTalentsEnabled()) {
            return null;
        }
        TwTalentConfig tree = talentTrees.apply(roleId);
        return CompanionTalentService.exceedsLevel(talents, tree, leveling.getLevel(), leveling.getConfigId())
                ? CompanionTalentService.refunded(talents, tree) : null;
    }

    /** A role's enabled talent tree, or null. */
    @Nullable
    public static TwTalentConfig enabledTree(@Nonnull String roleId) {
        TwTalentConfig tree = roleId.isBlank() ? null : TwTalentConfig.resolveForRole(roleId);
        return tree != null && tree.isEnabled() ? tree : null;
    }

    /** The leveling config a change is made under, or null when the role does not level. */
    @Nullable
    public static TwLevelingConfig enabledConfig(@Nullable String roleId) {
        if (roleId == null || roleId.isBlank() || !CompanionProgressionSettings.isLevelingEnabled()) {
            return null;
        }
        TwLevelingConfig config = TwLevelingConfig.resolveForRole(roleId);
        return config != null && config.isEnabled() ? config : null;
    }

    @Nonnull
    static CompanionLevelingResult unsupported(@Nullable String roleId) {
        return CompanionLevelingResult.notApplied(ProgressionMutationStatus.UNSUPPORTED,
                CompanionProgressionSettings.isLevelingEnabled()
                        ? "Role '" + roleId + "' has no enabled leveling config."
                        : "Leveling is turned off in the Tamework settings.");
    }

    @Nonnull
    static CompanionLevelingResult applied(@Nonnull CompanionLevelingService.LevelingSnapshot before,
                                           @Nonnull CompanionLevelingService.LevelingSnapshot after,
                                           boolean talentsReset) {
        return new CompanionLevelingResult(ProgressionMutationStatus.APPLIED,
                "Level " + before.level() + " -> " + after.level() + ".", view(before), view(after), talentsReset);
    }

    private static ProgressionView.LevelingView view(CompanionLevelingService.LevelingSnapshot s) {
        return new ProgressionView.LevelingView(s.configId(), s.level(), s.currentXp(), s.totalXp(),
                s.nextLevelDeltaXp(), s.maxLevel(), s.atMaxLevel());
    }

    private static CompletableFuture<CompanionLevelingResult> done(ProgressionMutationStatus status, String message) {
        return CompletableFuture.completedFuture(CompanionLevelingResult.notApplied(status, message));
    }

    /** The snapshot with its level replaced and everything else kept, in the format it came in. */
    @Nonnull
    public static SnapshotEnvelope withLeveling(@Nonnull SnapshotEnvelope snapshot,
                                                @Nonnull TameworkLevelingComponent leveling) {
        if (snapshot.format() == SnapshotEnvelope.FORMAT_IMPORTED_STATE) {
            JsonObject state = JsonParser.parseString(snapshot.importedStateJson()).getAsJsonObject();
            state.add(IMPORTED_LEVELING, GSON.toJsonTree(leveling, TameworkLevelingComponent.class));
            return SnapshotEnvelope.importedState(snapshot.profileId(), snapshot.generation(), state.toString());
        }
        BsonDocument data = snapshot.data().clone();
        data.put("Entity", SnapshotPatch.withLeveling(CompanionSnapshots.entity(snapshot), leveling));
        return new SnapshotEnvelope(snapshot.profileId(), snapshot.format(), snapshot.generation(), data);
    }

    /** The summary with the new level and XP; stored companions are listed from it. */
    @Nonnull
    public static CompanionSummary withLeveling(@Nonnull CompanionSummary s,
                                                @Nonnull TameworkLevelingComponent leveling) {
        return new CompanionSummary(s.customName(), s.nameKey(), s.roleId(), s.iconId(), s.healthCurrent(),
                s.healthMax(), s.happinessConfigId(), s.happiness(), s.needsConfigId(), s.hunger(), s.thirst(),
                s.breedingPresent(), s.breedingEnabled(), s.breedingCooldownUntilMs(), s.breedingCooldownStartedAtMs(),
                s.breedingCooldownDurationMs(), s.harvestAlarmUntilMs(), leveling.getConfigId(), leveling.getLevel(),
                leveling.getCurrentXp(), leveling.getTotalXp(), s.talentPointsSpent(), s.traits(), s.observedAtMs(),
                s.harvestAlarmStartedAtMs(), s.harvestAlarmDurationMs(), s.traitsConfigId(), s.talentsConfigId(),
                s.progression());
    }
}
