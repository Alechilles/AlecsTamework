package com.alechilles.alecstamework.companion.form;

import com.alechilles.alecstamework.api.CompanionRoleChangeResult;
import com.alechilles.alecstamework.api.CompanionRoleChangeStatus;
import com.alechilles.alecstamework.companion.admission.CompanionAdmissionGate;
import com.alechilles.alecstamework.companion.bonded.BondedCompanionPolicy;
import com.alechilles.alecstamework.companion.bonded.BondedRecords;
import com.alechilles.alecstamework.companion.bonded.BondedTalentUpdates;
import com.alechilles.alecstamework.companion.flow.RestoreRules;
import com.alechilles.alecstamework.companion.flow.SnapshotPatch;
import com.alechilles.alecstamework.companion.identity.CanonicalCompanionRolePolicy;
import com.alechilles.alecstamework.companion.index.CompanionIndex;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.index.CompanionSummary;
import com.alechilles.alecstamework.companion.index.LocationKind;
import com.alechilles.alecstamework.companion.leveling.CompanionLevelingUpdates;
import com.alechilles.alecstamework.companion.live.CompanionSnapshots;
import com.alechilles.alecstamework.companion.store.SnapshotEnvelope;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.config.assets.TwTalentConfig;
import com.alechilles.alecstamework.npc.components.TameworkLevelingComponent;
import com.alechilles.alecstamework.npc.components.TameworkLifeStageComponent;
import com.alechilles.alecstamework.npc.components.TameworkTalentsComponent;
import com.alechilles.alecstamework.npc.progression.CompanionLevelingService;
import com.alechilles.alecstamework.npc.progression.CompanionLifeStageService;
import com.alechilles.alecstamework.npc.progression.CompanionTalentService;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hypixel.hytale.codec.ExtraInfo;
import com.hypixel.hytale.logger.HytaleLogger;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.bson.BsonDocument;

/**
 * Turns a companion into another NPC role while it stays the same companion. One that is out in the world is
 * changed by the engine on its world thread ({@link LiveBody}). Any other has the role in its record and in its
 * stored snapshot, and both change in one step under the index lock, fenced on the record revision as
 * {@link CompanionLevelingUpdates} does. The next restore then puts the new form's model on the body
 * ({@link CompanionSnapshots.NewForm}).
 *
 * <p>May be called from any thread and never blocks.</p>
 */
public final class CompanionRoleUpdates {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    /** Members of the imported state JSON, as {@code CoopResidentStateSnapshotCodec} names them. */
    private static final String IMPORTED_ROLE = "roleId";
    private static final String IMPORTED_LIFE_STAGE = "lifeStage";
    private static final Gson GSON = new Gson();
    /** Each lost race means another change to the same companion succeeded, so a few tries are enough. */
    private static final int ATTEMPTS = 5;

    /**
     * A role a companion can be changed into, with what the companion lists show for it.
     *
     * @param nameKey the translation key of the role's name, or null
     * @param iconId  the icon of the role with its default look, or null
     */
    public record Form(@Nonnull String roleId, @Nullable String nameKey, @Nullable String iconId) {
        public Form {
            Objects.requireNonNull(roleId, "roleId");
        }
    }

    /** Changes the role of a loaded body on its own world thread. */
    @FunctionalInterface
    public interface LiveBody {
        /**
         * @param commit writes the new role to the index; the body is changed only when it returns a result that
         *               is applied. Null is a lost race, and nothing was written.
         * @return null when the profile has no loaded body; otherwise the result once the body has its new role,
         *         which is null for a lost race
         */
        @Nullable
        CompletableFuture<CompanionRoleChangeResult> change(@Nonnull UUID profileId, @Nonnull Form form,
                                                            @Nonnull Supplier<CompanionRoleChangeResult> commit);
    }

    /** What decides whether a companion may have a role. */
    public interface Rules {
        /** The role as it can be spawned, or null when it does not exist, is invalid or has no model. */
        @Nullable
        Form form(@Nonnull String roleId);

        /** The enabled leveling config of a role, or null. */
        @Nullable
        TwLevelingConfig leveling(@Nonnull String roleId);

        /** The enabled talent tree of a role, or null. */
        @Nullable
        TwTalentConfig talents(@Nonnull String roleId);
    }

    /** {@code CompanionAdmissionGate::admitRoleChange}; called under the index lock. */
    @FunctionalInterface
    public interface Limits {
        @Nonnull
        CompanionAdmissionGate.Admission admit(@Nonnull CompanionRecord before, @Nonnull CompanionRecord after);
    }

