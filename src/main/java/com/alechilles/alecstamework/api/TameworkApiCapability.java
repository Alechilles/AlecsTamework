package com.alechilles.alecstamework.api;

public enum TameworkApiCapability {
    PROFILES,
    COMMAND_LINKS,
    PROGRESSION,
    PROGRESSION_MUTATIONS,
    POLICY,
    INTERACTION_EXTENSIONS,
    TRAIT_EFFECTS,
    PROFILE_DATA,
    EVENTS,
    /**
     * @deprecated Use Activity API V2 outcomes for new integrations. The capability remains
     * available for released legacy XP subscribers.
     */
    @Deprecated
    COMPANION_XP_EVENTS,
    CONFIG_READ,
    DIAGNOSTICS,
    CAPTURE_POLICY,
    /** Durable revision-fenced profile-data mutations and restart-visible operation queries. */
    PROFILE_DATA_TRANSACTIONS,
    POPULATION_GROUPS,
    /** Process-local loaded-owner counts filtered by population groups. */
    LOADED_POPULATION_GROUP_COUNTS,
    /** Durable owned-profile counts filtered by population groups. */
    DURABLE_POPULATION_GROUP_COUNTS,
    /** Durable world-animal counts, excluding capture items and stored/dead profiles. */
    DURABLE_DEPLOYABLE_POPULATION_COUNTS,
    /** Exact source decrement after either terminal capture roll. */
    CAPTURE_RESOLVED_ATTEMPT_CONSUMPTION,
    /** Successful capture can tame the live NPC and commit command-roster membership. */
    CAPTURE_TAME_AND_LINK,
    /** Separate canonical profile, lease, revive, and extension-data authority. */
    BONDED_COMPANIONS,
    /** Process-local, best-effort filtered Activity API V2 feed. */
    ACTIVITY_FEED_V2,
    /** Revival activities include managed role and group attribution when available. */
    REVIVAL_ACTIVITY_CONTEXT,
    /** Durable companion output operations and pending-output claims. */
    DURABLE_OUTPUT_OPERATIONS,
    /** External admission-policy provider registration and evaluation. */
    EXTERNAL_ADMISSION_PROVIDERS,
    /** Validated managed-content profiles and readiness state. */
    REQUIRED_CONTENT_PROFILES,
    /** External command UI renderers can register with the live runtime. */
    COMMAND_UI_RENDERERS,
    /** External command UI contributors can register with the live runtime. */
    COMMAND_UI_CONTRIBUTORS,
    /** Command UI sessions can issue Tamework-defined action handles. */
    COMMAND_UI_CUSTOM_ACTIONS,
    /** Command UI sessions can host Tamework-managed custom flows. */
    COMMAND_UI_CUSTOM_FLOWS,
    /** External command HUD renderers can register with the live runtime. */
    COMMAND_HUD_RENDERERS,
    /** External command HUD contributors can register with the live runtime. */
    COMMAND_HUD_CONTRIBUTORS,
    /** External husbandry providers can supply bounded action modifiers. */
    HUSBANDRY_OUTCOMES,
    /** Husbandry outcome contexts include the captured tool and support authorization, yield, and wear fields. */
    HUSBANDRY_TOOL_CONTEXT,
    /** Tool outcomes support one bounded output conversion and one extra manual shear. */
    HUSBANDRY_TOOL_BONUSES,
    /** External husbandry providers can supply bounded care bonuses for eligible mood bands. */
    HUSBANDRY_CARE_BONUSES,
    /** Unconditional, unscaled happiness bonus supplied by husbandry outcome providers. */
    HUSBANDRY_FLAT_CARE_BONUS,
    /** Owner-scoped inheritance bonuses and harmful-mutation reroll chances. */
    HUSBANDRY_BREEDING_GENETICS,
    /** External providers can contribute captured-item tooltip and quality presentation. */
    CAPTURED_ITEM_DISPLAY,
    /** External husbandry providers can supply the base reward table rolled for a managed cull. */
    HUSBANDRY_REWARD_TABLES,
    /** A server network can install a shared store that companions follow their owner through. */
    PORTABLE_COMPANION_STORE,
    /** A server network can install a shared store for settings that every server inherits. */
    NETWORK_SETTINGS_STORE,
    /** Owners can share companions with players and registered groups at an access level. */
    SHARED_ACCESS,
    /** Harvest, cull and breeding outcome contexts include the animal's happiness and age stage. */
    HUSBANDRY_OUTCOME_ANIMAL_STATE,
    /** XP awards and level changes for companions, loaded or not. */
    COMPANION_LEVELING,
    /** Role changes for companions, loaded or not. */
    COMPANION_ROLE_CHANGE,
    /** Mods can hold a stored companion so its owner cannot bring it out or abandon it. */
    COMPANION_RESERVATION,
    /** A mod can hear why Tamework gives, takes or exchanges items. */
    ITEM_CHANGE_REASONS
}

