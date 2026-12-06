---
title: "Tamework Settings UI and Persistence"
order: 3
published: true
draft: false
---
# Tamework Settings UI and Persistence

Parent: [Testing and Diagnostics](/mod/alecs-tamework/testing-and-diagnostics) | [Modder Documentation](/mod/alecs-tamework/modder-documentation)

`/tw settings` is the server-facing home for gameplay policy that should not be
duplicated across content packs.

It writes universe-local JSON under
`universe/Tamework/Settings/tamework-settings.json`. That settings file is
separate from the companion store under `universe/Tamework/Companions`;
settings never decide where a companion is.

Edits remain pending until you click **Apply**. A bright amber warning below the
button row marks unsaved changes, with warning icons flashing on and off every
second. The warning clears after a successful apply, when all edits are reverted,
or when **Refresh** reloads the saved settings. Validation or save failures keep
the draft available so you can correct it and try again.

## Experience presets

Selecting a preset fills the form immediately; **Apply** saves it. **Custom**
leaves the current form unchanged. There is no separate Load Preset step.

**Hardcore** enables full adult aging and old-age death for configured animals,
disables revives and recall teleportation, and sets starvation/dehydration damage
to 10%/15% of maximum health per minute. The other standard presets restore
revives and recall teleportation, disable old-age death, and restore the 2%/3%
damage rates. Only Hardcore changes the aging mode. Review the form before applying;
presets preserve ownership, claims, population limits, and other custom policies.

## Population limits

There are two per-player limits. Both use `perPlayerLimitScope` (`PerWorld` or
`Global`), and `0` means no limit. The default for both is `0`.

| Setting | Key in `tamework-settings.json` | Counts |
| --- | --- | --- |
| Max companions out in the world per player | `population.limitPerPlayerDeployedTotal` | Companions that are out in the world, loaded or not, and coop residents. |
| Max companions owned per player | `population.limitPerPlayerOwnedTotal` | Every owned companion: out, stored, in items, in coops, dead and lost. |

- The deployed limit is checked when a change puts a companion out in the world:
  a tame, a summon, a release from a capture item, a revive, a recover, a
  birth, or a tamed spawn. It is also checked when a filled capture item is put
  into a coop. Storing or capturing a companion frees a place. A coop resident
  keeps its place, so a coop's night never frees one and leaving the coop is
  never refused.
- The owned limit is checked when a player gets one more companion: a tame, a
  capture, a provision or a claim. Summoning a companion the player already owns
  is not an owned-limit change.
- A change that adds nothing always passes. A player who is already over a
  lowered limit keeps every companion.
- Each limit has its own message for the player.
- Population groups (`TwPopulationGroupConfig`) keep their own owned and
  deployed limits and are checked as well.

### Upgrading from 4.x

In 4.x, `limitPerPlayerOwnedTotal` counted only the loaded companions out in the
world. In 5.0 that key counts every owned companion, so the old number would be
much stricter. To keep the old meaning, a settings file that has
`limitPerPlayerOwnedTotal` and no `limitPerPlayerDeployedTotal` is changed once
when it is read: the old value becomes the deployed limit and the owned limit
becomes `0` (no limit). The file is saved with both keys, and from then on the
two values are independent. The console logs one line when this happens.

If you edit the file by hand, keep both keys. A file with only the owned key is
read as a 4.x file.

A companion imported from a 3.x or 4.x world that has not been seen since the
import does not count toward the deployed limit until its animal is found. It
counts as owned.

## Claim Integration

The Claim Integration section works with SimpleClaims or QuestLines Claims:

- `simpleClaimsEnabled` (Enable Claim Integration) is the master switch;
- `provider` (Claim Mod) picks the claim mod: `Automatic` (default),
  `SimpleClaims` or `QuestLinesClaims`. Automatic uses SimpleClaims when it is
  installed, otherwise QuestLines Claims when that is installed. A settings
  file without this key, or with an unknown value, uses Automatic, so a server
  that already used SimpleClaims keeps working as before;
- breeding can require a claim;
- taming and breeding use configured per-claim-chunk and total-claim live
  limits; and
