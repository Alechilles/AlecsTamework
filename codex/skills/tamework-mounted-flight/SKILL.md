---
name: tamework-mounted-flight
description: Use when changing Tamework mounted flight activation, the passenger seat, flight input actions, launch charge, movement, steering, cameras, vigour, combat abilities and rider damage, the flight model swap and stand-in rider, source NPC role parking or recovery, hotbar guards, VFX, audio, trails, HUD, dismount, disconnect, world transfer, or flight cleanup.
---

# Tamework Mounted Flight

In mounted flight the server flies the real source NPC and the player rides it
as a native passenger. Treat a flight as one coordinated session: the rider's
components, the NPC's components, the seat, the camera, the NPC's role and
model, and cleanup must agree on the same lifecycle.

## Map the Session

1. Read `references/mounted-flight-lifecycle.md`.
2. Read `docs/Mounted-Flight.md` and the relevant config under
   `Server/Tamework/MountedFlight`.
3. Trace the path you change through
   `src/main/java/com/alechilles/alecstamework/mountedflight`: the mount
   lifecycle, `MountedFlightSystem`, input actions, `MountedFlightSimulation`
   and the controller, `MountedFlightTickEffects`, the camera and view anchor,
   the stand-in rider, the HUD, and teardown.
4. Identify the current owner and clock for every timer. Flight timers live on
   `MountedFlightComponent`, `MountedFlightInputComponent`, or the source
   component's `FlightBody`. Do not add a timer to a tick system when one of
   those already owns the state.
5. Check rune-kb before designing behavior that depends on base-game mounting,
   passenger seats, input action events, cameras, teleports, model sync,
   interaction chains, damage phases, or entity lifetime that current repo
   evidence does not prove.

## Preserve Identity and World Ownership

- Entity refs, components, `Player`, HUD objects, and the view anchor entity
  are not portable across worlds or threads.
- Carry stable UUIDs, the runtime epoch, and config IDs. Resolve live refs on
  the owning world thread. The NPC's ref changes when its role change reloads
  it, so find it again by UUID.
- `MountedFlightSystem` ticks the source NPC and reads the rider through the
  command buffer. Input action events arrive on the rider's world thread.
  Keep both rules when adding a path.
- A world transfer ends the flight. There is no handoff to the destination
  world.
- Never leave the source NPC in `Empty_Role`, in the swapped flight model, or
  holding a `TameworkMountedFlightSource` component without a bounded recovery
  owner.

## Keep Surfaces Synchronized

- A press or release changes the held keys on `MountedFlightInputComponent` at
  once; the flight tick applies the held keys again every tick. A new control
  needs an input action asset, an action id in `MountedFlightInput`, and
  translations for its name and description in every locale.
- The passenger seat, the follow or rider's-eye camera, the view anchor, the
  role parking, the flight model with its stand-in rider, the rider visibility
  filter, the hotbar and utility guards, trails, and the HUD must enter and
  leave together.
- Two writes to the NPC's `ModelComponent` in one tick start from the same
  model, so the later one undoes the earlier. Trails and the stand-in refresh
  both write it; keep them on separate ticks.
- Every exit path must be safe to run twice: the dismount key, the hold
  dismount, a lost seat, death, a missing or dead NPC, disconnect, world
  transfer, a stale runtime epoch, and the debug command. All of them go
  through `MountedFlightMountLifecycleService.end`. A server stop ends nothing
  itself: the stale epoch restores the pair on the next start.
- Damage from a flown NPC must keep naming the rider as attacker
  (`MountedFlightRiderDamageSystem`), so PvP and protection rules apply.
- Use focused services and `CommandBuffer`; keep systems as orchestration.

## Route Related Work

- Use `$tamework-config-authoring` for `TwMountedFlightConfig` schema,
  inheritance, defaults, or editor behavior.
- Use `$tamework-runtime-safety` for ECS, threading, tick, cadence, or async
  changes.
- Use `$particle-emotion-pipeline` only for reusable particle authoring;
  mounted flight still owns when its VFX starts and stops.
- Use `$tamework-companion-progression` for flight XP or talent tuning
  semantics.

## Verify the Lifecycle

1. Test observable activation or transition behavior and the relevant cleanup.
   Do not test only component fields, registration calls, or asset presence.
2. For recovery work, test a stale epoch, a missing source, the wrong world,
   a lost seat, and duplicate cleanup where each is a real failure mode.
3. Run runtime guard checks from `docs/agents/guardrails.md` and
   `bash ../gradlew -p .. :alecstamework:test`.
4. Verify the seat, both cameras, the stand-in rider and its armour, the HUD,
   sounds, and the restored NPC on a live server when static tests cannot
   prove the result. A second player is needed to check what others see.
5. Report session identity, input ordering, world ownership, all cleanup
   surfaces, rune-kb evidence, and remaining live gaps.
