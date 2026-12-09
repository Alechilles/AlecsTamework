# Mounted Flight

Mounted flight is Tamework's flight system for dragon-style companions. The server flies the real NPC and the player rides it as a passenger. The rider steers with the mouse and a set of rebindable flight keys, and watches through a follow camera or a rider's-eye view.

The rider is never turned into the creature. The NPC that flies is the same entity the player mounted, so its owner, name, needs, traits, health, inventory and integration components stay on it for the whole flight.

Mounted flight needs Hytale 0.8. A profile is a `TwMountedFlightConfig` asset under `Server/Tamework/MountedFlight`. The shipped parent profile is `Tamework_Mounted_Flight_Default`.

## NPC Mounting

Mounted flight starts from the ordinary optimized `Mount` interaction. Set the NPC role parameters `MountMode` to `TameworkMountedFlight` and `MountedFlightConfig` to an enabled `TwMountedFlightConfig` asset id. The normal mount entry still owns the tame, owner, crouch and mountable requirements, so no species-specific Java is needed.

```json
"IsMountable": { "Value": true },
"MountMode": { "Value": "TameworkMountedFlight" },
"MountedFlightConfig": { "Value": "MyDragonMountedFlight" }
```

A blank `MountedFlightConfig`, or an id that does not resolve to an enabled profile, falls back to the active profile: the enabled profile with the highest `Priority`.

The player must have Flightmaster's Talisman (`Tamework_Flightmasters_Talisman`) selected on the hotbar when they mount. Without it the mount is refused. During the flight the hotbar stays on the talisman, the active utility item is deselected, and tool selection is refused. The utility selection comes back on dismount. The talisman has no flight actions of its own; every control is a flight key.

Mounting is also refused when `Model.ApplyModel` is on and `Model.ModelId` does not resolve to a model, when the player or the NPC is dead, or when either of them already has a native mount, a Tamework ride, a mounted glide or a mounted flight.

When the flight starts, Tamework moves the NPC to the inert `Empty_Role` so its own AI stops, then seats the rider on it as a native passenger and sends the follow camera. If the NPC is not ready within about 3 seconds, the mount is cancelled and the NPC is restored. The `Empty_Role` state is live-only. Tamework does not create or replace a saved companion identity from that temporary role. A flown companion keeps its canonical role, and a new saved profile waits until the real role is visible.

The player and the NPC carry paired `TameworkMountedFlightMountSession` and `TameworkMountedFlightSource` components. A dismount, death, disconnect, world transfer, a missing or dead NPC and orphan recovery all end through the same cleanup path, which can run more than once without harm. That path takes the rider off the seat, gives back their camera, restores the NPC's role and model, and removes the flight state. Cross-world mounted travel is not supported: a world transfer ends the flight. The creature stays inside the world's height limits.

Where the NPC and the player end up depends on why the flight ended:

- A normal dismount on the ground restores the NPC at the last ground position it stood on when `Mounting.RestoreNpcAtLastSafeGround` is on, and otherwise where it is.
- A normal dismount in the air restores the NPC where it is.
- A forced end, such as death, disconnect or a world transfer, restores the NPC at the position where it was mounted.
- When the NPC is gone, the player returns to the last recorded ground position.

The player is placed `Mounting.PlayerDismountOffset` blocks behind the restored NPC, on the first ground at or below that spot.

On a clean disconnect, Tamework ends the flight on the player's world thread before the player entity is discarded. If the player is already gone, a source-side watchdog finds the NPC with no rider session and restores it. Saved flight pairs carry a server-runtime id, so a pair saved before a crash or restart is treated as stale and restored instead of resuming in the next process.

The engine removes a rider's seat on every teleport, and a paused singleplayer world teleports a moving rider in place. A rider who loses the seat but is still on the creature is seated again. A rider who was moved away, or who keeps losing the seat, is let go and the flight ends.

## Controls

Mounted flight has fourteen input actions. They appear in the player's keybind settings and can be rebound. A passenger's movement keys do not reach the server, so the flight has its own actions; most share their default key with the matching movement key.

| Input action | Default key | What it does |
| --- | --- | --- |
| `Tamework_Flight_Forward` | W | Speed up. Walk forward on the ground. |
| `Tamework_Flight_Back` | S | Brake to a stop, then fly backward. Back up on the ground. |
| `Tamework_Flight_Left` | A | Strafe left. |
| `Tamework_Flight_Right` | D | Strafe right. |
| `Tamework_Flight_Ascend` | Space | On the ground: tap to hop, hold and release to launch. In flight: flap upward, again and again while held. |
| `Tamework_Flight_Descend` | Left Ctrl | Descend while held. |
| `Tamework_Flight_Sprint` | Left Shift | Run faster on the ground. Boost forward when pressed in flight. |
| `Tamework_Flight_Walk` | Left Alt | Hold to walk on the ground instead of the default run. |
| `Tamework_Flight_Boost` | Q | Forward boost. On the ground it takes off. |
| `Tamework_Flight_Ability2` | E | Use the profile's `Ability2` combat ability. |
| `Tamework_Flight_Ability3` | R | Use the profile's `Ability3` combat ability. |
| `Tamework_Flight_Freelook` | C | Hold to look around without steering. |
| `Tamework_Flight_View` | V | Switch between the follow camera and the rider's-eye view. |
| `Tamework_Flight_Dismount` | F | Get off. |

