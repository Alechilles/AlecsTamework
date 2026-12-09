# Mounted Flight Lifecycle

The server flies the source NPC. The rider is a native passenger on it. All
classes below are in `src/main/java/com/alechilles/alecstamework/mountedflight`
unless a path is given. Verify names in current source before relying on them.

| Phase | What happens | Owner |
| --- | --- | --- |
| Entry | The `Mount` interaction reads role params `MountMode=TameworkMountedFlight` and `MountedFlightConfig` | `npc/actions/InteractionMountEffects`, `TameworkInteractRequirements` |
| Preflight | Checks both entities, death, existing mount state, the resolved config, the flight model, and role indexes. Changes nothing | `MountedFlightMountPreflight` |
| Start | Captures the source snapshot, writes the session and source components, puts flight and input state on the rider (needs the talisman selected), parks the NPC in `Empty_Role`. Any failure rolls back | `MountedFlightMountLifecycleService.start`, `MountedFlightNpcParkingService`, `MountedFlightActivator` |
| Pending | Waits up to 90 ticks for the parked role and a network id. Then swaps in the flight model with the stand-in rider when `Model.ApplyModel` and `RiderVisual.ShowRider` are on, seats the rider, and sends the follow camera | `MountedFlightSystem.tickPending`, `MountedFlightRider` |
| Input | Input action events set held keys, queue boost, hop, and launch release, toggle the view, fire abilities, or ask for dismount | `MountedFlightInputListener`, `MountedFlightInput`, `MountedFlightHeldKeys`, `MountedFlightInputComponent` |
| Flying tick | Checks the seat, steers the body toward the rider's look, applies held keys, runs one simulation step with Vigour, runs tick effects, refreshes the stand-in, moves the NPC with block collision, and writes rotation and movement states | `MountedFlightSystem.tickFlying`, `MountedFlightSteering`, `MountedFlightFreelook`, `MountedFlightSimulation`, `MountedFlightController`, `MountedFlightMover`, `MountedFlightBlockProbe` |
| Tick effects | Particles, sounds, trails on a swapped-in model, flight XP for the NPC, and activity events | `MountedFlightTickEffects` and its VFX, audio, trail, and experience services |
| Camera | Follow camera on the NPC, or the rider's-eye camera on an invisible view anchor seated at the stand-in rider's head | `MountedFlightRider`, `MountedFlightViewAnchor` |
| Rider session | Runs before the flight tick. Records the last safe ground, handles the back and descend hold dismount, and ends broken sessions | `MountedFlightMountSessionSystem`, `MountedFlightDismountPolicy` |
| Abilities and damage | An ability runs on the NPC as a `Primary` chain. Damage from the NPC names the rider as attacker, and damage to its own rider is cancelled | `MountedFlightAbility`, `MountedFlightCombatAbilityResolver`, `MountedFlightRiderDamageSystem` |
| Presentation | Hides the real rider from others while a stand-in is drawn, keeps the hotbar on the talisman, and shows the HUD | `MountedFlightRiderVisibilityFilter`, `MountedFlightRiderVisualService`, `MountedFlightHotbarGuardSystem`, `MountedFlightInventoryGuardSystem`, `MountedFlightHudSystem` |
| End | Takes the rider off the seat, removes the view anchor, resets the camera, removes flight state and the HUD, restores the NPC's role and model at the chosen position, and places the player | `MountedFlightMountLifecycleService.end`, `MountedFlightRestorationPolicy` |
| Recovery | Restores a source NPC whose rider session is gone, ends sessions on disconnect, and treats pairs from an earlier server process as stale | `MountedFlightSourceRecoverySystem`, `MountedFlightDisconnectRecoveryService`, `MountedFlightRuntimeEpoch`, `MountedFlightStaleOwnerRecoveryRegistry` |

## Components

- Rider: `TameworkMountedFlight` (`MountedFlightComponent`),
  `TameworkMountedFlightInput` (`MountedFlightInputComponent`), and
  `TameworkMountedFlightMountSession` (`MountedFlightMountSessionComponent`).
- Source NPC: `TameworkMountedFlightSource` (`MountedFlightSourceComponent`).
  Its `FlightBody` holds the live body state: yaw, pitch, roll, ground and
  fluid contact, seat and view anchor bookkeeping, and the stand-in armour
  signature.

## End Reasons

`NORMAL`, `COMMAND`, `PLAYER_DEAD`, `SOURCE_MISSING`, `CONFIG_UNAVAILABLE`,
`WORLD_TRANSFER`, `DISCONNECT`, `SERVER_RESTART`, `ORPHAN_RECOVERY`. The reason
picks where the NPC and the player are restored and whether the camera packet
is sent. A lost seat is decided by `MountedFlightSeatRecovery`: seat the rider
again when they are still on the mount, otherwise end with `NORMAL`.

## Identity Rules

- UUID text can cross a boundary; a resolved entity ref cannot.
- The runtime epoch keeps a pair saved by an earlier server process from
  resuming, and keeps stale cleanup from touching a newer session.
- The source snapshot describes what to restore. It is not proof that the NPC
  still exists in the expected world.
- The stand-in rider is model attachments on the NPC. It is not an entity and
  not the authority for the player.
- The view anchor is a helper entity. It is never saved and removes itself a
  few seconds after the last flight tick.
- `Empty_Role` is live-only. `MountedFlightSnapshotRoleResolver` gives saves
  the NPC's real role while it is parked.