    private final CompanionIndex index;
    private final Function<UUID, CompletableFuture<SnapshotEnvelope>> readSnapshot;
    private final Consumer<SnapshotEnvelope> queueSnapshot;
    private final LiveBody live;
    private final Rules rules;
    private final Limits limits;
    private final BondedRecords.Families families;

    /**
     * @param readSnapshot  a profile's latest snapshot, queued or on disk, without blocking;
     *                      {@code CompanionPersistenceModule::readSnapshot}
     * @param queueSnapshot {@code CompanionWriter::queueSnapshot}
     */
    public CompanionRoleUpdates(@Nonnull CompanionIndex index,
                                @Nonnull Function<UUID, CompletableFuture<SnapshotEnvelope>> readSnapshot,
                                @Nonnull Consumer<SnapshotEnvelope> queueSnapshot, @Nonnull LiveBody live,
                                @Nonnull Rules rules, @Nonnull Limits limits, @Nonnull BondedRecords.Families families) {
        this.index = Objects.requireNonNull(index, "index");
        this.readSnapshot = Objects.requireNonNull(readSnapshot, "readSnapshot");
        this.queueSnapshot = Objects.requireNonNull(queueSnapshot, "queueSnapshot");
        this.live = Objects.requireNonNull(live, "live");
        this.rules = Objects.requireNonNull(rules, "rules");
        this.limits = Objects.requireNonNull(limits, "limits");
        this.families = Objects.requireNonNull(families, "families");
    }

    /** Changes the profile's role. The future never fails; the result says what happened. */
    @Nonnull
    public CompletableFuture<CompanionRoleChangeResult> apply(@Nonnull UUID profileId, @Nullable String roleId) {
        String wanted = roleId == null ? "" : roleId.trim();
        return attempt(profileId, wanted, ATTEMPTS).exceptionally(failure -> {
            LOGGER.at(Level.WARNING).withCause(failure).log("Could not change companion %s to role %s", profileId,
                    wanted);
            return refused(CompanionRoleChangeStatus.ERROR,
                    "Unexpected error while changing the role of profile '" + profileId + "'.");
        });
    }

    private CompletableFuture<CompanionRoleChangeResult> attempt(UUID profileId, String roleId, int attemptsLeft) {
        if (attemptsLeft == 0) {
            return done(refused(CompanionRoleChangeStatus.ERROR,
                    "Profile '" + profileId + "' kept changing while its role was updated. Nothing was applied."));
        }
        CompletableFuture<CompanionRoleChangeResult> outcome;
        try {
            CompanionRecord record = index.get(profileId);
            if (record == null || record.location().kind() == LocationKind.RELEASED) {
                return done(refused(CompanionRoleChangeStatus.NOT_FOUND,
                        "No profile found for id '" + profileId + "'."));
            }
            Form form = roleId.isEmpty() || CanonicalCompanionRolePolicy.isTemporaryParkingRole(roleId) ? null
                    : rules.form(roleId);
            if (form == null) {
                return done(refused(CompanionRoleChangeStatus.INVALID_ARGUMENT,
                        "Role '" + roleId + "' does not exist or cannot be spawned."));
            }
            if (form.roleId().equals(record.roleId())) {
                return done(CompanionRoleChangeResult.applied(record.roleId(), record.roleId(), false));
            }
            if (leavesBondedFamily(record, form)) {
                return done(refused(CompanionRoleChangeStatus.UNSUPPORTED,
                        "Role '" + form.roleId() + "' is not in this bonded companion's family."));
            }
            if (record.location().kind() == LocationKind.LIVE) {
                outcome = live.change(profileId, form, () -> commit(record, form, record.summary(), null, false));
                if (outcome == null) {
                    return done(refused(CompanionRoleChangeStatus.NOT_LOADED,
                            "Profile '" + profileId + "' is out in the world but not loaded."));
                }
            } else {
                outcome = readSnapshot.apply(profileId).thenApply(snapshot -> stored(record, form, snapshot));
            }
        } catch (RuntimeException | LinkageError failure) {
            return CompletableFuture.failedFuture(failure);
        }
        // Null is a lost race: the companion moved between a body and its snapshot, or changed.
        return outcome.thenCompose(result -> result != null ? done(result) : attempt(profileId, roleId, attemptsLeft - 1));
    }

