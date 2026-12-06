---
title: "MountedFlight NPC Integration Guide"
order: 10
published: true
draft: false
---
# MountedFlight NPC Integration Guide

Parent: [System Integration](/mod/alecs-tamework/system-integration) | [Modder Documentation](/mod/alecs-tamework/modder-documentation)

MountedFlight lets a player ride and fly an ordinary Tamework NPC. The server
flies the real NPC and the player sits on it as a passenger, with a follow
camera and a set of rebindable flight keys. The NPC is not replaced or copied:
it keeps its owner, name, health, inventory, needs, traits, and other
companion state for the whole flight.

While it is flown, Tamework moves the NPC to the inert `Empty_Role` so its own
AI stops. That state is temporary. Tamework does not use it as the NPC's saved
companion identity. Existing companions keep their canonical role, and a new
saved profile waits until the real role is visible.

Use this for dragon-style companions and other rideable NPCs that should fly
under the rider's control. MountedFlight needs Hytale 0.8.

## What You Need

- Tamework installed as a dependency for the server and clients.
- A tamed, owner-mountable NPC role that already uses the optimized
  `TameworkInteract` path. See [Interaction Paths and Role Wiring](/mod/alecs-tamework/interaction-paths-and-role-wiring).
- A `TwMountedFlightConfig` asset under `Server/Tamework/MountedFlight/`.
- A valid server model asset for the flight model when `Model.ApplyModel` is
  enabled.
- The player's selected hotbar item must be Tamework's
  `Tamework_Flightmasters_Talisman` when they mount. Include a way for players
  to obtain that item in your modpack's normal progression. The talisman only
  unlocks the flight; the controls are flight keys.

## 1. Add the Mount Interaction

MountedFlight starts from the normal optimized `Mount` interaction; it does not
need a species-specific Java action. Give the role a `TwInteractionConfig` with
a `Mount` entry. This minimal config keeps the usual tamed, owner, mountable,
and crouching gates explicit:

```json
{
  "Enabled": true,
  "RoleIds": ["MyMod_Tamed_Dragon"],
  "Interactions": [
    {
      "Type": "Mount",
      "RequireTamed": true,
      "RequireOwner": true,
      "RequireMountable": true,
      "RequireCrouching": true
    }
  ]
}
```

The role must also run `TameworkInteract` when a player interacts with it.
Starting from Tamework's role template is the simplest route: it already
contains the interaction instruction and prompt wiring. If your role uses a
custom template, add `TameworkInteractPrompt` for prompt updates and invoke
`TameworkInteract` after locking the interaction target.

## 2. Enable MountedFlight on the NPC Role

On the tamed/rideable role, set these parameters:

```json
"IsMountable": { "Value": true },
"MountMode": { "Value": "TameworkMountedFlight" },
"MountedFlightConfig": { "Value": "MyMod_Dragon_MountedFlight" }
```

`MountedFlightConfig` is the asset id of the config in the next step. Keep this
id explicit. A blank, disabled, or unresolved id falls back to Tamework's
active profile, which can make one NPC unintentionally inherit another pack's
flight tuning.

The source role must still be a normal mountable Tamework NPC. MountedFlight
runs its own preflight check and refuses to start when the profile's flight
model is missing, when either participant is dead, or when either entity
already has a native, ride, mounted-glide, or MountedFlight mount session.

## 3. Create a Flight Profile

Create `Server/Tamework/MountedFlight/MyMod_Dragon_MountedFlight.json` in your
mod. A child of the shipped default profile is the safest starting point:

```json
{
  "Parent": "Tamework_Mounted_Flight_Default",
  "Enabled": true,
  "Model": {
    "ApplyModel": false
  },
  "Handling": {
    "CameraDistance": 12.0
  },
  "RiderVisual": {
    "SeatOffsetY": 3.2,
    "SeatOffsetZ": 0.0
  }
}
```

The filename becomes the config id, so the example above resolves as
`MyMod_Dragon_MountedFlight`. Omitted sections and nested fields inherit from
`Tamework_Mounted_Flight_Default`; author only the handling, movement, Vigour,
launch, sound, VFX, trail, rider, or dismount settings that need to differ.

With `Model.ApplyModel` off, the NPC flies in its own model. Other players see
the real rider on the seat set by `RiderVisual.SeatOffsetX`, `SeatOffsetY`,
and `SeatOffsetZ`, measured from the NPC's origin. Set the seat for your
model's back. A profile that turns `ApplyModel` on must also set
`Model.ModelId`: a profile whose flight model does not resolve cannot be
mounted.