Steering:

- The mouse steers. The creature turns toward where the rider looks. In flight it also pitches with the look and banks into turns.
- Flight starts with a charged launch or with a boost press. Until then the creature is a ground mount: a hop, a jump off a ledge and a fall do not start flight.
- In flight, forward speeds up. Back brakes forward speed with `Movement.AirbrakeDeceleration`; once the creature has nearly stopped, back flies it backward. There is no separate airbrake key. A press of back that starts a brake plays `Audio.AirbrakeSoundEvent` once; holding the key does not repeat it.
- With no forward or back key held, a creature that is moving forward keeps gliding and one that has stopped hovers.
- A and D strafe, up to `Movement.MaxBackwardSpeed`.
- Each upward flap applies `Jump.UpwardImpulse` and spends Vigour. Holding the ascend key repeats the flap every `Jump.CooldownSeconds`.
- The descend key sinks the creature at `Movement.DescendSpeed` only while it is held. On release the creature levels off and glides on.
- A boost applies `Boost.ForwardImpulse` and spends Vigour. The boost key works on the ground and in flight. The sprint key boosts only in flight, once per press.
- The creature lands when it touches the ground with no flap or boost under way.
- A creature in liquid does not fly: launch, flap and boost do nothing until it is out.

Dismounting:

- The dismount key ends the flight at once, on the ground or in the air. A press in the first `750ms` after mounting is ignored, because the default key is also the interact key that mounted.
- Holding back and descend together on the ground for `Mounting.DismountHoldMs` also dismounts. Set `Mounting.RequireGroundedDismount` to `false` to allow that hold in the air.

## Camera and Rider's View

Each flight starts on the follow camera. It orbits the creature at `Handling.CameraDistance` blocks and keeps its own rotation, so it does not lag behind a turning mount. The rider's own client hides their player model while the camera follows the creature.

The switch view key changes to a rider's-eye view and back. That view sits at the head of the stand-in rider drawn on the flight model and stays there as the creature turns, pitches and banks, so the rider sees the creature's neck, head and wings from its back. It follows the creature's body, not its animation: a wing beat that lifts the chest does not move the view. A flight with no stand-in rider puts the view over the seat instead, at `RiderVisual.SeatOffsetX` and `RiderVisual.SeatOffsetZ`, and `Handling.RiderViewHeight` above the creature's origin.

The rider's-eye view follows an invisible helper entity, `Tamework_Flight_View_Anchor`, seated on the creature. Tamework spawns it on the first switch to that view, removes it when the flight ends, and never saves it. It finds the stand-in rider's head by its node name, `Head`. The flight model variant tool prefixes a creature's own node names, so a flight model made with it has no `Head` of its own. On a flight model that does, the view goes to that node.

While the rider's-eye view is on, the rider's own client does not draw the stand-in rider, so its body cannot swing through the picture. Other players still see it, and the follow camera shows it again. Tamework does this by sending the rider's client its own copy of the flight model, in which the stand-in body is `Player_MountAnchor_Hidden.blockymodel`: the same nodes with no geometry, so the view keeps its place on the `Head` node. `scripts/tools/mountedflight_hidden_rider_model.py` writes that file from `Player_MountAnchor.blockymodel`. A rider whose player model is not the standard one keeps a visible stand-in in this view.

While the freelook key is held, the camera orbits freely and the creature keeps the heading it had on the press. On release the camera returns behind that heading.

## Ground Movement

On the ground, W, S, A and D walk relative to the camera. The creature turns to face the way it walks, so strafing does not turn the camera. It stays level and does not pitch with the look.

- The default pace is a run at `Movement.GroundedMoveSpeed`, with the model's `Run` animation.
- The sprint key multiplies that speed by `Handling.GroundSprintMultiplier`.
- The walk key slows it to `Handling.GroundWalkMultiplier` of that speed, with the `Walk` animation. The walk key wins over the sprint key.
- Backing up uses `Handling.GroundBackwardMultiplier` and cannot sprint.
- A model with no `Run` animation set keeps the `Walk` animation at every pace.
- A tap of the ascend key hops at `Handling.GroundJumpSpeed`, also while walking or running. `0` turns the hop off.

## Vigour

Vigour is a charge resource for flight moves. A charged launch, an upward flap and a forward boost each spend charges. When Vigour runs out, those moves do nothing until charges recover.