    /** Outside its family a bonded companion has no policy, so its summon and revive rules would stop working. */
    private boolean leavesBondedFamily(CompanionRecord record, Form form) {
        if (!record.bonded()) {
            return false;
        }
        BondedCompanionPolicy now = families.resolve(record.rosterId(), record.roleId());
        BondedCompanionPolicy then = families.resolve(record.rosterId(), form.roleId());
        return now == null || then == null || !now.familyId().equals(then.familyId());
    }

    /** Changes the snapshot and the record; null when the record changed after {@code record} was read. */
    @Nullable
    private CompanionRoleChangeResult stored(CompanionRecord record, Form form, @Nullable SnapshotEnvelope snapshot) {
        State state = snapshot == null ? null : read(snapshot);
        if (state == null) {
            // Right after a store the record can be newer than the snapshot; only a settled record has none.
            CompanionRecord now = index.get(record.profileId());
            return now == null || now.revision() != record.revision() ? null
                    : refused(CompanionRoleChangeStatus.NOT_LOADED, "Profile '" + record.profileId()
                            + "' has no readable saved state. Summon it once first.");
        }
        if (state.parked()) {
            return refused(CompanionRoleChangeStatus.UNSUPPORTED,
                    "The companion was saved while it was ridden. Summon and store it once first.");
        }
        if (CompanionLifeStageService.isGrowing(state.lifeStage())) {
            return growing();
        }
        TwLevelingConfig levels = rules.leveling(form.roleId());
        TameworkLevelingComponent leveling = state.progress().leveling() == null || levels == null
                ? state.progress().leveling()
                : CompanionLevelingService.onConfig(state.progress().leveling(), levels);
        TameworkTalentsComponent talents = talentsFor(form.roleId(), state.progress().talents(), leveling);
        SnapshotEnvelope patched = withForm(snapshot, form.roleId(), state.lifeStage(), healthPercent(record.summary()));
        CompanionSummary summary = record.summary();
        if (leveling != null) {
            patched = CompanionLevelingUpdates.withLeveling(patched, leveling);
            summary = CompanionLevelingUpdates.withLeveling(summary, leveling);
        }
        if (talents != null) {
            patched = BondedTalentUpdates.withTalents(patched, talents);
            summary = BondedTalentUpdates.withTalents(summary, talents);
        }
        return commit(record, form, summary, patched, spent(state.progress().talents()) && !spent(talents));
    }

    /**
     * Writes the new role to the record, with its snapshot when the companion is stored. The limits are checked in
     * the same step, so two companions cannot both take the last place in a group. Null when the record changed.
     */
    @Nullable
    private CompanionRoleChangeResult commit(CompanionRecord record, Form form, CompanionSummary summary,
                                             @Nullable SnapshotEnvelope snapshot, boolean talentsReset) {
        CompanionSummary shown = withForm(summary, form);
        return index.atomically(() -> {
            CompanionRecord now = index.get(record.profileId());
            if (now == null || now.revision() != record.revision()) {
                return null;
            }
            CompanionAdmissionGate.Admission admission =
                    limits.admit(now, now.toBuilder().roleId(form.roleId()).summary(shown).build());
            if (admission.denial() != null) {
                return new CompanionRoleChangeResult(CompanionRoleChangeStatus.LIMIT_REACHED,
                        "The owner may not have another '" + form.roleId() + "' (" + admission.denial().refusal() + ").",
                        null, null, false, admission.denial().messageKey());
            }
            if (!index.update(now.profileId(), now.revision(), b -> b.roleId(form.roleId()).summary(shown)
                    .domainClaims(admission.record().domainClaims())).applied()) {
                return null;
            }
            if (snapshot != null) {
                queueSnapshot.accept(snapshot);
            }
            return CompanionRoleChangeResult.applied(record.roleId(), form.roleId(), talentsReset);
        });
    }

    /** The talents under the new role's tree: kept when they still fit it and the level, else given back. */
    @Nullable
    private TameworkTalentsComponent talentsFor(String roleId, @Nullable TameworkTalentsComponent talents,
                                                @Nullable TameworkLevelingComponent leveling) {
        TwTalentConfig tree = rules.talents(roleId);
        if (talents == null || tree == null) {
            return talents;
        }
        TameworkTalentsComponent fitted = CompanionTalentService.reconcileAllocation(talents, tree);
        return leveling != null && CompanionTalentService.exceedsLevel(fitted, tree, leveling.getLevel(),
                leveling.getConfigId()) ? CompanionTalentService.refunded(fitted, tree) : fitted;
    }

