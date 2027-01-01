package com.alechilles.alecstamework.api.itemchange;

import com.hypixel.hytale.server.core.inventory.ItemStack;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Hears why Tamework is about to change items, so that a mod that watches inventories can tell a harvest from a
 * trade. It cannot change or stop anything.
 *
 * <p>Tamework calls every method on the thread that makes the change, usually a world thread, right in the middle of
 * the game action. Answer from memory and return at once. An exception is caught and never reaches the game action;
 * Tamework logs the first one.</p>
 */
public interface ItemChangeListener {
    /**
     * Tamework is about to change items in an inventory. Every inventory change this thread makes until
     * {@link #finished} belongs to {@code change}. Changes can nest: the innermost one applies. The change can still
     * fail, so this alone does not mean that items moved.
     */
    void starting(@Nonnull ItemChange change);

    /**
     * The change from {@link #starting} is over, whether it succeeded, failed or threw. Called on the same thread
     * with the same object, innermost first. Not called for a change whose {@link #starting} threw. A change that
     * was running when the listener was removed is still finished.
     */
    void finished(@Nonnull ItemChange change);

    /**
     * Tamework is about to drop {@code stack} on the ground. This is the instance the ground item will hold, so a
     * listener can recognize it when someone picks it up. Do not change it.
     */
    default void dropping(@Nonnull ItemChange change, @Nonnull ItemStack stack) {
    }

    /**
     * Items went into or out of a container without passing through a player's inventory: a coop's products, food an
     * animal eats from a trough, or a capture item exchanged inside a chest.
     *
     * @param ownerUuid the animal's owner, or null when it has none or it is not known
     * @param stack     the item. Its own quantity may differ from {@code quantity}
     * @param quantity  how many were added, or a negative number for how many were taken
     */
    default void changedInContainer(@Nonnull ItemChange change, @Nullable UUID ownerUuid, @Nonnull ItemStack stack,
                                    int quantity) {
    }
}
