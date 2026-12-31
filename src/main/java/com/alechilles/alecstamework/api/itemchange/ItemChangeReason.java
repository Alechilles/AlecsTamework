package com.alechilles.alecstamework.api.itemchange;

/** Why Tamework gives, takes or exchanges items. Later versions may add reasons. */
public enum ItemChangeReason {
    /**
     * An animal's product: a harvest, a cull reward, or what an animal leaves in its coop. Also the empty container a
     * harvest fills. The detail is the animal's role id.
     */
    ANIMAL_PRODUCT,
    /**
     * Items spent on an animal: food, name items, taming and capture attempts, equipment and revive costs. The detail
     * is the animal's role id.
     */
    ANIMAL_CARE,
    /**
     * A capture item is exchanged for its filled or empty form, or a filled one is handed over. The detail is the id
     * of the item before the exchange, or of the item handed over.
     */
    CAPTURE_ITEM,
    /** An item is placed in the world as an entity, such as a scarecrow, or taken back from it. No detail. */
    PLACED_BLOCK,
    /**
     * A stand-in item takes a slot for a while, such as the ability runes while riding, or makes room for the
     * original again. The detail is the id of the stand-in.
     */
    TEMPORARY_SWAP,
    /** Tamework's own in-game self-test gives or takes the item. The detail is the item id. */
    TEST
}