    private static boolean spent(@Nullable TameworkTalentsComponent talents) {
        return talents != null && talents.getSpentPoints() > 0;
    }

    /** Null for a dead companion or one with no health data; a restore then leaves its health alone. */
    @Nullable
    private static Double healthPercent(CompanionSummary summary) {
        return summary.healthMax() > 0f && summary.healthCurrent() > 0f
                ? 100.0 * summary.healthCurrent() / summary.healthMax() : null;
    }

    /** The parts of a snapshot the change depends on. */
    private record State(@Nonnull BondedTalentUpdates.Stored progress, @Nullable TameworkLifeStageComponent lifeStage,
                         boolean parked) {
    }

    @Nullable
    private static State read(SnapshotEnvelope snapshot) {
        BondedTalentUpdates.Stored progress = BondedTalentUpdates.decode(snapshot);
        if (progress == null) {
            return null;
        }
        if (snapshot.format() == SnapshotEnvelope.FORMAT_IMPORTED_STATE) {
            var imported = RestoreRules.importedState(snapshot);
            return imported == null ? null : new State(progress, imported.lifeStage(), false);
        }
        BsonDocument entity = CompanionSnapshots.entity(snapshot);
        BsonDocument lifeStage = SnapshotPatch.lifeStage(entity);
        return new State(progress, lifeStage == null ? null
                : TameworkLifeStageComponent.CODEC.decode(lifeStage, new ExtraInfo()), SnapshotPatch.isParked(entity));
    }

    /** The snapshot in the new role, in the format it came in. */
    private static SnapshotEnvelope withForm(SnapshotEnvelope snapshot, String roleId,
                                             @Nullable TameworkLifeStageComponent lifeStage,
                                             @Nullable Double healthPercent) {
        TameworkLifeStageComponent settled = lifeStage == null ? null
                : CompanionLifeStageService.settledInRole(lifeStage, roleId);
        if (snapshot.format() == SnapshotEnvelope.FORMAT_IMPORTED_STATE) {
            // The body is built from the record's role, so it needs no other mark.
            JsonObject state = JsonParser.parseString(snapshot.importedStateJson()).getAsJsonObject();
            state.addProperty(IMPORTED_ROLE, roleId);
            if (settled != null) {
                state.add(IMPORTED_LIFE_STAGE, GSON.toJsonTree(settled, TameworkLifeStageComponent.class));
            }
            return SnapshotEnvelope.importedState(snapshot.profileId(), snapshot.generation(), state.toString());
        }
        BsonDocument entity = SnapshotPatch.withRole(CompanionSnapshots.entity(snapshot), roleId);
        return CompanionSnapshots.withNewForm(snapshot,
                settled == null ? entity : SnapshotPatch.withLifeStage(entity, settled), healthPercent);
    }

    /** The summary with the new role, name and icon; stored companions are listed from it. */
    private static CompanionSummary withForm(CompanionSummary s, Form form) {
        return new CompanionSummary(s.customName(), form.nameKey(), form.roleId(), form.iconId(), s.healthCurrent(),
                s.healthMax(), s.happinessConfigId(), s.happiness(), s.needsConfigId(), s.hunger(), s.thirst(),
                s.breedingPresent(), s.breedingEnabled(), s.breedingCooldownUntilMs(), s.breedingCooldownStartedAtMs(),
                s.breedingCooldownDurationMs(), s.harvestAlarmUntilMs(), s.levelingConfigId(), s.level(), s.currentXp(),
                s.totalXp(), s.talentPointsSpent(), s.traits(), s.observedAtMs(), s.harvestAlarmStartedAtMs(),
                s.harvestAlarmDurationMs(), s.traitsConfigId(), s.talentsConfigId(), s.progression());
    }

    @Nonnull
    static CompanionRoleChangeResult growing() {
        return refused(CompanionRoleChangeStatus.UNSUPPORTED,
                "The companion is still growing up. Its role can be changed once it is an adult.");
    }

    @Nonnull
    static CompanionRoleChangeResult refused(@Nonnull CompanionRoleChangeStatus status, @Nonnull String message) {
        return CompanionRoleChangeResult.notApplied(status, message);
    }

    private static CompletableFuture<CompanionRoleChangeResult> done(CompanionRoleChangeResult result) {
        return CompletableFuture.completedFuture(result);
    }
}