Server owners can turn Vigour off for every flight with **Unlimited Flight Vigour** in `/tw settings` (`mountedFlight.unlimitedVigour` in `tamework-settings.json`, default `false`). While it is on, launches, flaps and boosts are never refused or charged, the HUD hides the Vigour pips, and cooldowns still apply. It has the same effect as `Vigour.Enabled: false` on every flight config, and the change applies to flights already in progress.

Default balance:

- `MaxCharges`: 6.
- `UpwardFlapCost`: 1.
- `ForwardBoostCost`: 1.
- `GroundedRechargeSecondsPerCharge`: 4.
- `FastFlightRechargeSecondsPerCharge`: 8.
- `FastFlightRechargeSpeedRatio`: 0.80 of the sustainable horizontal glide speed.
- `RechargeDelayAfterSpendSeconds`: 0.75.

Vigour recharges on the ground and in fast flight, and not in slow or stalled flight. Fast flight uses the sustainable horizontal cap, `max(Movement.MaxForwardSpeed, Movement.MaxGlideSpeed)`. With defaults, the threshold is `max(14, 15) * 0.80 = 12`. While horizontal speed stays at or above that threshold in forward flight, the creature uses the running movement state instead of the walking one, so its model can play a faster flying animation, and Vigour recharges in the air. Ordinary forward cruise at `14` qualifies.

The recharge delay means a spent charge needs the delay plus the recharge time. With defaults, one charge in fast flight after spending needs `0.75 + 8 = 8.75` seconds of continuous qualifying speed.

## Companion Flight Progression

Mounted flight can award ordinary companion XP to the flown companion through `CompanionXpSource.MOUNTED_FLIGHT`. Configure it on the companion role's `TwLevelingConfig.XpSources.Flight` object:

```json
"XpSources": {
  "Flight": {
    "Enabled": true,
    "XpPerQualifiedSecond": 0.15,
    "AwardIntervalSeconds": 10.0,
    "MaxXpPerMinute": 9.0
  }
}
```

All four fields are needed for awards to happen. The default is inert: `Enabled` is false, the XP rate and cap are zero, and the default batch interval is `10.0` seconds. Qualified time is time spent in fast flight, not distance travelled, key presses or idle time. Tamework counts at most `0.25` qualified seconds per server tick and batches awards every 10 seconds with the example above. The first award starts a 60-second accounting window; the example allows up to `9 XP` in that window, and the allowance resets when the window ends.

The player never receives this XP. Tamework checks the active rider and NPC pair, the runtime id, the rider UUID and the world before it awards XP to the flown companion with its role's leveling config. A stale, missing or otherwise invalid pair awards nothing.

Purchased companion talents can also tune the active flight. These effect keys are read from the flown companion. Their neutral value is `1.0`, and an invalid pair uses neutral tuning:

- `MountedFlightVigourCapacityMultiplier`: raises maximum Vigour; runtime range `1.0..1.35`.
- `MountedFlightVigourRechargeRateMultiplier`: raises the Vigour recharge rate; runtime range `1.0..1.35`.
- `MountedFlightForwardBoostCostMultiplier`: lowers the forward boost's Vigour cost; runtime range `0.70..1.0`.
- `MountedFlightForwardBoostImpulseMultiplier`: raises the forward boost impulse; runtime range `1.0..1.25`.
- `MountedFlightGlideSinkMultiplier`: lowers passive glide sink; runtime range `0.70..1.0`.
- `MountedFlightClimbLiftMultiplier`: raises climb lift; runtime range `1.0..1.25`.

A launch, a flap, a boost, a brake and a combat ability each publish an activity event in `ActivityDomain.MOUNTED_FLIGHT` for the rider. The brake event (`tamework:flight_airbrake`) fires once for each press of the back key that brakes forward flight, not while the key is held, and not for a press in a hover, during a boost or on the ground.

## Launch

The charged launch is the default takeoff. It is always on the ascend key. Holding that key on the ground starts a charge. A release before `Launch.MinChargeMs` is a hop. A release after it applies an upward and forward impulse scaled by the charge. If the creature leaves the ground during the hold, the release still applies the launch that began on the ground. With `Launch.Enabled` off, the press itself hops and a boost press is the way to take off.

The creature keeps walking for the first `Launch.MinChargeMs` of a hold, because that hold may still be a hop. Once the hold has passed that mark the creature stands still until the release.

Default charge timing is `500ms` to `3000ms` with a `0.65` exponent. That front-loads some launch strength after the minimum hold and still rewards a longer charge. A partial launch costs `Launch.PartialChargeCost` Vigour and a launch at or above `Launch.FullChargeCostThreshold` costs `Launch.FullChargeCost`. The code default for the full cost is `2`; the shipped `Tamework_Mounted_Flight_Default` profile sets both costs to `1`. `Jump.CooldownSeconds` also sets the shortest time between two launches.

