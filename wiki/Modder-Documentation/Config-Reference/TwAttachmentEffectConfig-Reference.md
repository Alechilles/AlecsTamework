---
title: "TwAttachmentEffectConfig Reference"
order: 28
published: true
draft: false
---
# TwAttachmentEffectConfig Reference

Parent: [Config Reference](/mod/alecs-tamework/config-reference) | [Modder Documentation](/mod/alecs-tamework/modder-documentation)

`TwAttachmentEffectConfig` keeps an entity effect active on a tamed companion while a model attachment is equipped. Use it for equipment that should do something as well as look different, such as horse armor that reduces damage.

Assets live under:

```text
Server/Tamework/AttachmentEffects/*.json
```

## Fields

| Field | Type | Default | Notes |
| --- | --- | --- | --- |
| `Enabled` | boolean | `true` | Disabled configs are ignored. |
| `Slot` | string | none | Attachment slot to read: a key in the model's `RandomAttachmentSets`. |
| `Effects` | map | `{}` | Attachment value to entity effect ID. Values without an entry grant nothing. |

Slot and value matching ignores case and surrounding whitespace. Effect IDs must match exactly.

## Resolution and inheritance

There is no `Priority` and no single winner. Every enabled config contributes, so your pack can add its own slot without patching anyone else's config. If several configs map the same slot and value, the companion gets all of their effects.

A child config inherits each omitted field from its parent. An explicit `Effects` map replaces the parent's whole map.

## How effects are applied

- Effects apply only to tamed companions.
- An effect is added when the attachment is equipped and removed when it is swapped or taken off. Equipping through `tamework:exchange_attachment` or `tamework:set_attachment_from_held_item` applies it at once. Other changes, such as respawning or editing the config, are picked up within about a second.
- The effect lasts until the equipment comes off, even if the effect asset sets a `Duration`.
- If something else clears the effect, Tamework puts it back.
- **Make separate effects for your equipment.** Tamework owns every effect named here and removes it when no equipped attachment grants it, even if something else applied it.
- If the server log warns that a `TwAttachmentEffectConfig` names an effect that is not loaded, check the ID.

Before you remove a mapping from a released pack, note that companions saved with the effect keep it after a restart if the effect asset still exists. Remove the effect asset as well, or keep a mapping that names it.

If no enabled Tamework config used companion movement or attachment effects at startup, restart the server after adding your first one.

## Horse armor example

This gives two barding tiers different protection. It assumes the horse model has a `MyMod_Barding` slot with `None`, `Iron`, and `Steel` values, and that an [interaction](/mod/alecs-tamework/interaction-extensions-api-reference) equips them.

`Server/Tamework/AttachmentEffects/MyModBarding.json`:

```json
{
  "Slot": "MyMod_Barding",
  "Effects": {
    "Iron": "MyMod_Barding_Iron",
    "Steel": "MyMod_Barding_Steel"
  }
}
```

`Server/Entity/Effects/MyMod_Barding_Iron.json`:

```json
{
  "Infinite": true,
  "DamageResistance": {
    "Physical": [{ "CalculationType": "Percent", "Amount": 0.2 }],
    "Slashing": [{ "CalculationType": "Percent", "Amount": 0.2 }],
    "Bludgeoning": [{ "CalculationType": "Percent", "Amount": 0.2 }],
    "Projectile": [{ "CalculationType": "Percent", "Amount": 0.2 }]
  }
}
```

`Amount` `0.2` with `Percent` means 20% less damage. `Flat` subtracts a fixed amount instead. Hytale rounds the final damage to a whole number, so a small percentage may not change a weak hit. List every damage cause you want to reduce: an effect's `Physical` entry does not also cover `Slashing` or other causes that inherit from it.

## Related Pages
- [TwCompanionMovementConfig Reference](/mod/alecs-tamework/twcompanionmovementconfig-reference) for equipment that changes speed
- [TwAttachmentDisplayConfig Reference](/mod/alecs-tamework/twattachmentdisplayconfig-reference) for the names players see
- [TwBreedingConfig Reference](/mod/alecs-tamework/twbreedingconfig-reference) for `ExcludedSets`, which stops offspring inheriting equipment
