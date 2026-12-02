package com.alechilles.alecstamework.api;

import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * Immutable action context supplied to a husbandry outcome provider.
 *
 * <p>{@code happiness} and {@code ageStage} describe the animal at the moment of the outcome
 * (capability {@link TameworkApiCapability#HUSBANDRY_OUTCOME_ANIMAL_STATE}). Only
 * {@link HusbandryOutcomeKind#HARVEST_YIELD}, {@link HusbandryOutcomeKind#CULL_YIELD},
 * {@link HusbandryOutcomeKind#BREEDING_COOLDOWN} and {@link HusbandryOutcomeKind#BREEDING_GENETICS} fill
 * them; the needs and happiness kinds leave both null.</p>
 *
 * <p>{@code happiness} is the value the happiness inspector shows: the stored value, or the role's default
 * before its first happiness update. It is on the role's own scale, {@code Values.Min} to {@code Values.Max}
 * in its happiness config (0 to 100 by default). It is null when the action has no live animal or happiness
 * is off for the role.</p>
 *
 * <p>{@code ageStage} is {@link AnimalAgeStage#JUVENILE} for an animal that is not grown, whether or not the
 * role ages. A grown animal reports its stage under the server's aging mode: {@code FREEZE_AT_PRIME} (the
 * default) stops at {@link AnimalAgeStage#PRIME}, only {@code FULL} reaches {@link AnimalAgeStage#SENIOR}, and
 * {@code OFF} reports {@link AnimalAgeStage#ADULT} for every grown animal. An animal past its old-age death
 * reports {@code SENIOR}. It is null when the action has no live animal, when the role has no enabled aging
 * config, or when a grown animal has no life-stage state.</p>
 */
public record HusbandryOutcomeContext(
        HusbandryOutcomeKind kind,
        UUID ownerId,
        UUID actorId,
        UUID companionId,
        String roleId,
        String profileId,
        Set<String> groupIds,
        String productId,
        HusbandryToolContext tool,
        @Nullable Double happiness,
        @Nullable AnimalAgeStage ageStage
) {
    /** Compatibility constructor for providers compiled before animal state existed; the state is unknown. */
    public HusbandryOutcomeContext(HusbandryOutcomeKind kind,
                                  UUID ownerId,
                                  UUID actorId,
                                  UUID companionId,
                                  String roleId,
                                  String profileId,
                                  Set<String> groupIds,
                                  String productId,
                                  HusbandryToolContext tool) {
        this(kind, ownerId, actorId, companionId, roleId, profileId, groupIds, productId, tool, null, null);
    }

    /** Compatibility constructor for providers compiled before tool context existed. */
    public HusbandryOutcomeContext(HusbandryOutcomeKind kind,
                                  UUID ownerId,
                                  UUID companionId,
                                  String roleId,
                                  String profileId,
                                  Set<String> groupIds,
                                  String productId) {
        this(kind, ownerId, null, companionId, roleId, profileId, groupIds, productId, null, null, null);
    }
}
