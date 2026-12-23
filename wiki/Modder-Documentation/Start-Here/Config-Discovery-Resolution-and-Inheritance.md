---
title: "Config Discovery, Resolution, and Inheritance"
order: 5
published: true
draft: false
---
# Config Discovery, Resolution, and Inheritance

Parent: [Start Here](/mod/alecs-tamework/start-here) | [Modder Documentation](/mod/alecs-tamework/modder-documentation)

This page is the working mental model for how Tamework finds config assets, chooses the active one, and applies parent fallback.

## Asset Families and Locations
- `TwGlobalConfig`: `<ModRoot>/Server/Tamework/Global/*.json`
- `TwCompanionConfig`: `<ModRoot>/Server/Tamework/Companion/*.json`
- `TwInteractionConfig`: `<ModRoot>/Server/Tamework/Interactions/*.json`
- `TwSpawnerConfig`: `<ModRoot>/Server/Tamework/Items/Spawners/*.json`
- `TwNameItemConfig`: `<ModRoot>/Server/Tamework/Items/Naming/*.json`
- `TwNamesConfig`: `<ModRoot>/Server/Tamework/Names/*.json`
- `TwCommandItemConfig`: `<ModRoot>/Server/Tamework/Items/Commands/*.json`
- `TwHappinessConfig`: `<ModRoot>/Server/Tamework/Happiness/*.json`
- `TwNeedsConfig`: `<ModRoot>/Server/Tamework/Needs/*.json`
- `TwBreedingConfig`: `<ModRoot>/Server/Tamework/Breeding/*.json`
- `TwAttachmentMigrationConfig`: `<ModRoot>/Server/Tamework/AttachmentMigrations/*.json`
- `TwDynamicAttachmentsConfig`: `<ModRoot>/Server/Tamework/DynamicAttachments/*.json`
- `TwTraitConfig`: `<ModRoot>/Server/Tamework/Traits/*.json`
- `TwCoopConfig`: `<ModRoot>/Server/Tamework/Items/Coops/*.json`
- `TwCapturePolicyConfig`: `<ModRoot>/Server/Tamework/CapturePolicies/*.json`
- `TwPopulationGroupConfig`: `<ModRoot>/Server/Tamework/PopulationGroups/*.json`
- `TwDebugConfig`: `<ModRoot>/Server/Tamework/Debug/*.json`

## Pick the Right Family First
- Use `TwGlobalConfig` for shared server-wide defaults, infrastructure, asset-set gates, population limits, and SimpleClaims policy.
- Use `TwCompanionConfig` for role-scoped ownership, command behavior, paid
  revival, and timed summon/storage policy.
- Use `TwInteractionConfig` for optimized interaction authoring.
- Use `TwSpawnerConfig`, `TwNameItemConfig`, and `TwCommandItemConfig` when the behavior is bound to an item.
- Use `TwNamesConfig` when naming UI randomization should resolve from reusable name pools.
- Use `TwHappinessConfig`, `TwNeedsConfig`, `TwBreedingConfig`, `TwAttachmentMigrationConfig`, `TwDynamicAttachmentsConfig`, and `TwTraitConfig` for progression state and attachment appearance.
- Use `TwCoopConfig` when runtime behavior is keyed to a coop id.
- Use `TwPopulationGroupConfig` to classify roles into namespaced durable
  population groups and set global/per-world owned/active limits.
- Use `TwDebugConfig` for dev-only default debug toggles.

## Resolution Patterns
### Single active config
These families resolve to one active asset:
- `TwGlobalConfig`
- `TwDebugConfig`

Rule:
- highest enabled `Priority` wins

### Role-scoped config
These families match by NPC role:
- `TwCompanionConfig`
- `TwInteractionConfig`
- `TwHappinessConfig`
- `TwNeedsConfig`
- `TwBreedingConfig`
- `TwAttachmentMigrationConfig`
- `TwDynamicAttachmentsConfig`
- `TwTraitConfig`
- `TwCapturePolicyConfig`
- `TwPopulationGroupConfig`

Rule:
- highest enabled `Priority` whose `RoleIds` contains the role wins

### Item-scoped config
These families resolve from the item in use:
- `TwSpawnerConfig` by `EmptyItemId`
- `TwNameItemConfig` by `ItemId`
- `TwCommandItemConfig` by `ItemIds`

