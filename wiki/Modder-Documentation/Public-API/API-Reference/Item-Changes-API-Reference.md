---
title: "Item Changes API Reference"
order: 28
published: true
draft: false
---
# Item Changes API Reference

Parent: [API Reference](/mod/alecs-tamework/api-reference)

`TameworkApi.itemChanges()` returns an `ItemChangeApi` (package
`com.alechilles.alecstamework.api.itemchange`). Check the `ITEM_CHANGE_REASONS`
capability and `available()` before using it. Older or degraded
implementations return an unavailable facade, whose `register` throws
`IllegalStateException`.

A mod that watches inventories sees that milk appeared, but not why. This API
gives the reason while Tamework makes the change. Use it for statistics, logs
or quest progress. A listener cannot change or stop anything.

## Registering

`register(ItemChangeListener)` accepts one listener and returns an idempotent
`AutoCloseable`. Close it when your mod stops. A second active listener, or
registering after shutdown, throws `IllegalStateException`. Tamework also
removes the listener at shutdown.

## What a listener hears

| Method | When |
| --- | --- |
| `starting(change)` | Right before Tamework changes an inventory. Every inventory change that thread makes until `finished` belongs to `change`. |
| `finished(change)` | Right after, with the same object on the same thread, also when the change failed or threw. |
| `dropping(change, stack)` | Right before an item drops on the ground. `stack` is the instance the ground item will hold. Optional. |
| `changedInContainer(change, ownerUuid, stack, quantity)` | After items went into (positive) or out of (negative) a container without passing through a player's inventory: coop products, food eaten from a trough, a capture item exchanged inside a chest. `ownerUuid` is the animal's owner, or null when there is none or it is not known. Optional. |

Changes can nest. The innermost one applies, and they finish innermost first.
`starting` does not promise that items move, because the inventory can still
refuse them. If `starting` throws, that change is not finished. A change that
is running when you close your registration is still finished.

`ItemChange` has a `reason`, a `detail` and `givenBack`. `givenBack` is true
when what the player gets is what an earlier change with the same reason and
detail took, such as the cost of a revive that failed.

| `ItemChangeReason` | Covers | Detail |
| --- | --- | --- |
| `ANIMAL_PRODUCT` | Harvests, cull rewards and coop products, and the empty container a harvest fills. | The animal's role id. |
| `ANIMAL_CARE` | Items spent on an animal: food, name items, taming and capture attempts, equipment and revive costs. | The animal's role id. |
| `CAPTURE_ITEM` | A capture item exchanged for its filled or empty form, or a filled one handed over. | The id of the item before the exchange, or of the item handed over. |
| `PLACED_BLOCK` | A scarecrow placed in the world, or taken back. | None. |
| `TEMPORARY_SWAP` | A stand-in item that takes a slot for a while, such as the ability runes while riding. | The id of the stand-in. |
| `TEST` | Tamework's own in-game self-test. | The item id. |

The detail can be null when it is not known. Later versions may add reasons,
so handle an unknown one.

Not covered, because no item is gained or lost: Tamework writing metadata or
wear onto an item a player already holds. Players who fill a trough or empty a
coop move the items themselves, so those moves have no reason either.

## Rules for listeners

- Tamework calls you on the thread that makes the change, usually a world
  thread, in the middle of the game action. Answer from memory: no file,
  database or network access, and no waiting.
- An exception never reaches the game action. Tamework logs the first one for
  each registration.
- Do not change the inventory or the stack from a listener.
- Without a listener Tamework only checks that there is none.

```java
public final class HarvestLog implements ItemChangeListener {
    @Override
    public void starting(ItemChange change) {
        // Remember the reason for this thread's next inventory changes.
    }

    @Override
    public void finished(ItemChange change) {
        // Forget it again.
    }
}

// At startup
if (api.getCapabilities().contains(TameworkApiCapability.ITEM_CHANGE_REASONS)
        && api.itemChanges().available()) {
    itemChangeHandle = api.itemChanges().register(new HarvestLog());
}

// At shutdown
if (itemChangeHandle != null) {
    itemChangeHandle.close();
}
```
