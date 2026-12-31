package com.alechilles.alecstamework.items;

import com.alechilles.alecstamework.companion.admission.CompanionAdmission;
import com.alechilles.alecstamework.companion.flow.RestoreFlow;
import com.alechilles.alecstamework.companion.flow.RosterSummons;
import com.alechilles.alecstamework.companion.flow.StoreFlow;
import com.alechilles.alecstamework.companion.placement.CompanionSpawnPlacement;
import com.alechilles.alecstamework.config.assets.TwCommandItemConfig;
import com.alechilles.alecstamework.ui.CommandPanelFeaturePresentation;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.world.World;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Runs the command panel's roster actions: Summon and Dismiss through {@link RosterSummons} on the
 * companion index, and Revive and Recover through {@link CommandCompanionRestorationService}.
 *
 * <p>Every entry point runs on the player's world thread. Summon places the companion near the
 * player as Recover does; flow outcomes come back on another thread and are shown on the panel's
 * world thread to the owner, if the owner is still there.</p>
 */
final class CommandPanelFeatureActionService {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    private static final String AUTHORITY_NOT_READY =
            "tamework.ui.notifications.persistence.authorityNotReady";
    private static final String ROSTER_KEYS = "tamework.ui.notifications.command.roster.";

    private final CommandPanelFeaturePresentationSource presentations;
    private final Supplier<RosterSummons> summons;
    @Nullable
    private final CommandCompanionRestorationService restoration;
    private final CommandCompanionPlacementService placements;
    private final double safeSpawnDistance;
    private final CommandFeedbackService feedback;

    /**
     * @param summons           the roster summon flow; null (or a null supply) when the companion
     *                          index is not ready, and Summon and Dismiss then report that
     * @param restoration       the index restore behind Revive and Recover; null when the
     *                          companion index is not ready, and Revive then reports that
     * @param safeSpawnDistance how far from the player a summoned or revived companion may be placed
     */
    CommandPanelFeatureActionService(
            @Nonnull CommandPanelFeaturePresentationSource presentations,
            @Nonnull Supplier<RosterSummons> summons,
            @Nullable CommandCompanionRestorationService restoration,
            @Nonnull CommandCompanionPlacementService placements,
            double safeSpawnDistance,
            @Nonnull CommandFeedbackService feedback
    ) {
        this.presentations = Objects.requireNonNull(
                presentations, "Presentation source is required"
        );
        this.summons = Objects.requireNonNull(summons, "Roster summons are required");
        this.restoration = restoration;
        this.placements = Objects.requireNonNull(placements, "Placement service is required");
        this.safeSpawnDistance = safeSpawnDistance;
        this.feedback = Objects.requireNonNull(
                feedback, "Feedback service is required"
        );
    }

    /** Summons a stored member next to the player. */
    void summon(
            @Nullable Player player,
            @Nullable TwCommandItemConfig config,
            @Nullable UUID presentationUuid
    ) {
        WorldPlayerResolver.ResolvedPlayer resolved = player == null
                ? null : WorldPlayerResolver.resolveCurrent(player);
        ActionContext context = context(resolved, config, presentationUuid);
        RosterSummons flow = currentSummons();
        if (context == null || flow == null
                || !context.presentation().roster().summonVisible()) {
            warn(player);
            return;
        }
        World world = context.world();
        if (CompanionDestinationAdmissionPolicy.assess(world)
                == CompanionDestinationAdmissionPolicy.Decision.NPCS_FROZEN) {
            feedback.showWarningKey(resolved.player(),
                    "tamework.ui.notifications.command.destination.npcsFrozen");
            return;
        }
        CompanionSpawnPlacement placement = placements.computeRestorationPlacement(
                resolved.ref(), resolved.store(), safeSpawnDistance,
                context.member().roleId(), null);
        if (placement == null) {
            feedback.showWarningKey(resolved.player(), ROSTER_KEYS + "summonFailed");
            return;
        }
        UUID profileId = context.member().record().profileId();
        long generation = context.member().record().generation();
        CompletableFuture<RestoreFlow.Outcome> started;
        try {
            started = flow.summonOutcome(profileId, generation, RestoreFlow.Destination.of(placement));
        } catch (RuntimeException failure) {
            started = CompletableFuture.failedFuture(failure);
        }
        started.whenComplete((outcome, failure) -> {
            if (failure != null) {
                LOGGER.at(Level.WARNING).withCause(failure).log("Panel summon of companion %s failed", profileId);
            }
            // A population refusal names its own message (a cap, a provider's denial or a domain limit).
            if (failure == null && outcome != null && outcome.messageKey() != null) {
                warnPopulationLater(context, outcome.messageKey());
                return;
            }
            String key = summonFailureKey(failure != null || outcome == null
                    ? RestoreFlow.Result.COMMIT_FAILED : outcome.result());
            if (key != null) {
                warnLater(context, key);
            }
        });
    }