Launch presentation uses short particle and positional sound cues at the creature. A charge on the ground emits pulses that come faster as it builds, with wind sounds whose volume and pitch rise with the charge. Reaching full charge plays one ready cue. A release that does not launch, because the hold was too short or the launch was refused for Vigour or cooldown, plays a small cancel effect. A successful launch plays a partial, mid or full release effect picked from the charge. Release particles stay at the spot where the charge began on the ground; sounds follow the creature.

## Trails

Mounted flight trails use Hytale's model trail system, not particle systems. A species profile names RootInteraction assets whose `Effects.Trails` entries attach trail assets to model nodes such as wingtips. Tamework reads those trail definitions and puts them on the creature's flight model only while their condition holds. Launch, flap and boost trails last for the run time of their interaction. Fast glide trails last until speed falls below their stop threshold.

Trails are drawn only on a swapped-in flight model (`Model.ApplyModel` with `RiderVisual.ShowRider`), because the end of the flight rebuilds that model and drops them. A creature that flies in its own model gets no trails.

Fast glide trails start at `Trails.FastGlideStartSpeedRatio` of the sustainable horizontal cap, `max(Movement.MaxForwardSpeed, Movement.MaxGlideSpeed)`, and stop at the lower `Trails.FastGlideStopSpeedRatio`. The default `0.92` and `0.86` pair avoids flicker when speed hovers near the boundary. With the default cap of `15`, those thresholds are `13.8` and `12.9`.

## Glide Balance

Unpowered forward glide has a passive sink, so flight with no Vigour ends in a landing sooner or later. Level forward glide is not a motor: forward input can start movement from a hover or stall, but flat unpowered flight decays slowly toward the `Movement.GlideStartKickSpeed` floor instead of holding `Movement.NeutralGlideSpeed` forever. A very shallow downward pitch, less than about `8°`, counts as level glide for speed and sink, so tiny dive angles cannot hold maximum glide speed. This speed loss is gentle, with default `Movement.NeutralGlideDeceleration` at `0.15`. Pitching up trades speed for height, and forward input does not refill that speed. Pitching down past the shallow dead zone trades height for speed up to `Movement.MaxGlideSpeed`; with defaults, sustained speed at or above `12` is fast flight and recharges Vigour. The pitch-down speed gain is slow on purpose, so short dip and pull-up loops lose height over time. An active boost is the only default way above the sustainable glide cap.

Sink rate depends on speed. At or above `Movement.StallSpeedThreshold`, level glide uses `Movement.GlideSinkSpeed`. As horizontal speed falls toward zero, sink blends toward `Movement.StallSinkSpeed`, so a stalled or nearly stalled creature loses height much faster than one in a clean glide.

The default maneuver curve is tuned so a clean unboosted steep dive followed by a moderate pull-up recovers most, but not all, of the lost height. Controller regression tests keep that recovery in the roughly `60%` to `85%` band.

## HUD

The compact flight HUD appears above the hotbar while a flight is active. Its label shows the current pitch against level, such as `-30°` in a dive or `+30°` in a climb. The speed bar shows horizontal speed against the boosted maximum, and a thin marker shows the speed the controller is heading toward at the current pitch, brake or boost state. The pips show Vigour charges, including partial recharge.

While the launch key is held on the ground, the HUD shows a launch charge bar above the pitch label. The bar fills from `0%` at the start of the hold to `100%` at `Launch.MaxChargeMs`, and a small marker shows the `Launch.MinChargeMs` mark. The bar hides when the charge is released or cancelled, or when the creature leaves the ground.

A control strip in the lower right shows launch, forward boost, upward flap and brake, and any configured combat abilities with their cooldowns. Its key labels are the default keys: Space, Q, Space, S, E and R.

`Vigour.HudEnabled: false` hides the whole flight HUD for that profile.

## Combat Abilities and Damage

A profile can give the creature up to two combat abilities, in `CombatAbilities.Ability2` and `CombatAbilities.Ability3`. The `Tamework_Flight_Ability2` and `Tamework_Flight_Ability3` keys fire them.

An ability runs on the creature, not on the rider, as a `Primary` interaction chain like the creature's own attacks. The creature's head aims along the rider's camera for a few seconds after the press, or along the heading the creature holds while the freelook key is down. Each slot has its own `CooldownSeconds`, which starts when the server accepts the press and shows on the HUD. Particles that name nodes of the flight model need the flight model to be swapped in (`Model.ApplyModel` with `RiderVisual.ShowRider`).

Damage a flown creature deals counts as its rider's. The world's PvP setting, owner and claim protection, and kill credit all treat the rider as the attacker. The creature's attacks cannot hurt its own rider.

## Stand-in Rider and Flight Model Variants

By default the creature flies in its own model. Other players see the real player on the passenger seat, placed by `RiderVisual.SeatOffsetX`, `SeatOffsetY` and `SeatOffsetZ` from the creature's origin, and the rider sees an empty mount.

