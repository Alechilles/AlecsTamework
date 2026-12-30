---
title: "Config Loading, Registries, Inheritance, and Overrides"
order: 5
published: true
draft: false
---
# Config Loading, Registries, Inheritance, and Overrides

Parent: [Core Architecture](/mod/alecs-tamework/core-architecture) | [Developer Documentation](/mod/alecs-tamework/developer-documentation)

## Asset registration
`Tamework.java` registers each config asset family during setup and tracks registration state with per-family booleans such as `globalAssetsRegistered`, `commandAssetsRegistered`, and `debugAssetsRegistered`.

## Item feature registries
- `ItemFeatureRegistry`
- `NameItemRegistry`
- `CommandItemRegistry`

These are the registries that `/tw config reload` refreshes directly.

## Inheritance model
- Asset families implement parent fallback through `TwParentFallbackAsset`
- `TwAssetInheritanceFallback` repairs inherited views across the asset map
- Sectioned configs inherit missing nested fields instead of forcing full subtree replacement

## Override runtime
`TwConfigOverrideManager` discovers local override JSON, merges it with source JSON, stages a fully materialized pack, and loads that merged view back into the asset store. It also owns snapshot and staging directories under the universe-local override root.

## Editor schema support
- `TwConfigSchemaAdapter` derives editable field descriptors from codec schema metadata
- Each entry in a list of objects is its own section. Overrides replace a list as a whole, so the first edit copies the inherited list into the override. Later changes to that list in the mod do not apply until the override is reset
- Adding or removing list entries is done in the override file
- `TwConfigEditorFieldPolicy` controls field presentation
- `TameworkConfigEditorPage` is the UI entry point for in-game editing flows

## Reload boundaries
- Item configs: explicit registry reload
- Other config families: asset load and remove events
- Override reload suppresses selected asset events to avoid recursive or inconsistent refresh behavior

## Related Pages
- [Bootstrap, Builder Registration, and Extension Points](/mod/alecs-tamework/bootstrap-builder-registration-and-extension-points)
- [Optimized Interaction Pipeline Internals](/mod/alecs-tamework/optimized-interaction-pipeline-internals)