    /** Returns a summoned member to the roster. */
    void dismiss(
            @Nullable Player player,
            @Nullable TwCommandItemConfig config,
            @Nullable UUID presentationUuid
    ) {
        ActionContext context = context(player, config, presentationUuid);
        RosterSummons flow = currentSummons();
        if (context == null || flow == null
                || !context.presentation().roster().dismissEnabled()) {
            warn(player);
            return;
        }
        UUID profileId = context.member().record().profileId();
        CompletableFuture<StoreFlow.Result> started;
        try {
            started = flow.store(profileId);
        } catch (RuntimeException failure) {
            started = CompletableFuture.failedFuture(failure);
        }
        started.whenComplete((result, failure) -> {
            if (failure != null) {
                LOGGER.at(Level.WARNING).withCause(failure).log("Panel dismiss of companion %s failed", profileId);
            }
            // CONFLICT: another store of this companion won (a double click); nothing to report.
            if (failure != null || result != StoreFlow.Result.STORED && result != StoreFlow.Result.CONFLICT) {
                warnLater(context, ROSTER_KEYS + "dismissFailed");
            }
        });
    }

    /**
     * The warning for a summon outcome; null when it succeeded or lost to a concurrent summon of the
     * same companion (CONFLICT, for example a double click).
     */
    @Nullable
    static String summonFailureKey(@Nonnull RestoreFlow.Result result) {
        return switch (result) {
            case RESTORED, CONFLICT -> null;
            case COOLDOWN -> "tamework.ui.notifications.command.shared.cooldown";
            case OWNED_LIMIT -> "tamework.ui.population.ownedLimit";
            case DEPLOYED_LIMIT -> CompanionAdmission.DEPLOYED_LIMIT_MESSAGE_KEY;
            case GROUP_LIMIT -> "tamework.ui.population.groupLimit";
            case PROVIDER_DENIED -> CompanionAdmission.PROVIDER_DENIED_MESSAGE_KEY;
            case PROVIDER_UNAVAILABLE -> CompanionAdmission.PROVIDER_UNAVAILABLE_MESSAGE_KEY;
            case DEPLOY_BLOCKED -> CompanionAdmission.DEPLOY_BLOCKED_MESSAGE_KEY;
            case RESERVED -> "tamework.ui.linkedPanel.action.unavailable.reserved";
            default -> ROSTER_KEYS + "summonFailed";
        };
    }

    /**
     * Revives a dead member, or recovers a lost one, next to the player. The restoration service
     * checks the owner, the cooldown and the item cost, charges the cost and reports the outcome.
     */
    void revive(
            @Nullable Player player,
            @Nullable TwCommandItemConfig config,
            @Nullable UUID presentationUuid
    ) {
        WorldPlayerResolver.ResolvedPlayer resolved = player == null
                ? null : WorldPlayerResolver.resolveCurrent(player);
        ActionContext context = context(resolved, config, presentationUuid);
        if (context == null || !context.presentation().managesPaidRevival()) {
            warn(player);
            return;
        }
        if (restoration == null) {
            feedback.showWarningKey(resolved.player(),
                    "tamework.ui.notifications.command.respawn.trackingUnavailable");
            return;
        }
        // The restoration service only needs a non-blank tool id; a roster row has its family.
        feedback.emitRestorationRequestFeedback(resolved.player(), restoration.request(
                resolved.player(), resolved.ref(), resolved.store(), context.familyId(),
                CommandRosterPanelRecordSource.toRecord(context.member()), safeSpawnDistance));
    }

