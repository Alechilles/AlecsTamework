# Lessons Learned Index

The durable lesson notes live outside this repo at:

`C:\Users\22ale\AppData\Roaming\Hytale\My Mod Docs\Lessons Learned`

Agents should check these notes when a task matches the topic. Keep this index lightweight and update it when new durable lessons are added.

| Lesson file | Use when |
| --- | --- |
| `Assets-and-Load-Order.md` | Asset load order, manifest ordering, or generated patch precedence may explain behavior. |
| `Cat-Box-Block-Sets.md` | Cat box or block-set targeting behavior is involved. |
| `Debugging.md` | Logs, runtime symptoms, or source-vs-runtime mismatches need a diagnostic path. |
| `Editor-UX.md` | UI/editor behavior or authoring ergonomics are involved. |
| `Instruction-Behavior.md` | Hytale instruction/action semantics are ambiguous. |
| `Limitations.md` | A request may be blocked by known Hytale or Tamework limitations. |
| `Persistence.md` | Saved state, profile data, or override persistence may be involved. Its SQLite notes describe Tamework 4.x and the importer's sources; 5.0 stores companions as files (ADR 0011). |
| `UI.md` | Tamework UI, HUD, or interaction presentation needs design/debug context. |
| `Hytale Custom HUD Z-Order and Native Ability Overlays.md` | A custom gameplay HUD overlaps native abilities or shortcut hints, or native ability visibility differs between worlds. |
| `2026-07-15-mounted-flight-mount-session-lifecycle.md` | Mounted-flight session cleanup, stand-in rider and equipment presentation ordering, or source-NPC restoration is involved. |
| `2026-07-25-bonded-companion-lease-boundary.md` | Tamework 4.x only: bonded leases and NPC projections. 5.0 keeps bonded companions on the companion index; use it only to read 4.x behavior or imported data. |
| `2026-08-21-private-model-particle-proxies.md` | A private persistent model particle needs to follow an entity and stop through entity cleanup. |

Record lessons when they are reusable. Update this index if a durable note adds a new file or major topic. External notes are optional context; their availability is not a general completion gate.

