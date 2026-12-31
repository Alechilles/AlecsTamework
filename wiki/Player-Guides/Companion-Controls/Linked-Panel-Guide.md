---
title: "Linked Panel Guide"
order: 5
published: true
draft: false
---
# Linked Panel Guide

Parent: [Companion Controls](/mod/alecs-tamework/companion-controls) | [Player Guides](/mod/alecs-tamework/player-guides)

The linked panel is the side panel that appears with Tamework command tools. For
ordinary flutes it is an owned-companion panel: every owned companion appears
automatically, while each flute remembers which companions are selected for commands.
The page keeps the historic name because existing links and guides use **Linked Panel**.

![Tamework UI Showcase](https://wiki.hytalemodding.dev/storage/mods/019d3092-1857-713f-86a6-60f15c4e0a9e/files/9d39db03-a1d0-4805-8ded-d1a84d8278e8.jpg)

## What the panel shows
The menu shows **50 cards per page** by default. Use **Previous** and **Next** to
browse the rest. Server owners can set **Command panel cards per page** to 1–100
in `/tw settings`. Search, status tabs, sorting, and group selection still apply
to all your companions. Changing pages does not change which animals receive commands.

Use **? Help** at the top of the command menu to open the **Companion Guide**.
Choose a topic on the left to learn about cards, commands and groups, care,
breeding, traits and talents, capture and coops, finding and recovery, bonded
companions, travel and flight, or world utilities. The guide also covers taming,
ownership, selection, and naming for new players.

Example cards use the same controls as your animals' cards, with made-up names
and numbers. Hover over their bars and icons for help. Use the example's
Previous and Next buttons to see other situations. These cards cannot issue
commands or change your companions. Features and controls depend on the animal pack and
server settings. Use the guide's Back or close button to return to the existing
panel without changing its filters or selection.

- Every owned companion in the current panel, including animals not yet selected on
  that flute. Unsupported roles remain visible with their restriction explained.
- Selected and unselected status, with selected companions listed first
- Where each companion is: loaded, unloaded, captured in an item, housed in a
  coop, stored, dead, or `LOST`
- Name, species or role label, and often health or cooldown indicators. A custom companion name remains visible after the companion unloads or the world restarts.
- Group membership when the tool uses groups
- Trait or progression indicators when the mod exposes them
- An optional mod-provided capacity summary in the command-menu header
- Animals with aging enabled show a compact life-stage label and age progress
  bar beside breeding and harvest meters, both in the menu and target HUD.
  The age bar fills within the current stage and resets at the next stage;
  paused aging keeps its position. Timers show hours and minutes, then seconds
  when less than one minute remains.
- In some mods, happiness details including current and target trend, plus active impulse modifiers
- A thin red mark on the happiness meter shows the NPC's configured breeding happiness requirement. Hover over the breeding toggle to see the required happiness on the next line.

The panel reads each companion's status from the server's saved companion
data. Every companion is in exactly one place: out in the world, in a capture
item, in a coop, stored, dead, or `LOST`. Old item data and an expired recall
timer do not override that status.

## Animal images

Regular NPC cards reuse capture-image rules for current or saved appearance.
Tamework registers hidden display-item aliases for these existing images so the
panel can show them without captured-item metadata or duplicate textures.
These are static images, not live model previews; available variants depend on
the animal pack. Bonded-roster cards use the same capture-image rules for their
saved appearance.

## Bonded roster layout

Bonded rosters have one toolbar with **All**, **Active**, **Stored**, and **Dead**
tabs, name search, and default/name/species sorting. The left column contains
command assignments. Active-capacity information comes from the roster policy;
when several capacity groups apply, hover over the capacity label for details.

Each card keeps the companion's name across the header, with its portrait,
health, traits, level, and talent controls below. These temporary summons do not
show happiness, hunger, or thirst meters. Stored health is muted, and dead
companions retain an empty health bar. The right side shows summon state and the
available **Summon**, **Dismiss**, or **Revive** action with a matching icon.
Finite summon sessions and cooldowns show their remaining time above a progress
bar. Clicking the card's X opens permanent deletion confirmation; **Cancel**
returns to the normal card without deleting the companion.

## Live bonded progression

When a bonded companion is active, its row shows its current level, XP, and
available talent points from that exact live companion. These updates are
grouped so the panel stays responsive while you use its controls. Stored and
dead companions continue to show their saved progression snapshot.

## Talent points

You can open the talent tree for your loaded, tamed companions as soon as you
tame them. They do not need to be selected on the command flute first.

You can also open the talent tree and spend or reset points for your dead and
`LOST` ordinary companions. The changes are saved with the companion and are
applied when you revive or recover it. In Owned mode, an item link is not
required. Normal talent requirements still apply. Bonded companions use the
talent controls on their own roster cards.

A living companion that is not loaded must load before you can spend its
points.

## Companion tabs and selection

Ordinary flutes show one owned-companion list with these status tabs. Each tab shows
the number of animals matching your current search and nearby filter; the current
tab has a green highlight:

- **In World**: living companions that are not captured or housed in a coop
- **Stored**: captured or cooped companions
- **Lost / Dead**: companions in either recovery state
- **All**: every owned companion

The panel title shows this flute's selected count and its total displayed records.
The tab counts follow the current **Nearby only** setting and search text, so they
can be lower than your full roster.

Selected companions appear before unselected companions in every tab. The selected
state belongs to the physical flute, so two flutes can keep different working sets.
Left-clicking an owned NPC while holding the flute toggles its selection, and the
selection button on its card does the same. Role, tame, ownership, and per-item
selection limits still apply. A specialized flute can show an owned companion while
explaining that its command set does not support that companion.

Use **Nearby only** to narrow the current tab without changing selection. The search
field matches the companion name, species, or group as one literal search. Tabs,
nearby filtering, search, and sorting only change what is visible; they never change
which companions receive commands.

The separate bonded-companion panel keeps its own roster states and controls.

Capture and cooping preserve the flute's selection. Stored companions do not
receive commands; selection resumes when they return to the world under your
ownership. Carrying a new captured animal does not automatically select it.
Captured cards still let you view and edit your groups. These groups belong to
you and do not grant command control over another player's animal.

Captured and cooped cards show saved health when current and maximum health are
available. Older coop records that saved only a percentage show the storage
label until the animal returns to the world and enters a coop again.

## Being located after the update

After a server updates from Tamework 3.x or 4.x to 5.0, Tamework looks for each
companion that was left out in the world. Until one is found, its card shows
**Being located after the update** in place of a position, and **Recall** and
**Recover** are refused for it with a message. You do not need to walk to your
animals. On a large world this can take a while.

Once a companion is located, its card shows its world and position and
everything works normally. A companion that cannot be found anywhere becomes
`LOST`, and you can **Recover** it.

## Finding captured animals

In Linked and Owned modes, captured, cooped, and unloaded animals show location
details directly on their cards, replacing the unused status and cooldown area.
Coop occupants show recorded world and block coordinates; unloaded animals show
their last known location. Loaded animals keep the **Locate** action.

Capture sightings name the item and storage container when known, for example
**Soul Lantern in Wooden Chest**. Player-held items name the carrier; dropped
items show their recorded position. Older sightings use generic labels until
the item or container is observed again.

The Locate window hides unused sections and shrinks to fit. Capture items in a
player's inventory show the holder without empty world or coordinate fields.
Container and dropped-item results include their location and retain last-seen
details when the holder is unloaded.

Inline cards show **World:** and labeled **X**, **Y**, and **Z** coordinates,
without an observation timestamp. Click the copy icon to switch to a selectable
text field containing the plain coordinate tuple; click it again to restore the
labels. When you are in the same world, a line below the coordinates shows rounded
horizontal distances from you, such as **1550m north, 780m west**. These distances
update with the card and use the saved or observed location. Captured animals use
the heading **Captured**. Cards do not load distant chunks or check inventories as they refresh.
The Locate action verifies the recorded holder when available. **Unknown** means
no usable item sighting is available; it does not mean the
animal died or the item was destroyed. Capture items filled on older versions
that have not been seen since, and storage provided by other mods, may have no
known location.

Item sightings survive normal restarts, but are only hints until verified again.
The tracker uses load and item-change events, with no recurring world or inventory
scans. It keeps a bounded cache, so older sightings can expire from the cache.

## Sorting and filtering
- Sort modes include default order, name, species, group, happiness, hunger, and thirst.
  Selected companions remain first for every sort.
- Care sorts show the lowest percentage first within the selected and unselected sections. Unknown
  values sort last. Unloaded companions use their last-known saved values.
- The ordinary companion panel has a single literal search field for name, species,
  and group. Some legacy tools still expose separate filter modes.

## Selected vs unselected
- Selected companions stay part of normal bulk command dispatch.
- Unselected companions remain owned and visible but are excluded from bulk commands
  on that flute.
- Unselected rows can still appear in the panel so you can manage them individually.
- The group sidebar can quickly select all companions, clear the current flute's
  selection, or select one group's members. Group selection is a one-time operation;
  individual toggles can adjust it afterward.
- Generic companion panels include a `Highlight selected` setting. It starts off.
  When enabled, loaded selected companions show an indicator above their heads
  while you hold that command tool. Only you see the indicator. Its color matches
  each companion's group; ungrouped companions use neutral gold. The indicator
  is hidden while someone rides the companion and returns after dismount.

## Per-row actions
- `Recall` brings a living companion to you. One in your world is moved; one in
  another world reappears next to you from its saved state. On a captured card,
  `Recall` takes the companion out of its capture item and puts it next to you
  (see "Captured companions" below).
- `Set Home`
- `Return Home`
- `Revive` brings back a dead companion when the companion policy and death
  cooldown allow it. It can show a confirmation with exact item costs.
- `Recover` brings back a `LOST` companion from its saved state. It is free. It also brings back a
  `Stored` companion that has no `Summon` button.
- The red X opens `Release` in the generic companion tabs. `Cull` also appears for loaded, living animals. Use the selection toggle to leave an animal out of commands without releasing it.
- `Release` replaces Abandon and permanently frees the ownership slot, including when the animal is off-screen. Loaded animals are removed immediately. Coop occupants can be released too. For a captured companion the red X offers `Forget` instead.
- Action buttons share normal and hovered frames. Flight, shoulder, and breeding icons show the current mode.

## Special statuses
- `Reserved` means another mod is using this stored companion, for example on an expedition. The card can
  show the reason. You keep the companion, but you cannot bring it out or abandon it until that mod gives it
  back. If it never does, ask a server admin.
- `Unloaded` means the companion is not currently loaded near you, but the tool still knows about it.
- `Captured` means the companion is in its filled capture item. Release that
  item normally or use a supported managed-coop item intake.
- `In Coop` means the companion is housed in a configured coop. It comes out
  when the coop lets its residents roam, or when the coop block is broken. If
  the coop is gone, `Recall` restores the companion next to you from its saved
  state.
- `Attempting recall` means Tamework is loading the area where an unloaded
  companion was last seen so it can move it to you. The timer shows the time
  left. If the animal does not turn up in that time, the companion reappears
  next to you from its saved state. A recall never makes a companion `LOST`.
- `Being located after the update` is explained above.
- `Dead` means the companion died. `Revive` becomes available when revival is
  enabled and the configured cooldown ends.
- `LOST` means the companion's animal is gone without a death, and Tamework
  kept its saved state. This happens when the animal was removed from the
  world, when a portal or instance world it was in closed, when its filled
  capture item despawned or fell out of the world, or when it could not be
  found after an update from an older version. Use `Recover`. A companion is
  never `LOST` just because it is off-screen or far away.

### Captured companions

A captured companion always keeps an owner while it is in its item, and it
still counts toward that owner's "companions owned" limit. Who the owner is
when the item changes hands depends on your server's captured companion
ownership setting; see
[Naming, Capture, and Command Items](/mod/alecs-tamework/naming-capture-and-command-items).
When the owner changes, the card moves to the new owner's panel.

Tamework cannot see every way an item can disappear. If a capture item is gone
(deleted, lost in a rollback, destroyed by another mod) but its companion still
shows as `Captured`, use its card:

- `Recall` restores the companion next to you from its saved state. If the
  item still exists somewhere, it becomes an empty capture item.
- `Forget` (the red X on a captured card) permanently gives up the companion
  and frees its ownership slot. Any surviving copy of the item becomes empty.
  It asks for confirmation.

A wild animal caught with an item that does not tame it has no owner. Its card
appears only while you carry the item, and it is read-only until the animal is
released.

## Group tools
- Groups are shared by the player's ordinary compatible flutes.
- A companion can belong to multiple groups or none. Use the card's native multi-select
  group dropdown to toggle memberships inline; it does not open another page.
- The group manager lets you create, rename, recolor, or delete groups. **Add group**
  opens creation, and **Clear selection** affects only the current flute's recipients.
- Left-click a group to select only its members for the current flute. Right-click
  another group to add its members without clearing your current selection, including
  individually selected animals. Right-clicking from an empty selection selects that
  group. Both actions respect the flute's supported animals and selection limit.
- Groups are highlighted when all their eligible animals are selected. Selecting
  groups does not change group memberships.
- Groups organize the command UI. They do not change companion storage or owner limits.

## Moving the companion HUD and card
The companion HUD is the card that appears when you hold your command item and
look at a companion. To move it, click the gear at the top of the panel to open
**Your settings**, then click **Move** next to **Companion HUD**. The **Move**
button next to **Companion Inspect** moves the Companion Inspect panel that F opens in the same way; it
opens in its new place the next time you open it.

- Pick one of the nine snap points to send the HUD to a corner, an edge or the
  middle of the screen.
- Use the arrows to nudge it. Choose a step of 1, 10 or 50 for fine or large
  moves.
- Click Save to keep the new spot, or Cancel to keep the old one. Reset puts
  the HUD back in the server's default place (top right unless the server
  owner changed it).

