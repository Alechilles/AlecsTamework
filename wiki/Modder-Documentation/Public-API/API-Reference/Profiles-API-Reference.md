---
title: "Profiles API Reference"
order: 3
published: true
draft: false
---
# Profiles API Reference

Parent: [API Reference](/mod/alecs-tamework/api-reference) | [Public API](/mod/alecs-tamework/public-api)

> **API `3.0.0`**
> Profiles are read from the companion store. Snapshot reads return a small
> description, not the full body snapshot.

Capabilities: `PROFILES`, and `COMPANION_RESERVATION` (reservations, since 6.4.0)

## Entry Point
`TameworkApi.profiles() -> NpcProfilesApi`

## Methods
- `Optional<String> resolveProfileId(UUID npcUuid)`
- `Optional<NpcProfileView> getByProfileId(String profileId)`
- `Optional<NpcProfileView> getByNpcUuid(UUID npcUuid)`
- `Optional<String> getActiveSnapshot(String profileId, String snapshotType)`
- `Set<String> listActiveSnapshotTypes(String profileId)`
- `reserve`, `unreserve` and `reservation`, see [Reservations](#reservations)

## `NpcProfileView`
- `profileId`
- `currentNpcUuid`
- `ownerUuid`
- `ownerName`
- `roleId`
- `displayName`
- `customName`
- `tamed`
- `coopId`
- `coopSlot`
- `toolIds`
- `activeSnapshotTypes`
- `lastUpdatedAtMs`

## Notes
- Values are detached immutable snapshots (`record` + defensive copies).
- Every read is synchronous and safe from any thread.
- A profile ID is a UUID as text. A blank or unparsable ID, and a released
  companion, read as "no profile".
- Prefer `profileId` for long-lived references; NPC UUIDs can change.
- `tamed` is true for every companion that has an owner and is not released.
- `coopId` is set only while the companion is housed. It is the coop's
  position as `world:x:y:z`, not an asset ID.

## Active snapshots

A companion has at most one active snapshot type. It comes from where the
companion is:

| Location | Snapshot type |
| --- | --- |
| In a capture item | `capture` |
| Dead | `death` |
| Lost | `lost` |
| Anywhere else | none |

`getActiveSnapshot(profileId, type)` returns a small JSON description built
from the companion's record: `snapshotType`, `profileId`, `roleId`,
`createdAtMs`, `updatedAtMs`, and, when known, `ownerUuid`, `displayName`,
`customName`, `cause`, `diedAtMs`, and `reviveAvailableAtMs`. The full body
snapshot is not exposed. Do not build a second lifecycle state from it.

## Reservations

A mod can hold a companion that belongs to a player: for an expedition, a
daycare, a trade listing, or to keep the original of a fusion. The owner keeps
the companion and sees it in storage as reserved, but cannot summon, recover or
abandon it until your mod lets go. Check the `COMPANION_RESERVATION` capability
first.

- `CompletableFuture<CompanionReservationResult> reserve(String profileId, String namespace, String reasonKey)`
- `CompletableFuture<CompanionReservationResult> unreserve(String profileId, String namespace)`
- `Optional<CompanionReservation> reservation(String profileId)`

```java
api.profiles().reserve(profileId, "my-mod", "myMod.reserved.expedition").thenAccept(result -> {
    if (result.applied()) {
        // Saved. Go back to the world thread before you touch the world.
    }
});
```

- `namespace` is your mod's own id, by the rules of the
  [Profile Data API](/mod/alecs-tamework/profile-data-api-reference). One mod
  can hold a companion at a time, the first one wins, and only the same
  namespace can end the hold.
- `reasonKey` is a translation key for what the owner reads on the card, such
  as "On an expedition". With `null`, or a key that does not resolve, the card
  says "Reserved".
- `reserve` works on stored companions and on ones that are out. A companion
  that is out is stored and reserved in one step, so its owner cannot act in
  between. This does not start a summon cooldown.
- `unreserve` leaves the companion in storage. Its owner brings it out with
  Summon, or with Recover when it is a regular companion without a command
  roster.
- Both calls can be repeated. Calling `reserve` again changes the reason.
- XP, level, role and profile data calls still work on a reserved companion.
- A reserved companion still counts toward its owner's owned limits, but not as
  out in the world.
- There is no time limit. The hold survives restarts, and it moves with the
  companion between the servers of a network. Every server there needs Tamework
  6.4.0 or newer to enforce it.
- To hold two companions, reserve one and then the other, and unreserve the
  first when the second is refused.
- If your mod is removed, an admin can end its holds with
  `/tw companions unreserve`.

| Status | Meaning |
| --- | --- |
| `APPLIED` | Done and saved, or there was nothing to change. |
| `NOT_FOUND` | No profile has this id, or it was released. |
| `RESERVED_BY_OTHER` | Another mod holds the companion. |
| `UNSUPPORTED` | It is in a capture item or a coop, dead, or a regular companion that is lost. Also returned when reservations are not available. |
| `NOT_STORABLE` | It is out and has no saved state it could be stored from. |
| `INVALID_ARGUMENT` | The profile id or the namespace is not valid. |
| `ERROR` | The change could not be saved. Try again later. |

Any status other than `APPLIED` changed nothing. The calls work from any
thread, and their futures never fail.

## Saved owner trait pages

`getOwnedTraitSnapshots(UUID ownerUuid, int offset, int limit)` returns
`CompletionStage<Optional<List<OwnedTraitSnapshot>>>`. The built-in implementation
accepts a non-null owner, offset >= 0, and limit 1..64. It reads saved state without
loading NPCs. Rows are sorted by profile ID and include captured, stored, housed, lost, and
live companions, but exclude released and dead companions. This list is not an admission-capacity count.

An empty optional means unavailable; a present empty list means no matching rows.
Each immutable row exposes `profileId`, `roleId`, `displayName`, `traitConfigId`,
`traits`, `traitDataAvailable`, and `snapshotCreatedAtMs`. Missing or invalid trait
data remains explicitly unavailable. Values describe the latest decodable saved
full-state snapshot, not necessarily current live values.

The method has a default unavailable implementation for older API implementers.
In 3.0.0 the stage is already complete when it is returned. Still treat it as
asynchronous: return to the original world and revalidate the player/page
before changing UI. Pagination
can shift when ownership changes; it is not a durable cursor.

## Related Pages
- [Public API Overview](/mod/alecs-tamework/public-api-overview)
- [Read Saved Home Position and Show a Waypoint Recipe](/mod/alecs-tamework/read-saved-home-position-and-show-a-waypoint-recipe)
- [Build Companion Inspector UI Card Recipe](/mod/alecs-tamework/build-companion-inspector-ui-card-recipe)


