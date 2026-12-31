package com.alechilles.alecstamework.api.internal;

import com.alechilles.alecstamework.api.itemchange.ItemChange;
import com.alechilles.alecstamework.api.itemchange.ItemChangeApi;
import com.alechilles.alecstamework.api.itemchange.ItemChangeListener;
import com.alechilles.alecstamework.api.itemchange.ItemChangeReason;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a registered item change listener hears, and that it can never disturb the game action. */
class ItemChangesTest {
    private final ItemChanges registry = new ItemChanges();
    private final List<String> heard = new ArrayList<>();

    @AfterEach
    void close() {
        registry.close();
    }

    @Test
    void nestedChangesFinishInnermostFirst() {
        registry.register(recorder());

        try (ItemChanges.Scope outer = ItemChanges.starting(ItemChangeReason.ANIMAL_PRODUCT, "Cow")) {
            try (ItemChanges.Scope inner = ItemChanges.givingBack(ItemChangeReason.ANIMAL_CARE, "Cow")) {
                heard.add("moved");
            }
        }

        assertEquals(List.of("start ANIMAL_PRODUCT Cow", "start ANIMAL_CARE Cow back", "moved",
                "finish ANIMAL_CARE Cow back", "finish ANIMAL_PRODUCT Cow"), heard);
    }

    @Test
    void aFailedGameActionStillFinishesTheChange() {
        registry.register(recorder());

        assertThrows(IllegalStateException.class, () -> {
            try (ItemChanges.Scope change = ItemChanges.starting(ItemChangeReason.CAPTURE_ITEM, "Crate")) {
                throw new IllegalStateException("inventory refused");
            }
        });

        assertEquals(List.of("start CAPTURE_ITEM Crate", "finish CAPTURE_ITEM Crate"), heard);
    }

    @Test
    void aThrowingListenerNeverReachesTheGameAction() {
        ItemStack stack = new Stack("Milk", 1);
        registry.register(new ItemChangeListener() {
            @Override
            public void starting(ItemChange change) {
                heard.add("start");
                if (change.detail() == null) {
                    throw new AssertionError("listener bug");
                }
            }

            @Override
            public void finished(ItemChange change) {
                heard.add("finish");
                throw new IllegalStateException("listener bug");
            }

            @Override
            public void dropping(ItemChange change, ItemStack dropped) {
                throw new NoSuchMethodError("listener bug");
            }

            @Override
            public void changedInContainer(ItemChange change, UUID owner, ItemStack changed, int quantity) {
                throw new IllegalStateException("listener bug");
            }
        });

        assertDoesNotThrow(() -> {
            // Its start failed, so this one is not finished.
            ItemChanges.starting(ItemChangeReason.TEST, null).close();
            ItemChanges.starting(ItemChangeReason.TEST, "Milk").close();
            ItemChanges.dropping(ItemChangeReason.ANIMAL_PRODUCT, "Cow", stack);
            ItemChanges.changedInContainer(ItemChangeReason.ANIMAL_PRODUCT, "Cow", null, stack, 1);
        });
        assertEquals(List.of("start", "start", "finish"), heard);
    }

    @Test
    void aChangeInProgressFinishesWithTheListenerThatHeardItStart() throws Exception {
        AutoCloseable first = registry.register(recorder());
        ItemChanges.Scope running = ItemChanges.starting(ItemChangeReason.PLACED_BLOCK, null);

        first.close();
        registry.register(new ItemChangeListener() {
            @Override
            public void starting(ItemChange change) {
                heard.add("second listener");
            }

            @Override
            public void finished(ItemChange change) {
                heard.add("second listener");
            }
        });
        first.close(); // An old handle never removes the next listener.
        running.close();
        running.close();

        assertTrue(ItemChanges.listening());
        assertEquals(List.of("start PLACED_BLOCK null", "finish PLACED_BLOCK null"), heard);
    }

    @Test
    void dropsAndContainersCarryTheStackAndTheSignedQuantity() {
        UUID owner = UUID.randomUUID();
        registry.register(recorder());

        ItemChanges.dropping(ItemChangeReason.ANIMAL_PRODUCT, "Sheep", new Stack("Wool", 2));
        ItemChanges.changedInContainer(ItemChangeReason.ANIMAL_CARE, "Sheep", owner, new Stack("Wheat", 9), -1);
        ItemChanges.changedInContainer(ItemChangeReason.ANIMAL_CARE, "Sheep", owner, new Stack("Wheat", 9), 0);

        assertEquals(List.of("drop ANIMAL_PRODUCT Sheep Wool", "container ANIMAL_CARE Sheep Wheat -1 " + owner), heard);
    }

    @Test
    void oneListenerAtATimeAndNoneAfterShutdown() {
        registry.register(recorder());
        assertThrows(IllegalStateException.class, () -> registry.register(recorder()));

        registry.close();
        ItemChanges.starting(ItemChangeReason.TEST, "Milk").close();

        assertFalse(registry.available());
        assertThrows(IllegalStateException.class, () -> registry.register(recorder()));
        assertThrows(IllegalStateException.class, () -> ItemChangeApi.unavailable().register(recorder()));
        assertEquals(List.of(), heard);
    }

    @Test
    void withoutAListenerNothingIsAllocated() {
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        ItemStack stack = new Stack("Milk", 1);
        long before = 0L;
        for (int round = 0; round < 2; round++) { // The first round loads classes.
            before = threads.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 10_000; i++) {
                try (ItemChanges.Scope change = ItemChanges.starting(ItemChangeReason.ANIMAL_CARE, "Cow")) {
                    ItemChanges.dropping(ItemChangeReason.ANIMAL_PRODUCT, "Cow", stack);
                    ItemChanges.changedInContainer(ItemChangeReason.ANIMAL_PRODUCT, "Cow", null, stack, 1);
                }
            }
        }
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;

        assertTrue(allocated < 10_000L, "allocated " + allocated + " bytes in 10,000 rounds");
    }

    private ItemChangeListener recorder() {
        return new ItemChangeListener() {
            @Override
            public void starting(ItemChange change) {
                heard.add("start " + text(change));
            }

            @Override
            public void finished(ItemChange change) {
                heard.add("finish " + text(change));
            }

            @Override
            public void dropping(ItemChange change, ItemStack stack) {
                heard.add("drop " + text(change) + " " + stack.getItemId());
            }

            @Override
            public void changedInContainer(ItemChange change, UUID owner, ItemStack stack, int quantity) {
                heard.add("container " + text(change) + " " + stack.getItemId() + " " + quantity + " " + owner);
            }
        };
    }

    private static String text(ItemChange change) {
        return change.reason() + " " + change.detail() + (change.givenBack() ? " back" : "");
    }

    /** A stack that needs no loaded item assets. */
    private static final class Stack extends ItemStack {
        private Stack(String itemId, int quantity) {
            this.itemId = itemId;
            this.quantity = quantity;
        }
    }
}