- `protectTamedFromNonMembers` (Use the Claim Mod's Damage Rules) applies the
  claim mod's tamed-target damage rules: SimpleClaims' native policy, or
  QuestLines Claims' rule for hurting creatures.

The choice is read at each check, so installing or switching a claim mod needs
no restart. An explicitly chosen claim mod that is not installed makes claim
checks fail safely: breeding and limited taming are refused, damage is allowed.

## Where companions can come out

This section chooses where companions can be released, summoned, recalled,
revived, recovered, tamed or born. Pick **Everywhere except these places** or
**Only in these places**, then list places separated by commas. A place is a
world name, a server id or `server/world`; server ids match only when a network
mod connects the server to a network. Capture items and stored companions still
travel and can be traded in a blocked place, and companions already out stay
where they are.

The list is saved in `tamework-deploy-places.json` next to
`tamework-settings.json`, so a network can share one file. See the Portable
Companions API reference for network use.

## Damage protection

**Block Non-Owner Player Damage** is saved as
`ownership.damageProtection.blockNonOwnerPlayerDamage` and is off by default.
When it is on, an owned companion ignores damage from every player except its
owner, including their arrows and other projectiles. Companions commanded by
another player cannot target it either. Whether the owner can still hurt it is
decided by **Block Owner Damage**, so turn that off too when owners should keep
that ability. **Block All Player Damage If Owned** still blocks every player,
the owner included.

## Sharing

Owners can share their animals with other players (`/tw share`). Two settings in
the Ownership section decide how far that goes on this server.

| Setting | Key in `tamework-settings.json` | Values | Default |
| --- | --- | --- | --- |
| Sharing Enabled | `ownership.sharing.enabled` | `true`, `false` | `true` |
| Highest Sharing Level | `ownership.sharing.highestLevel` | `CARETAKER`, `HANDLER`, `MANAGER` | `MANAGER` |

- With **Sharing Enabled** on, an owner can let other players care for, handle
  or manage their animals. The animals of an owner who shares keep getting
  hungry and thirsty while any of those players is online, even when the owner
  is not.
- With it off, only the owner has access to an animal. Saved shares are kept in
  their file and apply again when sharing is turned back on.
- **Highest Sharing Level** is the most an owner can give: Caretaker (feed,
  water, pet and heal), Handler (also harvest, mount, command and breed) or
  Manager (also rename, cull and use coops). An owner cannot share above it, and
  a share saved at a higher level counts as this level until the setting is
  raised again.

A settings file written before these settings existed has no
`ownership.sharing` section and loads with the defaults. The level name is read
in any letter case; a missing or unknown name counts as `MANAGER`. Both settings
take effect as soon as they are applied, reloaded with `/tw config reload`, or
changed through network settings, where they layer like every other value in
`tamework-settings.json`. Experience presets leave them unchanged.

## Other settings

The same UI continues to own the established taming, ownership, damage,
capture owner requirement, and needs-resource settings. Apply
changes through the UI so validation and settings-file writes use one path.

**Captured companion ownership** replaces the former "Capture Clears Owner" and
"Spawn Sets Owner" toggles. It is one choice, saved as
`ownership.capture.captureItemOwnership`: `FOLLOWS_ITEM` (default, the owner is
whoever holds the capture item, if their limits allow), `OWNER_ONLY` (only the
owner can pick up or release the item) or `CHANGES_ON_RELEASE` (whoever
releases the companion becomes its owner). A settings file that still has only
the old `captureClearsOwner` and `SpawnSetsOwner` values is mapped on load:
cleared owner maps to `FOLLOWS_ITEM`, kept owner with assignment to
`CHANGES_ON_RELEASE`, and kept owner without assignment to `OWNER_ONLY`. See
the TwSpawnerConfig reference for the full rules.

The "Spawn Requires Owner" toggle is retired: the ownership mode alone decides
who may release a captured companion (`OWNER_ONLY` is the restriction). A saved
`ownership.capture.spawnRequiresOwner` value still loads without error and is
ignored for release.

## Mounted flight

**Unlimited Flight Vigour** is saved as `mountedFlight.unlimitedVigour` and is
off by default. When it is on, charged launches, upward flaps and forward boosts
cost no Vigour for any player, and the flight HUD hides the Vigour pips. Boost,
flap and combat ability cooldowns still apply. Experience presets leave it
unchanged.

## Companion Inspect

These settings are saved in `tamework-companion-card.json` next to the settings file and reloaded by
`/tw config reload`.

- **F on a Companion** is what F on an owned companion does for players who have not chosen for themselves: **Inspect**
  opens Companion Inspect (default), or cycle modes as before.
- **Players Can Choose** lets each player pick their own F behaviour in **Your settings** (the gear in the companions window) or
  with `/tw card <card|cycle|default>`. When it is off, everyone uses the server default; a player's saved choice is kept
  and applies again if the option is turned back on.
- **Rename from Inspect** controls the panel's rename pencil. **Needs a naming item** (default) requires an item with
  a naming config, such as a nametag, anywhere in the player's inventory, and uses that item's rules, consumption and
  cooldown. **Free** renames with the default naming rules. **Off** hides the pencil.
- **Free rename name lists** and **Free rename name regions** choose where a free rename's **Random** button gets its
  names. The first lists every loaded `TwNames` asset (Tamework ships `TwNamesDefault`; packs can add more). The second
  picks the regional sets inside them: North American, German, Spanish and Brazilian Portuguese. Both default to
  `TwNamesDefault` with every region, so Random works with Tamework alone. Untick everything in either one to hide
  Random. In the file they are `freeRenameNameLists` (asset ids) and `freeRenameRegions` (`NorthAmerica`, `German`,
  `Spanish`, `BrazilianPortuguese`); leaving a key out keeps its default. Renaming with a naming item still uses that
  item's `RandomNamesId`.

## Companion HUD

**Default HUD Position** sets where the companion HUD appears for players who
have not moved it themselves. Click Edit to open the placement editor: pick a
snap point, nudge the sample into place and click Save. Reset in this editor
returns to the built-in position (top right). Apply or refresh any other
settings changes first, because the settings page closes while the editor is
open.

The default is saved to `tamework-companion-hud.json` next to the settings
file, as a snap point name and an offset:

```json
{
  "point": "TOP_RIGHT",
  "x": -26,
  "y": 218
}
```

Points are `TOP_LEFT`, `TOP`, `TOP_RIGHT`, `LEFT`, `CENTER`, `RIGHT`,
`BOTTOM_LEFT`, `BOTTOM` and `BOTTOM_RIGHT`. Offsets are HUD canvas units
measured from that point (+x right, +y down); the screen is 1080 units tall.
After editing the file by hand, run `/tw reload`. Players who moved their
own HUD keep their spot; everyone else sees the new default within a few
seconds.

## Welcome and announcements

In `/tw settings`, turn off **Welcome and announcements** and click **Apply**
to disable all automatic welcome and update popups. **Refresh** reloads the saved
value, and experience presets leave it unchanged.

You can also set
`"enabled": false` in
`universe/Tamework/Settings/tamework-settings-announcement.json`.
This applies to everyone, including first-time players and future update notices.
Tamework reads the file on each announcement attempt, so no restart is needed.
The setting does not close an already open popup. `/tw news` can still open the
announcement manually.

## Animal progression

The **Animal Progression** section owns one shared owner-offline policy for
needs, aging, harvest readiness, and breeding readiness. The policy has two
modes:

- `OWNER_ONLINE_GRACE_THEN_DECAY` pauses all progression during the configured
  owner-offline grace period, then advances eligible timers at the configured
  multiplier.
- `ANY_LOADED_PLAYER` ignores owner presence. Needs still require a loaded
  animal; aging and readiness timers also advance while the animal is unloaded.

Tamework does not load, keep loaded, or simulate farm chunks in the background.
When an animal's chunk is unloaded, hunger and thirst do not change and no food
or water is consumed. Aging continues at its normal rate, without inventing a
care penalty that the unloaded farm could not process. Harvest and breeding
cooldowns can become ready, but do not accumulate extra harvests or litters;
pairing and birth still wait for loaded parents and world space.

Managed coop production catches up on loading using each resident's saved active
time. Each sweep processes at most 32 production intervals per resident and stops
when the container fills. Captured storage does not earn intervals. The shared
clock excludes server downtime and avoids counting simultaneous world ticks twice.

`Animal Aging` controls adult lifecycle behavior for all configured husbandry
animals. `Aging Disabled` keeps adult animals at full slaughter rewards.
`Freeze at Prime` is the default and stops an animal at its prime stage. `Full
Lifecycle` allows senior progression; enabling `Old-Age Death` then permits a
natural death after the configured senior duration. Natural death uses ordinary
non-slaughter drops and does not grant premium slaughter yield or husbandry XP.

Adult lifecycle durations use real minutes of eligible progression. They do not
scale with the server's day length. Animals in capture items pause progression;
managed coop residents can continue under the shared progression policy. Traded
animals retain their accumulated age.

### Settings-file migration

Settings file version 2 stores this policy under `progression.animal`. On first
load, Tamework migrates version 1's `needs.tickPolicy` mode, grace hours, and
offline multiplier into that section without changing their values. The migration
adds the safe defaults `FREEZE_AT_PRIME` and old-age death disabled. Existing
needs-policy API names remain available for integrations and resolve the same
shared policy.

Revive enablement controls whether dead companions may be revived and lost
companions recovered. Role-scoped `TwCompanionConfig.Command.Revive` supplies
the gameplay cooldown, the exact AND item-cost recipe, and the optional
insufficient-cost message for a revive. Recover is free.

## Player preferences

Each player's own choices are saved by Tamework in
`universe/Tamework/Players/<uuid>.json`: their flute groups and saved views,
where they moved the companion HUD and the Inspect card, their F behaviour and
their Inspect options. They are saved when the player changes one and put back
when the player connects, so they survive servers that turn the engine's player
save off. On a network with a settings store they follow the player from server
to server. Deleting a player's file resets their preferences on a server without
a store.

## Network settings

On a server network whose network mod installs a settings store (see the
[Network Settings API Reference](/mod/alecs-tamework/network-settings-api-reference)),
`/tw settings` shows a network bar under the tabs. Servers without a store, and
without saved network settings, do not show it.

Each setting resolves on its own: this server's override, then the network's
value, then the built-in default. Lists override as a whole. The welcome
announcement switch stays per server. Player preferences are not settings and
follow the player instead (see [Player preferences](#player-preferences)).

- **Publish settings** makes the settings in effect on this server the
  settings of the whole network. Use it once on the server that is set up
  correctly, and again there after a change every server should get. It needs
  the `tamework.config.network` permission or an admin group. If another server
  published first, nothing is written and the newer settings load instead.
- **Apply** always saves to this server. While it follows the network, a value
  that differs from the network's becomes an override, and setting it back to
  the network's value removes the override. The bar shows how many overrides
  the server has.
- **Use network values** drops every override on this server.
- **Leave network** writes the settings in effect into this server's own files
  and stops following the network, so nothing changes at that moment.
  **Rejoin network** follows it again.

Each button asks for a second press. Apply or refresh unsaved form changes
first.

A server that first sees network settings keeps its own values only where they
differ from both the network's value and the built-in default; a value left at
the default follows the network. Each value that changes is logged at `INFO`.
From then on its settings files hold only its overrides, a missing file means
no overrides, and a JSON `null` in one unsets a network value so the default
applies. The network's settings as last read are saved in
`universe/Tamework/Settings/tamework-network-settings.json` and still apply
while the store is unreachable. Other servers pick up a change within a
minute, or at once when the network mod sends a notice.

## Troubleshooting

- If a limit appears wrong, remember what each one counts. The owned limit
  counts every owned companion, including those stored, in capture items, in
  coops, dead and lost. The deployed limit counts companions out in the world,
  loaded or not, and coop residents. Nearby loaded NPCs are not the complete count. A companion
  stuck in a capture item that no longer exists can be resolved with Recall or
  Forget in the panel, or `/tw companions forget|restore`.
- If breeding is denied, verify the Claim Mod setting, the claim in that claim
  mod, and the configured breeding limits.
- Claim damage integration errors fail open; they do not make a target
  invulnerable.
- Tamework 5.0 has no `/tw debug persistence` command; all its subcommands were
  removed. Collect the server log when you report a problem.
  For a world updated from 3.x or 4.x, see
  [World Migration for Server Admins](/mod/alecs-tamework/world-migration-for-server-admins).