When a profile has both `Model.ApplyModel` and `RiderVisual.ShowRider` on, the creature takes `Model.ModelId` as its flight model for the flight, at its own scale and with its own model attachments, and a stand-in rider is drawn on that model. The real player is then hidden from other viewers, who see the stand-in instead. The rider sees the stand-in too, except in the rider's-eye view. The stand-in is built from the rider's player model, skin, cosmetics and armour. Tamework looks at the rider's armour about twice a second and redraws the stand-in when it changes. The end of the flight puts the creature's own model back.

`RiderVisual.IncludeAppearanceAttachments` controls whether the stand-in gets the skin, cosmetic and equipment attachments in addition to its body model. It defaults to `true`; set it to `false` only when an integration needs a body-only rider.

The stand-in rider uses the standard player node names, such as `Pelvis`, `Chest`, `Head`, `L-Arm` and `R-Arm`. If the flight model's animations use the same names, they also move the stand-in rider and its equipment. Use the flight model variant tool to make a model whose colliding nodes are prefixed:

```powershell
python scripts/tools/mountedflight_namespace_assets.py --mod-root "C:\Path\To\Mod" --model-id MyDragon
```

The tool writes a `<ModelId>_MountedFlight` server model, a copied `.blockymodel`, and copied `.blockyanim` files with matching node names. It prefixes the model's nodes that also exist in the rider's rig with `AF_` and leaves `MountAnchor` unchanged. It rewrites the animation paths in the generated server model. Use the generated model id as `Model.ModelId` in the flight profile.

Options:

- `--server-model <path>`: read a `Server/Models` JSON file by path instead of `--model-id`.
- `--output-root <path>`: where the generated files go. Defaults to `--mod-root`.
- `--out-model-id <id>`: id of the generated server model. Defaults to `<source>_MountedFlight`.
- `--out-common-model <path>`: path of the generated model under `Common`.
- `--animation-dir-name <name>`: folder added under each source animation folder. Defaults to `MountedFlight`.
- `--prefix <text>`: prefix for renamed nodes. Defaults to `AF_`.
- `--rename-mode collisions|all`: `collisions` (the default) renames only nodes that also exist in the rider's rig; `all` renames every node that is not preserved.
- `--collision-model <path>`: the model whose node names decide what collides.
- `--preserve-node <name>`: a node to leave unchanged. Can be repeated.
- `--no-default-preserve`: do not keep `MountAnchor` automatically.
- `--overwrite`: replace generated files that already exist.

The tool removes `FootstepIntervals` arrays from the generated model's animations and reports each one. Use the `Audio` flap fields for timed wing sounds.

## Debugging

- `/tw debug avatar dragon-flight status` reports the caller's flight: active or not, config id, mode, velocity and the age of the last input.
- `/tw debug avatar dragon-flight off` ends the caller's flight through the normal cleanup path.
- `/tw debug avatar dragon-flight inputprobe on|off|toggle|status` switches the caller's input probe. `/tw debug avatar input` reaches the same probe. It logs `TameworkInput debug` lines for movement and interaction packets.
- `/tw debug log mounted-flight on|off` switches server-wide flight debug logging. `TwDebugConfig.DebugCommands.MountedFlight` sets its starting value, which is off by default.

`TameworkMountedFlight debug` lines are written only when that server-wide switch is on and the profile's `Debug.LogControllerTicks` is on. They report each boost and launch particle emission with its config, system, position and scale.

The flight lifecycle logs without any switch. `TameworkMountedFlight mount started` and `ended` lines name the NPC, the config and the end reason, at `INFO` for a normal end and `WARN` for a forced one. `TameworkMountedFlight:` warnings report a mount that timed out, a flight model that could not be applied and a rider's-eye view with no anchor.

## Config Fields

A `TwMountedFlightConfig` supports `Parent`. An omitted section inherits the whole parent section. An explicit section overrides only the keys it names and inherits the rest. `CombatAbilities` is the exception: see its section.

Defaults below are the code defaults. The shipped `Tamework_Mounted_Flight_Default` profile uses the same values except where noted.

### Top Level

- `Enabled` (`true`): a disabled profile is never used. A role that names it gets the active profile instead.
- `Priority` (`0`): used when a role names no config id, or one that does not resolve. The enabled profile with the highest value wins.

### Model

- `ApplyModel` (`false`): whether the creature takes `ModelId` as its flight model, with a stand-in rider drawn on it. It has an effect only when `RiderVisual.ShowRider` is also on.
- `ModelId` (`NordicDrake`): the server model used when `ApplyModel` is on. Mounting is refused when `ApplyModel` is on and this id does not resolve, so a profile that turns `ApplyModel` on should set its own id.

### Handling

