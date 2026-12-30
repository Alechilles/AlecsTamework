---
title: "TwLevelingConfig Reference"
order: 18
published: true
draft: false
---
# TwLevelingConfig Reference

Parent: [Config Reference](/mod/alecs-tamework/config-reference) | [Modder Documentation](/mod/alecs-tamework/modder-documentation)

`TwLevelingConfig` controls companion XP gain, the level curve, level-based passive stat growth, and how many talent points each level grants.

## Path
`Server/Tamework/Leveling/*.json`

## Resolution
- Role-scoped by `RoleIds`
- Higher `Priority` wins when multiple enabled configs match the same role

## Inheritance
- Omitted top-level object sections inherit from the parent
- Explicit object sections inherit missing nested keys from the parent
- Explicit arrays replace the parent value

## Top-Level Fields
- `Enabled`
- `Priority`
- `RoleIds`
- `Levels`
- `XpSources`
- `StatGrowth`
- `TalentPoints`

## `Levels`
- `MaxLevel`: hard cap for level progression
- `BaseXp`: XP needed for the first level-up
- `GrowthFactor`: multiplier applied to each successive level-up requirement

## `XpSources`
- `Feed.FlatXp`: flat XP for successful feed interactions
- `Feed.AwardCooldownSeconds`: minimum seconds between feed XP awards for the same companion; `0` disables the cooldown
- `Harvest.FlatXp`: flat XP for successful harvest drops
- `Harvest.AwardCooldownSeconds`: reserved for cooldown-aware simple harvest XP behavior; currently `0` is typical
- `Breeding.FlatXp`: flat XP awarded to each parent when breeding produces offspring
- `Breeding.AwardCooldownSeconds`: reserved for cooldown-aware simple breeding XP behavior; currently `0` is typical
- `Combat.DamageDealtXpPerPoint`: XP per point of final damage dealt
- `Combat.DamageTakenXpPerPoint`: XP per point of final damage taken
- `Combat.MinimumDamageEvent`: minimum final damage before the event awards combat XP
- `Combat.AwardVsPlayers`: allow combat XP against or from players
- `Combat.AwardVsOwnedAllies`: allow combat XP between entities with the same owner

## `StatGrowth`
- `Effects[]`: array of shared effect-key multipliers applied by level
- `EffectKey`: shared progression effect key like `MaxHealthMultiplier` or `DamageDealtMultiplier`
- `PerLevel`: additive growth above level 1

## `TalentPoints`
- `PointsPerLevel`: talent points granted per level-up after level 1

## Changing Roles
A companion can change role while it is out, for example to evolve. Use the game's own `Role` NPC action, or the
`SetRole` effect of a `TwInteractionConfig`. In a role, you can play an animation or particles first and delay the
`Role` action with `Timeout`:

```json
"Actions": [
  {
    "Type": "Timeout",
    "Delay": [2, 2],
    "Action": { "Type": "Role", "Role": "My_Evolved_Role" }
  }
]
```

- If both roles use the same leveling config, nothing about the level changes.
- If the new role uses another leveling config, the companion keeps its level and its progress to the next one. Its
  total XP is converted to the new curve, and the new config's `StatGrowth` applies.
- A lower `MaxLevel` caps the level. Changing back later does not restore the lost levels.
- Talents are reset when the new role's talent tree does not match the old one.
- A grown animal stays in its new role. Babies and adolescents still change role as they grow, so evolve adults only.

## Related Pages
- [TwTalentConfig Reference](/mod/alecs-tamework/twtalentconfig-reference)
- [Progression Systems Guide](/mod/alecs-tamework/progression-systems-guide)