    @Nullable
    private RosterSummons currentSummons() {
        try {
            return summons.get();
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    @Nullable
    private ActionContext context(
            @Nullable Player player,
            @Nullable TwCommandItemConfig config,
            @Nullable UUID presentationUuid
    ) {
        return context(player == null ? null : WorldPlayerResolver.resolveCurrent(player),
                config, presentationUuid);
    }

    /** The checked row for the player's action; it holds no live component, so completions may carry it. */
    @Nullable
    private ActionContext context(
            @Nullable WorldPlayerResolver.ResolvedPlayer resolved,
            @Nullable TwCommandItemConfig config,
            @Nullable UUID presentationUuid
    ) {
        if (resolved == null) {
            return null;
        }
        UUID ownerUuid = resolved.player().getUuid();
        String familyId = config == null
                ? null
                : normalize(config.getCommandFamilyId());
        if (ownerUuid == null || familyId == null
                || !config.usesOwnerCommandFamilyRoster()) {
            return null;
        }
        CommandRosterPanelRecordSource.PanelMember member =
                presentations.resolveMember(
                        ownerUuid, config, presentationUuid
                );
        CommandPanelFeaturePresentation presentation =
                presentations.presentation(
                        ownerUuid,
                        resolved.world().getName(),
                        config,
                        presentationUuid
                );
        if (member == null || presentation == null
                || !familyId.equals(member.record().rosterId())
                || !ownerUuid.equals(member.record().ownerUuid())) {
            return null;
        }
        return new ActionContext(
                ownerUuid,
                familyId,
                member,
                presentation,
                resolved.world()
        );
    }

    /**
     * As {@link #warnLater} for a population refusal, whose key may come from another mod's
     * admission provider: a key with no translation is shown as the built-in provider denial,
     * never as the key.
     */
    private void warnPopulationLater(ActionContext context, String key) {
        context.world().execute(() -> {
            WorldPlayerResolver.ResolvedPlayer live =
                    WorldPlayerResolver.resolve(context.world(), context.ownerUuid());
            if (live != null) {
                Player player = live.player();
                String language = player.getPlayerRef() == null ? null : player.getPlayerRef().getLanguage();
                feedback.showWarning(player, SpawnerFeatureHandler.populationText(language, key));
            }
        });
    }

    /** Shows {@code key} to the owner on the panel's world thread, if the owner is still there. */
    private void warnLater(ActionContext context, String key) {
        context.world().execute(() -> {
            WorldPlayerResolver.ResolvedPlayer live =
                    WorldPlayerResolver.resolve(
                            context.world(), context.ownerUuid()
                    );
            if (live != null) {
                feedback.showWarningKey(live.player(), key);
            }
        });
    }

    private void warn(Player player) {
        if (player != null) {
            feedback.showWarningKey(player, AUTHORITY_NOT_READY);
        }
    }

    @Nullable
    private static String normalize(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record ActionContext(
            @Nonnull UUID ownerUuid,
            @Nonnull String familyId,
            @Nonnull CommandRosterPanelRecordSource.PanelMember member,
            @Nonnull CommandPanelFeaturePresentation presentation,
            @Nonnull World world
    ) {
        ActionContext {
            Objects.requireNonNull(ownerUuid, "Owner is required");
            familyId = Objects.requireNonNull(
                    normalize(familyId), "Family is required"
            );
            Objects.requireNonNull(member, "Member is required");
            Objects.requireNonNull(
                    presentation, "Presentation is required"
            );
            Objects.requireNonNull(world, "World is required");
        }
    }
}