- `CameraDistance` (`10.0`): distance of the follow camera behind the creature, in blocks. Capped at `40`.
- `RiderViewHeight` (`0.0`): height of the rider's-eye view above the creature's origin, in blocks, for a flight with no stand-in rider. `0` uses `RiderVisual.SeatOffsetY` plus `1.5`. With a stand-in rider the view sits at its head and this key is not used.
- `TurnGain` (`8.0`): how quickly the creature turns toward where the rider looks. `0` turns at the capped rate.
- `YawRateDegrees` (`360.0`): turn limit left and right, in degrees per second.
- `PitchRateDegrees` (`240.0`): turn limit up and down, in degrees per second.
- `MaxBodyPitchDegrees` (`50.0`): the most the creature's body tilts up or down. Capped at `89`.
- `MaxRollDegrees` (`35.0`): the most the creature banks in a turn. `0` turns banking off.
- `BankGain` (`0.35`): how strongly the turn rate banks the body.
- `GroundSprintMultiplier` (`1.65`): how much faster than `Movement.GroundedMoveSpeed` the creature moves on the ground while the sprint key is held. Kept between `1` and `4`.
- `GroundBackwardMultiplier` (`0.5`): the share of `Movement.GroundedMoveSpeed` the creature keeps while backing up. Kept between `0.05` and `1`.
- `GroundWalkMultiplier` (`0.4`): the share of `Movement.GroundedMoveSpeed` the creature keeps while the walk key is held. Kept between `0.05` and `1`.
- `GroundJumpSpeed` (`10.0`): upward speed of the hop, in blocks per second. `10` clears about one and a half blocks. `0` turns the hop off. Kept between `0` and `40`.

### RiderVisual

- `ShowRider` (`false`): whether a stand-in copy of the rider is drawn on the flight model. Needs `Model.ApplyModel`.
- `IncludeAppearanceAttachments` (`true`): whether the stand-in rider gets skin, cosmetic and equipment attachments in addition to its body model.
- `SeatOffsetX` (`0.0`), `SeatOffsetY` (`1.35`), `SeatOffsetZ` (`-0.25`): the seat, from the creature's origin. It places the real rider when no stand-in is drawn, and the rider's-eye view when there is no stand-in head to follow.

### Mounting

- `DismountHoldMs` (`750`): how long back and descend must be held to dismount.
- `RequireGroundedDismount` (`true`): blocks that hold in the air. The dismount key still works anywhere.
- `RestoreNpcAtLastSafeGround` (`true`): restores the NPC at the last ground position it stood on for a normal dismount on the ground. A normal dismount in the air restores it where it is; a forced end uses the position where it was mounted.
- `PlayerDismountOffset` (`1.75`): how far behind the restored NPC the player is placed, in blocks.

### Input

- `IntentTimeoutMs` (`250`): how long a queued boost or launch release stays valid before it is dropped, in milliseconds. The shipped default profile sets `750`.
- `ForwardDeadzone` (`0.25`): forward and back threshold for flight input.
- `StrafeDeadzone` (`0.25`): left and right threshold for flight input.

### Movement

- `GroundedMoveSpeed` (`8.0`): the creature's run speed on the ground, in blocks per second.
- `MaxForwardSpeed` (`14.0`): normal forward flight speed while the forward key is held.
- `MaxGlideSpeed` (`15.0`): the highest horizontal speed reachable without an active boost.
- `NeutralGlideSpeed` (`6.0`): reference cruise speed for glide metrics and climb eligibility. Level forward glide can fall below it without spending Vigour.
- `NeutralGlideAcceleration` (`4.0`): low-speed acceleration toward the `GlideStartKickSpeed` floor in level glide.
- `NeutralGlideDeceleration` (`0.15`): speed decay toward the `GlideStartKickSpeed` floor in level glide.
- `GlideStartKickSpeed` (`1.5`): small forward speed given when forward glide starts from a hover or stall.
- `MaxBackwardSpeed` (`3.0`): top backward speed in flight. Also the top strafe speed.
- `BackwardAcceleration` (`8.0`): backward acceleration once the back key is no longer braking forward speed. Also the strafe acceleration.
- `AirbrakeDeceleration` (`18.0`): forward speed lost per second while the back key is braking.
- `HoverHorizontalDamping` (`10.0`): how fast horizontal speed falls to zero in the air with no direction held.
- `HoverVerticalDamping` (`8.0`): how fast vertical speed falls to zero while hovering.
- `GlideSinkSpeed` (`1.0`): target downward speed for unpowered forward glide.
- `GlideSinkAcceleration` (`2.0`): how fast glide approaches the sink speed.
- `StallSpeedThreshold` (`8.0`): horizontal speed below which sink starts to blend toward `StallSinkSpeed`.
- `StallSinkSpeed` (`5.0`): target downward speed when forward glide has nearly stalled.
- `DescendSpeed` (`7.0`): downward speed while the descend key is held.
- `MaxFallSpeed` (`14.0`): limit on vertical speed.
- `PitchUpLiftScale` (`5.0`): lift from pitching up while moving forward.
- `PitchUpSpeedCost` (`3.0`): forward speed spent by pitching up.
- `PitchDownDiveScale` (`5.0`): downward speed from pitching down.
- `PitchDownSpeedGain` (`3.0`): forward speed gained from pitching down.

