# Hammerhead swim mount example

Native prototype status (Hytale 0.6.8): live testing receives jump input, but crouch and Q did not reach the observed handlers while mounted. The trace also omitted forward wish input, so custom W acceleration is unverified. Native swimming still introduces passive sinking. The configured controls below describe the intended behavior, not a verified working control scheme.

The optional example pack includes `Tamework_Shark_Hammerhead_Swim_Example`, a small aquatic NPC role with Hytale's `Dive` motion controller and a slow swimming wander. Its Tamework interaction config accepts raw fish for taming and uses the normal owner, crouch, and mountable checks for mounting. It now uses native mounting with an aquatic propulsion overlay. No talisman is required.

While mounted in water, hold W to accelerate to cruising speed, release W to coast and slow down, hold S to brake harder, and press Q for a temporary boost. Q uses the normal Ability1 binding and follows key remapping. Space ascends and crouch descends. Native mounting owns rider placement and dismounting. The shark retains its original role breathing rules while ridden. Spawn the role in sufficiently deep water, tame it with `Food_Fish_Raw`, then crouch and interact. This is a demonstration role, not a full shark taming or combat species. Live checks are still needed for input delivery, native prediction, vertical swimming, and surface transitions.

The role opts in with a positive `MountSwimCruiseSpeed`. Numeric role parameters tune `MountSwimAcceleration`, `MountSwimCoastDeceleration`, `MountSwimBrakeDeceleration`, `MountSwimBoostImpulse`, `MountSwimBoostCooldown` (seconds), and `MountSwimBoostDecay`. Settings are captured when mounting; dismount and remount after changing them. The example uses speeds in blocks per second and acceleration/deceleration in blocks per second squared. S brakes to zero without requesting reverse propulsion. The Q override restores any previous player ability after dismount or session recovery.

The native role uses the vanilla `Shark_Hammerhead` appearance and name translation. Native mounting is the engine's own mount seat and camera; it is not mounted flight.

The example uses a small standalone role rather than overriding the game's `Shark_Hammerhead` role. It retains an aquatic `Dive` controller and water breathing, but only demonstrates idle swimming, taming, and mounting. It does not alter vanilla shark spawn, combat, or flock behavior.

## Mounted flight example

The pack also includes `Tamework_Mounted_Flight_Example`, a tameable, mountable dragon role for mounted flight (Hytale 0.8). It uses the vanilla `Dragon_Fire` appearance and name, and walks on the ground while unmounted. Its role sets `MountMode` to `TameworkMountedFlight` and `MountedFlightConfig` to the matching `Tamework_Mounted_Flight_Example` config. The config leaves `Model.ApplyModel` and `RiderVisual.ShowRider` off, so the dragon flies in its own model and no stand-in rider is drawn: other players see the real rider on the seat set by `RiderVisual.SeatOffsetY`. Its particles, sounds and trails are off.

Spawn a tamed copy with `/tw npc spawn tamed Tamework_Mounted_Flight_Example`, or spawn the role and tame it with `Food_Wildmeat_Raw`. Then select Flightmaster's Talisman on your hotbar and crouch and interact to mount. Steer with the mouse. On the ground, tap Space to jump and hold then release it to take off. W, A, S, D, Space, left control (descend), left shift (sprint, and boost in flight), left alt (hold to walk), Q (boost), C (hold to look around), V (switch to the rider's view) and F (dismount) are the default mounted flight keys, and they can be rebound in the keybind settings. See `docs/Mounted-Flight.md` for the full list.
