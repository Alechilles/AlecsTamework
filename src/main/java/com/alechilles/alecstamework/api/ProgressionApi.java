package com.alechilles.alecstamework.api;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public interface ProgressionApi {
    Optional<ProgressionView> getByProfileId(String profileId);

    Optional<ProgressionView> getByNpcUuid(UUID npcUuid);

    ProgressionMutationResult setHappiness(String profileId, double value);

    ProgressionMutationResult setHappiness(UUID npcUuid, double value);

    ProgressionMutationResult applyHappinessDelta(String profileId, double delta);

    ProgressionMutationResult applyHappinessDelta(UUID npcUuid, double delta);

    ProgressionMutationResult setNeeds(String profileId, @Nullable Double hunger, @Nullable Double thirst);

    ProgressionMutationResult setNeeds(UUID npcUuid, @Nullable Double hunger, @Nullable Double thirst);

    ProgressionMutationResult setBreedingReady(String profileId, boolean ready);

    ProgressionMutationResult setBreedingReady(UUID npcUuid, boolean ready);

    ProgressionMutationResult rerollTraits(String profileId);

    ProgressionMutationResult rerollTraits(UUID npcUuid);

    ProgressionMutationResult setTraits(String profileId, Map<String, Double> traitValues);

    ProgressionMutationResult setTraits(UUID npcUuid, Map<String, Double> traitValues);

    ProgressionMutationResult refreshLifeStage(String profileId);

    ProgressionMutationResult refreshLifeStage(UUID npcUuid);

    ProgressionMutationResult setStoredAttachments(String profileId, Map<String, String> attachmentSelections);

    ProgressionMutationResult setStoredAttachments(UUID npcUuid, Map<String, String> attachmentSelections);

    ProgressionMutationResult syncStoredAttachments(String profileId);

    ProgressionMutationResult syncStoredAttachments(UUID npcUuid);

    /**
     * Gives a companion XP, out in the world or not: stored, dead, lost, in a capture item or in a coop.
     * {@code amount} is final; the leveling config's XP source settings do not change it. XP earned at the
     * maximum level still adds to the total.
     *
     * <p>Check {@link TameworkApiCapability#COMPANION_LEVELING} first. May be called from any thread,
     * system callbacks included. The change is always made later, so do not block a world thread on the
     * future: a loaded companion waits for its world's next tick. The future never fails, and it
     * completes on the thread that made the change, so go back to your own world thread before touching
     * entities.</p>
     *
     * <p>A loaded companion's award also sends the usual XP events with source {@code CUSTOM}. An award to
     * one that is not in the world sends none, because those events name a live NPC.</p>
     *
     * @return {@code APPLIED} with the level data before and after; {@code NOT_FOUND} for an unknown or
     *         released profile; {@code NOT_LOADED} when it is out in a part of the world that is not loaded,
     *         or has never been summoned; {@code INVALID_ARGUMENT} for an amount that is not above zero;
     *         {@code UNSUPPORTED} when leveling is off or its role does not level; {@code ERROR} otherwise
     */
    @Nonnull
    default CompletableFuture<CompanionLevelingResult> awardXp(String profileId, double amount) {
        return levelingUnavailable();
    }

    /** {@link #awardXp(String, double)} for the companion whose current body has this UUID. */
    @Nonnull
    default CompletableFuture<CompanionLevelingResult> awardXp(UUID npcUuid, double amount) {
        return levelingUnavailable();
    }

    /**
     * Moves a companion to the start of {@code level}, with the same reach, threads and results as
     * {@link #awardXp(String, double)}. A level above the role's maximum becomes the maximum; one below 1 is
     * {@code INVALID_ARGUMENT}. When the new level does not allow the talents it has bought, they are all
     * refunded and {@link CompanionLevelingResult#talentsReset()} is true. Sends no XP event, because no XP
     * was earned.
     */
    @Nonnull
    default CompletableFuture<CompanionLevelingResult> setLevel(String profileId, int level) {
        return levelingUnavailable();
    }

    /** {@link #setLevel(String, int)} for the companion whose current body has this UUID. */
    @Nonnull
    default CompletableFuture<CompanionLevelingResult> setLevel(UUID npcUuid, int level) {
        return levelingUnavailable();
    }

    /**
     * Turns a companion into another NPC role: an evolution, a curse, a seasonal form. It stays the same
     * companion, with its owner, name, traits and links, and works wherever {@link #awardXp(String, double)}
     * does. Its level and its progress to the next one move to the new role's XP curve. Bought talents are given
     * back when the new role has another talent tree. Its health keeps the same percentage.
     *
     * <p>Check {@link TameworkApiCapability#COMPANION_ROLE_CHANGE} first. The rules for threads and the future are
     * those of {@link #awardXp(String, double)}. A loaded companion changes at once, in front of its players; to
     * play an animation or effect first, start it yourself and call this when it ends. The body gets a new
     * entity reference but keeps its NPC UUID. A stored companion shows its new form when it next comes out.</p>
     *
     * @param roleId the exact id of a role that can be spawned
     * @return {@code APPLIED}, also when it already has the role; {@code LIMIT_REACHED} when a population group or
     *         an admission provider refuses the role for this owner; {@code UNSUPPORTED} for a companion that is
     *         growing up, ridden or dying, or a bonded one when the role is outside its family; see
     *         {@link CompanionRoleChangeStatus} for the rest
     */
    @Nonnull
    default CompletableFuture<CompanionRoleChangeResult> changeRole(String profileId, String roleId) {
        return roleChangeUnavailable();
    }

    /** {@link #changeRole(String, String)} for the companion whose current body has this UUID. */
    @Nonnull
    default CompletableFuture<CompanionRoleChangeResult> changeRole(UUID npcUuid, String roleId) {
        return roleChangeUnavailable();
    }

    private static CompletableFuture<CompanionRoleChangeResult> roleChangeUnavailable() {
        return CompletableFuture.completedFuture(CompanionRoleChangeResult.notApplied(
                CompanionRoleChangeStatus.UNSUPPORTED, "Companion role changes are not available."));
    }

    private static CompletableFuture<CompanionLevelingResult> levelingUnavailable() {
        return CompletableFuture.completedFuture(CompanionLevelingResult.notApplied(
                ProgressionMutationStatus.UNSUPPORTED, "Companion leveling changes are not available."));
    }
}