### Curve

- `DiveLoadRampSeconds` (`1.6`): seconds for dive pitch load to ramp in.
- `DiveLoadDecaySeconds` (`0.6`): seconds for dive pitch load to decay.
- `DivePitchExponent` (`1.55`): exponent applied to normalized downward pitch when gaining dive speed.
- `ClimbLoadRampSeconds` (`1.1`): seconds for climb pitch load to ramp in.
- `ClimbLoadDecaySeconds` (`0.6`): seconds for climb pitch load to decay.
- `ClimbPitchExponent` (`1.35`): exponent applied to normalized upward pitch when spending speed for lift.
- `ClimbSpeedEligibilityExponent` (`0.5`): exponent applied to speed eligibility for climb lift.
- `BoostedSpeedDecay` (`2.0`): speed decay after a boost while above the sustainable glide cap.

### Jump

- `UpwardImpulse` (`7.0`): upward impulse of one flap.
- `CooldownSeconds` (`0.75`): seconds between flaps, including the repeats of a held ascend key. Also the shortest time between two launches.

### Boost

- `ForwardImpulse` (`7.0`): forward boost impulse. Boosted top speed is `Movement.MaxForwardSpeed` plus this value, and never below the sustainable glide cap.
- `CooldownSeconds` (`1.0`): seconds between boosts.
- `DurationSeconds` (`0.45`): how long a boost stays active.
- `Directional` (`true`): when true, the boost follows the look pitch instead of adding only horizontal speed.
- `UpwardPitchLiftMultiplier` (`0.45`): multiplier for the upward part of a directional boost.
- `UpwardPitchLiftCap` (`3.0`): the most upward impulse a directional boost gives. Flaps stay the stronger way to gain height.

### Combat Abilities

`CombatAbilities` is a top-level map whose only slot keys are `Ability2` and `Ability3`:

```json
"CombatAbilities": {
  "Ability2": {
    "RootInteraction": "Root_MyDragon_Fire_Ball",
    "Glyph": "FIRE",
    "GlyphTexturePath": "MyDragon/MountedFlightIcons/Fireball.png",
    "CooldownSeconds": 15.0
  },
  "Ability3": {
    "RootInteraction": "Root_MyDragon_Flame_Breath",
    "Glyph": "BREATH"
  }
}
```

- `RootInteraction`: id of the root interaction to run on the creature. Omit it or leave it blank to disable the slot.
- `Glyph`: optional text for the HUD control when no glyph texture is set. `FIRE` and `BREATH` use Tamework's built-in artwork. A configured root with both `Glyph` and `GlyphTexturePath` blank still runs, but its HUD control is hidden.
- `GlyphTexturePath`: optional UI texture for the glyph, relative to the mod's `Common/UI/Custom` directory. It replaces the built-in artwork and keeps the standard frame and layout.
- `CooldownSeconds` (`0`): real-time cooldown for the slot. Each rider's `Ability2` and `Ability3` timers are independent and start only when the server accepts the press. During a cooldown the HUD control shows a whole-second countdown.

`CombatAbilities` has whole-map inheritance. A child that omits the property inherits the complete parent map. A child that supplies it, including `{}`, replaces the complete parent map; entries are not merged per slot. To keep one inherited ability while changing the other, repeat the kept entry in the child map.

A root runs with the creature as its entity, so it can use the creature's animations, particles and launch point. It must not need player-only state.

### Launch

- `Enabled` (`true`): enables the charged launch.
- `MinChargeMs` (`500`): the shortest hold that launches. A shorter hold is a hop.
- `MaxChargeMs` (`3000`): the hold that reaches full charge.
- `ChargeExponent` (`0.65`): exponent applied to the normalized charge.
- `MinUpImpulse` (`6`): upward impulse at minimum charge.
- `MaxUpImpulse` (`18`): upward impulse at full charge.
- `MinForwardImpulse` (`6`): forward impulse at minimum charge.
- `MaxForwardImpulse` (`11`): forward impulse at full charge.
- `PartialChargeCost` (`1`): Vigour cost of a partial launch.
- `FullChargeCost` (`2`): Vigour cost of a full launch. The shipped default profile sets `1`.
- `FullChargeCostThreshold` (`0.6`): normalized charge at or above which a launch costs `FullChargeCost`.

### Vigour

- `Enabled` (`true`): enables charge spending and recharge.
- `MaxCharges` (`6`): maximum charges.
- `UpwardFlapCost` (`1`): charges spent by a flap.
- `ForwardBoostCost` (`1`): charges spent by a boost.
- `GroundedRechargeSecondsPerCharge` (`4`): seconds per charge on the ground.
- `FastFlightRechargeSecondsPerCharge` (`8`): seconds per charge in fast flight.
- `FastFlightRechargeSpeedRatio` (`0.80`): the share of the sustainable horizontal glide speed at which fast flight starts. Fast flight switches the creature to the running movement state, recharges Vigour in the air and counts toward flight XP.
- `RechargeDelayAfterSpendSeconds` (`0.75`): delay before recharge resumes after spending.
- `HudEnabled` (`true`): shows the flight HUD.
- `HudResendIntervalMs` (`100`): the shortest time between HUD refreshes. An unchanged HUD is not sent again.