### Name-pool config
- `TwNamesConfig` resolves by pool id (for example from `TwNameItemConfig.Naming.RandomNamesId`)

### Coop-scoped config
- `TwCoopConfig` resolves by `CoopId`

## Special Resolution Cases
### `TwInteractionConfig`
Optimized interactions have an additional runtime selection layer:
1. explicit `ConfigId` on `TameworkInteract`
2. role param named by `TwGlobalConfig.InteractionDefaults.InteractionConfigParam`
3. normal role-based priority resolution

Use `ConfigId` when deterministic selection matters.

### `TwGlobalConfig.SimpleClaims`
SimpleClaims settings are resolved from the best enabled global config that explicitly defines a `SimpleClaims` section. This prevents unrelated global configs from suppressing claim rules by accident.

### `TwDynamicAttachmentsConfig`
Dynamic attachment configs are role-scoped but evaluate all matching rule entries in priority order. Higher-priority configs run before lower-priority configs, then higher-priority rules run before lower-priority rules. The first matching rule to select a slot wins for that slot.

`Persistence: "Permanent"` writes the selected attachment into the NPC's stored attachment selections. It stays after the condition stops matching. `Persistence: "WhileMatching"` applies a reversible overlay; when the condition stops matching, or when the role no longer has dynamic attachment rules, Tamework restores the previous slot value.

Runtime evaluation is deliberately staggered and cached: Tamework sweeps periodically instead of every tick, pre-indexes rules by role, skips NPCs with no configured role rules, and fingerprints observed state so unchanged NPCs do not rewrite components.

## Priority and Tie Strategy
- Higher `Priority` wins.
- Keep priorities intentional rather than relying on tie behavior.
- Use a base config at low priority and higher-priority overlays for specific packs or environments.
- Avoid having multiple assets compete for the same exact role or item unless you are deliberately overriding one.

## Parent Fallback Contract
Tamework follows one consistent inheritance model:
- Omitted top-level key: inherit parent value.
- Explicit top-level object section: inherit missing nested keys from parent.
- Explicit scalar key: child value wins.
- Explicit array or map: child value replaces parent value.

Examples:
- Omit `Command` in a child `TwCompanionConfig` to inherit the entire section.
- Author only `Command.Travel.OnTransferFailure` in a child and all other `Travel` keys still inherit.
- Author `RoleIds`, `CommandList`, `Traits`, `Families`, or `IconOverrides` in a child and the parent array is replaced, not merged.

### Required Exception
- `TwBreedingConfig.RoleOverrides` is local-only and never inherited.

## Reload Boundaries
`/tw config reload` only reloads item-feature families:
- `TwSpawnerConfig`
- `TwNameItemConfig`
- `TwCommandItemConfig`

Everything else refreshes through normal asset loaded and removed events:
- global
- companion
- interactions
- progression families
- coop configs
- capture policy and population-group configs
- debug config

## Practical Workflow
1. Decide whether the behavior is global, role-scoped, item-scoped,
   coop-scoped, population-group-scoped, or debug-only.
2. Put the asset in the correct folder first.
3. Keep priorities sparse and deliberate.
4. Use parent fallback for shared defaults, but remember arrays and maps replace.
5. Test the exact role, item, or coop id you expect to resolve.
6. Use `/tw config reload` only when you edited an item config family.

## Related Pages
- [TwGlobalConfig Reference](/mod/alecs-tamework/twglobalconfig-reference)
- [TwCompanionConfig Reference](/mod/alecs-tamework/twcompanionconfig-reference)
- [TwInteractionConfig Reference](/mod/alecs-tamework/twinteractionconfig-reference)
- [TwCommandItemConfig Reference](/mod/alecs-tamework/twcommanditemconfig-reference)
- [TwBreedingConfig Reference](/mod/alecs-tamework/twbreedingconfig-reference)
- [TwAttachmentMigrationConfig Reference](/mod/alecs-tamework/twattachmentmigrationconfig-reference)
- [TwDynamicAttachmentsConfig Reference](/mod/alecs-tamework/twdynamicattachmentsconfig-reference)
- [TwAttachmentEffectConfig Reference](/mod/alecs-tamework/twattachmenteffectconfig-reference)
- [TwPopulationGroupConfig Reference](/mod/alecs-tamework/twpopulationgroupconfig-reference)