For the complete setting descriptions and default balance, see the repository's
[Mounted Flight reference](https://github.com/Alechilles/AlecsTamework/blob/main/docs/Mounted-Flight.md).

## 4. Optional: Draw the Rider on a Flight Model

To show the rider in their own skin and armour on the creature, give the
profile a flight model and turn on both switches:

```json
"Model": {
  "ApplyModel": true,
  "ModelId": "MyMod_Dragon_MountedFlight"
},
"RiderVisual": {
  "ShowRider": true
}
```

For the flight, the NPC then takes `ModelId` as its model, at its own scale,
and Tamework draws a stand-in copy of the rider on it. The real player is
hidden from other viewers. Trails and the rider's-eye view at the rider's head
also need this setup. In the rider's-eye view the rider's own game does not
draw the stand-in, so it stays out of the picture; other players still see it.

The stand-in rider uses the player's node names. Namespace the model nodes
that overlap the player rig, so the creature's animations do not move the
stand-in rider's skin, cosmetics, and equipment. Run the generator from the
Tamework repository, substituting your mod root and source server-model id:

```text
python scripts/tools/mountedflight_namespace_assets.py --mod-root "C:\Path\To\MyMod" --model-id MyMod_Dragon
```

It creates a `MyMod_Dragon_MountedFlight` server-model variant and matching
model and animation copies. By default it preserves `MountAnchor` and prefixes
the nodes that collide with the rider's rig with `AF_`. Point `Model.ModelId`
at the generated model id.

## Player Controls and Lifecycle

Players select Flightmaster's Talisman, crouch-interact with their companion,
and then use the flight keys. These are the defaults; each one can be rebound
in the keybind settings:

- Mouse: steer. The creature turns toward where the rider looks.
- W, A, S, D: move. In flight W speeds up and S brakes, then flies backward.
- Space: tap to hop on the ground, hold and release to launch, hold in flight
  to flap upward.
- Left Ctrl: descend.
- Left Shift: sprint on the ground, boost in flight. Q also boosts, and takes off
  from the ground.
- Left Alt: hold to walk on the ground.
- E and R: the profile's `Ability2` and `Ability3` combat abilities.
- C: hold to look around without steering. V: switch between the follow
  camera and the rider's view.
- F: dismount at once, also in the air.

The companion remains the same entity throughout the flight. Tamework
restores its role and model on normal dismount and also handles disconnect,
death, world transfer, a missing companion, stale saved sessions, and
orphaned rider recovery. Cross-world mounted travel is not supported; a world
transfer ends the flight.

Damage the flown companion deals counts as the rider's, so PvP and protection
rules apply to the rider. The companion cannot hurt its own rider.

## Validation Checklist

1. Confirm the NPC shows the normal mount prompt only when its interaction
   requirements pass.
2. With Flightmaster's Talisman selected, mount the NPC, walk, hop, launch,
   flap, brake, boost, switch view, and dismount on the ground and in the air.
3. After dismounting, verify that the original NPC, not a newly spawned copy,
   is back in its own role and model with its owner, name, health, inventory,
   and companion data intact.
4. Repeat after a player reconnect; no NPC should stay in the flight state.
5. With a second player, check what others see: the rider on the seat, or the
   stand-in rider when the flight model is on.

## Common Problems

| Symptom | Check |
| --- | --- |
| The NPC does not offer a mount prompt. | Confirm `TameworkInteractPrompt`, the matching `Mount` config, `IsMountable`, and the interaction requirements. A profile whose flight model does not resolve also hides the prompt. |
| Mounting is refused. | Select `Tamework_Flightmasters_Talisman`, then confirm a valid flight model id and no existing mount state. |
| The NPC uses the wrong flight profile. | Check the exact `MountedFlightConfig` id. A blank, disabled, or unresolved id falls back to the active profile. |
| The rider sits inside or beside the creature. | Tune `RiderVisual.SeatOffsetX`, `SeatOffsetY`, and `SeatOffsetZ`. |
| No stand-in rider is drawn. | Both `Model.ApplyModel` and `RiderVisual.ShowRider` must be on, and `Model.ModelId` must resolve. |
| The stand-in rider deforms or animates with the creature. | Generate and use the namespaced MountedFlight model variant, keeping `MountAnchor` unchanged. |
| A player cannot remain mounted through a world change. | This is expected; MountedFlight ends the flight on cross-world travel. |

## Related Pages

- [Interaction Paths and Role Wiring](/mod/alecs-tamework/interaction-paths-and-role-wiring)
- [TwInteractionConfig Reference](/mod/alecs-tamework/twinteractionconfig-reference)
- [Debugging and Debug Commands](/mod/alecs-tamework/debugging-and-debug-commands)