### Trails

- `Enabled` (`true`): enables model trails. It does not change movement.
- `LaunchRootInteraction`: root whose trails show after a successful charged launch. Blank disables it.
- `FlapRootInteraction`: root whose trails show after a successful upward flap. Blank disables it.
- `BoostRootInteraction`: root whose trails show after a successful forward boost. Blank disables it.
- `FastGlideRootInteraction`: root whose trails show while horizontal speed is near the sustainable glide cap. Blank disables it.
- `FastGlideStartSpeedRatio` (`0.92`): the share of the sustainable glide cap that starts fast glide trails.
- `FastGlideStopSpeedRatio` (`0.86`): the lower share that stops them.

Trail assets, textures, attachment nodes, offsets, colours, widths, lifetimes and render modes stay species-owned assets. The shipped default profile leaves all four roots blank.

### Vfx

- `Enabled`: enables flight particles. It does not change movement.
- `GroundOffsetY`: vertical offset from the creature's position for launch effects.
- `MaxDurationSeconds`: lifetime cap for each spawned system.
- `ForwardBoostEnabled`, `ForwardBoostParticleSystem`, `ForwardBoostScale`: the burst after a successful forward boost, and its scale.
- `UpwardBoostEnabled`, `UpwardBoostParticleSystem`, `UpwardBoostScale`: the burst after a successful upward flap, and its scale.
- `LaunchChargeEnabled`: enables charge pulses on the ground.
- `LaunchChargeParticleSystem`: system id for each charge pulse.
- `LaunchChargeEarlyIntervalMs` / `LaunchChargeFullIntervalMs`: time between pulses at the start and at the end of the charge.
- `LaunchChargeMinScale` / `LaunchChargeMaxScale`: pulse scale at the start and at the end of the charge.
- `LaunchCancelEnabled`, `LaunchCancelParticleSystem`, `LaunchCancelScale`: the effect of a release that does not launch.
- `LaunchReleaseEnabled`: enables the effects of a successful release.
- `LaunchReleasePartialParticleSystem`, `LaunchReleaseMidParticleSystem`, `LaunchReleaseFullParticleSystem`: release systems by charge tier.
- `LaunchReleasePartialScale`, `LaunchReleaseMidScale`, `LaunchReleaseFullScale`: scale by tier.
- `LaunchReleaseMidThreshold` / `LaunchReleaseFullThreshold`: the charge marks where the mid and full release effects start.

Boost particles fire only when the controller accepts the impulse, so a boost refused for cooldown or Vigour shows nothing. A boost scale of `0` uses `LaunchReleaseMidScale`. The rider always receives the particles.

### Audio

- `Enabled`: enables positional flight sounds. It does not change movement.
- `LaunchChargeSoundEvent`: short wind cue played again and again while a charge builds on the ground. Blank disables it.
- `LaunchChargeEarlyIntervalMs` / `LaunchChargeFullIntervalMs`: time between cues at the start and at the end of the charge.
- `LaunchChargeMinVolume` / `LaunchChargeMaxVolume`: volume at the start and at the end of the charge.
- `LaunchChargeMinPitch` / `LaunchChargeMaxPitch`: pitch at the start and at the end of the charge.
- `LaunchReadySoundEvent`: played once when the charge first reaches `Launch.MaxChargeMs`. Blank disables it.
- `LaunchCancelSoundEvent`: played for a release that does not launch. Blank disables it.
- `LaunchReleasePartialSoundEvent`, `LaunchReleaseMidSoundEvent`, `LaunchReleaseFullSoundEvent`: release cues, picked with the same charge tiers as the release particles. Blank disables a tier.
- `UpwardFlapSoundEvent`: played after an accepted upward flap. Blank disables it.
- `ForwardBoostSoundEvent`: played after an accepted forward boost. Blank disables it.
- `AirbrakeSoundEvent`: played once when the rider presses the back key and it brakes forward flight. A press in a hover, during a boost or on the ground is silent. Blank disables it.
- `IdleFlightFlapSoundEvent` / `IdleFlightFlapIntervalMs`: wing cue and its interval while hovering. Blank or zero disables it.
- `FlightFlapSoundEvent` / `FlightFlapIntervalMs`: wing cue and its interval in normal forward flight. Blank or zero disables it. Fast flight plays neither wing cue.

The shipped flight sounds are positional events in the `AudioCat_NPC_Dragon` audio category.

### Debug

- `LogControllerTicks` (`false`): allows this profile's `TameworkMountedFlight debug` lines when server-wide flight debug logging is on. The shipped default profile sets `true`.
