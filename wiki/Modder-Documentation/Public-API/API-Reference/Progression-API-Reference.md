---
title: "Progression API Reference"
order: 6
published: true
draft: false
---
# Progression API Reference

Parent: [API Reference](/mod/alecs-tamework/api-reference) | [Public API](/mod/alecs-tamework/public-api)

> **API `4.0.0`**
> This reference tracks the current `progression()` contract in `TameworkApi`.

Capabilities: `PROGRESSION`, `PROGRESSION_MUTATIONS`, `COMPANION_LEVELING` (XP and level changes, since 6.3.0),
`COMPANION_ROLE_CHANGE` (role changes, since 6.3.0)

## Entry Point
`TameworkApi.progression() -> ProgressionApi`

## Read Methods
- `Optional<ProgressionView> getByProfileId(String profileId)`
- `Optional<ProgressionView> getByNpcUuid(UUID npcUuid)`

## Mutation Methods
- `setHappiness(profileId|npcUuid, value)`
- `applyHappinessDelta(profileId|npcUuid, delta)`
- `setNeeds(profileId|npcUuid, hunger, thirst)`
- `setBreedingReady(profileId|npcUuid, ready)`
- `rerollTraits(profileId|npcUuid)`
- `setTraits(profileId|npcUuid, traitValues)`
- `refreshLifeStage(profileId|npcUuid)`
- `setStoredAttachments(profileId|npcUuid, attachmentSelections)`
- `syncStoredAttachments(profileId|npcUuid)`
- `awardXp(profileId|npcUuid, amount)` and `setLevel(profileId|npcUuid, level)`, see
  [XP and level changes](#xp-and-level-changes)
- `changeRole(profileId|npcUuid, roleId)`, see [Role changes](#role-changes)

## `ProgressionMutationResult`
- `status`: `APPLIED`, `NOT_FOUND`, `NOT_LOADED`, `INVALID_ARGUMENT`, `UNSUPPORTED`, `ERROR`
- `message`: compact result detail
- `progression`: detached post-mutation snapshot when available

## `ProgressionView` Subviews
- `happiness`
- `needs`
- `breeding`
- `lifeStage`
- `leveling`
- `talents`
- `traits`
- `attachments`

Each subview is optional and only present when the target NPC has that system active.

## Notes

- Reads and mutations target live loaded NPC state, except `awardXp`, `setLevel` and `changeRole`, which also reach
  stored companions.
- Use `profileId` when you need stable targeting across UUID remaps.
- Treat `UNSUPPORTED` and `NOT_LOADED` as expected runtime states, not fatal errors.
- `applyHappinessDelta` changes
  underlying mood without removing active timed effects. Display limits can hide
  the change until an effect expires; ordinary environmental convergence still applies.
- `setHappiness` explicitly rebases happiness and clears existing timed effects
  on reconciliation. Method signatures, capabilities, and mutation statuses are unchanged.

## XP and level changes

Added in Tamework 6.3.0. Use these for quest rewards, XP potions, training and similar features.
Check the `COMPANION_LEVELING` capability first.

- `CompletableFuture<CompanionLevelingResult> awardXp(String profileId | UUID npcUuid, double amount)`
- `CompletableFuture<CompanionLevelingResult> setLevel(String profileId | UUID npcUuid, int level)`

The same call works whether the companion is out in the world, stored, dead, lost, in a capture item or in a coop.
Use the profile ID for one that may not be out, because only a companion in the world has an NPC UUID.

```java
api.progression().awardXp(profileId, 250.0).thenAccept(result -> {
    if (result.applied() && result.after().level() > result.before().level()) {
        world.execute(() -> announceLevelUp(playerId, result.after().level()));
    }
});
```

`CompanionLevelingResult` has `status`, `message`, the `LevelingView` `before` and `after` (null unless the status is
`APPLIED`) and `talentsReset`.

| Status | Meaning |
| --- | --- |
| `APPLIED` | The change was made. |
| `NOT_FOUND` | No such profile, or the companion was released. |
| `NOT_LOADED` | It is out in a part of the world that is not loaded, or it was never summoned. Nothing changed. |
| `INVALID_ARGUMENT` | The amount is not above zero, the level is below 1, or the ID is not valid. |
| `UNSUPPORTED` | Leveling is off, the role has no enabled leveling config, or the companion cannot level. |
| `ERROR` | Nothing was applied; the server log has the cause when there is one. |

- **Threads:** call from any thread, system callbacks included. Never block a world thread on the future: a loaded
  companion is changed on its world's next free moment. The future completes on whichever thread made the change, so
  use `world.execute` before you touch entities.
- **Amount:** `awardXp` adds exactly `amount`. The config's `XpSources` settings do not change it. XP earned at the
  maximum level still adds to the total.
- **Level:** `setLevel` moves to the start of the level. A level above the role's maximum becomes the maximum.
- **Talents:** when `setLevel` picks a level that does not allow the talents the companion has, all of them are
  refunded and `talentsReset` is true.
- **Events:** an award to a loaded companion sends the usual XP events with source `CUSTOM`. A listener that awards
  companion XP itself should ignore that source, or it will answer its own awards. An award to a companion that is not
  in the world sends no event, because the events name a live NPC. `setLevel` never sends an XP event.
- **Capture items:** the level in a filled item's tooltip was written at capture, so it stays the old one until the
  companion comes out. The companion itself has the new level.

## Role changes

Added in Tamework 6.3.0. Use this for evolutions, curses, seasonal forms and similar features.
Check the `COMPANION_ROLE_CHANGE` capability first.

- `CompletableFuture<CompanionRoleChangeResult> changeRole(String profileId | UUID npcUuid, String roleId)`

The companion turns into another NPC role and stays the same companion: owner, name, traits, links and profile ID are
kept. The same call works whether it is out in the world, stored, dead, lost, in a capture item or in a coop. A stored
companion shows its new form when it next comes out.

```java
api.progression().changeRole(profileId, "MyMod_Dragon_Adult").thenAccept(result -> {
    if (result.status() == CompanionRoleChangeStatus.LIMIT_REACHED) {
        world.execute(() -> tellPlayer(playerId, result.messageKey()));
    }
});
```

`CompanionRoleChangeResult` has `status`, `message`, `roleBefore`, `roleAfter`, `talentsReset` and `messageKey` (the
translation key to show a player when a limit refuses the change).

| Status | Meaning |
| --- | --- |
| `APPLIED` | The companion has the new role. Also returned when it already had it. |
| `NOT_FOUND` | No such profile, or the companion was released. |
| `NOT_LOADED` | It is out in a part of the world that is not loaded, or it was never summoned. Nothing changed. |
| `INVALID_ARGUMENT` | The role does not exist or cannot be spawned, or the ID is not valid. |
| `LIMIT_REACHED` | A population group or an admission provider refuses the new role for this owner. |
| `UNSUPPORTED` | It is growing up, ridden or dying, or the role is outside its bonded family. |
| `ERROR` | Nothing was applied, or a loaded companion did not come back with its new role in time. Read its role before you try again. |

What changes with the role:

- **Level:** the level and the progress to the next one stay, counted on the new role's XP curve. Only a lower maximum
  level takes levels away.
- **Talents:** kept when both roles use the same talent tree. Otherwise all points are refunded and `talentsReset` is
  true.
- **Health:** keeps its percentage of the new maximum.
- **Look:** attachment choices stay where the new model has the same options.
- **Growth:** the new role becomes its adult role, so growth does not switch it back. A baby or adolescent is refused
  until it is an adult.
- **Limits:** a full population group refuses the change. Moving within a group the companion is already in is fine.
- **Capture items and coops:** a filled capture item keeps its old name and icon until the companion comes out. To
  capture it again, the item must allow the new role. A coop that does not accept the new role lets the animal out in the
  morning and does not take it back.
- **Server networks:** update every server first. A server on an older Tamework shows a changed companion with its old
  model.
- **Entity:** a loaded companion keeps its NPC UUID but gets a new entity reference, so look it up again afterwards.
- **Threads:** the same rules as `awardXp`. The role swap of a loaded companion takes a few ticks.

`changeRole` plays no effect of its own. For an animation or particles, start them first and call it when they end.
A role can also change itself in its own NPC behavior with the game's `Role` action, which needs no API call.

## Happiness explanation

`HappinessView.presentation()` exposes current/min/max/base/target values, active
effects, inactive configured effects, and whether food effects are exclusive.
Effects contain an ID, label, signed value, and kind. Values use the same evaluated
inputs and disposition adjustment as happiness calculation. The previous
nine-argument `HappinessView` constructor remains available and supplies an empty
presentation. Existing accessors are unchanged; consumers that inspect record
components or serialized shape must account for the added component.

The default companion tooltip shows active labels in white, positive/negative
values in green/red, and inactive effects in gray under **All effects**. Food
parameter matches resolved only at consumption time are not enumerated as inactive
items. Saved/unloaded values remain last-known data.

## Related Pages
- [Public API Overview](/mod/alecs-tamework/public-api-overview)
- [Increase Mob Happiness from Custom Interaction Recipe](/mod/alecs-tamework/increase-mob-happiness-from-custom-interaction-recipe)
- [Decrease Mob Happiness from Negative Event Recipe](/mod/alecs-tamework/decrease-mob-happiness-from-negative-event-recipe)
- [Set Hunger and Thirst from Custom Feeding Recipe](/mod/alecs-tamework/set-hunger-and-thirst-from-custom-feeding-recipe)
- [Force Breeding Ready from Custom Ritual Recipe](/mod/alecs-tamework/force-breeding-ready-from-custom-ritual-recipe)
- [Reroll Traits and Show Values Recipe](/mod/alecs-tamework/reroll-traits-and-show-values-recipe)
- [Apply Attachment Preset from Custom UI Recipe](/mod/alecs-tamework/apply-attachment-preset-from-custom-ui-recipe)



## Productive trait read data (development)

`TraitValueView` retains `id`, `value`, `effectKey` and its original three-argument
constructor. The development view also supplies `defaultValue`, `breedingMin`,
`breedingMax`, `meritDirection`, `signedMerit`, and `outputYieldBonus`.

- `meritDirection` is +1 for higher-is-better, -1 for lower-is-better, or 0 for
  an unknown/unscored effect. Appetite and thirst decay use -1.
- `signedMerit` normalizes the stored value around the definition default toward
  its corresponding breeding endpoint, then clamps to [-1,1] and applies the
  useful direction. It does not mutate the stored value.
- `outputYieldBonus` is the authoritative Size meat/hide delta, bounded to
  [-0.25,0.25]; it is zero for other traits. Size changes no food cost, fleece,
  egg, or milk output. This field is not an animal star rating.

Missing definitions return neutral display data. Existing integrations may keep
using the original constructor and accessors; their new fields are neutral.
The pure `TraitModifierService.resolveSizeMeatHideYieldBonus(definition, value)`
helper and the component-based reward resolver use the same formula as this view.