The position is saved to your character, so it only changes your screen. On a
narrower screen the HUD stops at the edge instead of going off screen.

## Practical tips
- If a companion is dead, use `Revive` when it becomes available. Review the
  exact cost confirmation when one is configured. If it is `LOST`, use
  `Recover`.
- If a row says `Attempting recall`, let the current attempt finish before
  trying again.
- If a row says `Captured`, release the filled item. If the item is gone, use
  `Recall` or `Forget` on the card. If a row says `In Coop`, wait for the coop
  to let the companion out, or break the coop block. If the coop is gone, use
  `Recall` or `Release` on the card.
- If the row stays unselected, check whether you intentionally toggled it off for bulk commands.
- If nearby actions appear only sometimes, move closer and confirm the creature is loaded and owned by you.

## Related Pages
- [Command Radial and Controls](/mod/alecs-tamework/command-radial-and-controls)
- [Naming, Capture, and Command Items](/mod/alecs-tamework/naming-capture-and-command-items)
- [Troubleshooting for Players](/mod/alecs-tamework/troubleshooting-for-players)

> [Screenshot Placeholder: Linked panel showing loaded, unloaded, captured,
> coop, stored, dead, and Lost rows]



Compact cards use separate areas for passive traits and captioned actions. The level sits
above the health bar. Happiness, hunger, thirst, and applicable breeding and harvest
cooldowns share a flat status row; unknown off-screen cooldowns are not shown.
