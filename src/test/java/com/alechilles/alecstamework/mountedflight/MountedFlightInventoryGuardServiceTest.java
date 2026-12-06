package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.server.core.event.events.ecs.InventoryActiveSlotRequestEvent;
import com.hypixel.hytale.server.core.event.events.ecs.InventorySetActiveSlotEvent;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.SimpleItemContainer;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MountedFlightInventoryGuardServiceTest {
    @Test
    void findsTalismanInHotbar() throws ReflectiveOperationException {
        SimpleItemContainer hotbar = new SimpleItemContainer((short) 5);
        hotbar.setItemStackForSlot((short) 3,
                itemStack(MountedFlightInventoryGuardService.TALISMAN_ITEM_ID));

        assertEquals(3, MountedFlightInventoryGuardService.findTalismanSlot(hotbar));
    }

    @Test
    void requiresTalismanToAlreadyBeSelected() throws ReflectiveOperationException {
        SimpleItemContainer hotbar = new SimpleItemContainer((short) 5);
        hotbar.setItemStackForSlot((short) 1,
                itemStack(MountedFlightInventoryGuardService.TALISMAN_ITEM_ID));
        hotbar.setItemStackForSlot((short) 3,
                itemStack(MountedFlightInventoryGuardService.TALISMAN_ITEM_ID));

        assertEquals(1, MountedFlightInventoryGuardService.findTalismanSlot(hotbar));
        assertTrue(MountedFlightInventoryGuardService.isTalismanSelected(hotbar, 3));
        assertFalse(MountedFlightInventoryGuardService.isTalismanSelected(hotbar, 2));
        assertFalse(MountedFlightInventoryGuardService.isTalismanSelected(hotbar, -1));
    }

    @Test
    void auxiliaryClientSelectionChangesAreLockedWhileServerRestorationRemainsAllowed() {
        MountedFlightComponent flight = new MountedFlightComponent();
        flight.setLockedHotbarSlot(3);

        assertTrue(MountedFlightInventoryGuardSystem.shouldCancel(flight,
                request(InventoryComponent.UTILITY_SECTION_ID, false)));
        assertTrue(MountedFlightInventoryGuardSystem.shouldCancel(flight,
                request(InventoryComponent.TOOLS_SECTION_ID, false)));
        assertFalse(MountedFlightInventoryGuardSystem.shouldCancel(flight,
                request(InventoryComponent.HOTBAR_SECTION_ID, false)));
        assertFalse(MountedFlightInventoryGuardSystem.shouldCancel(flight,
                request(InventoryComponent.UTILITY_SECTION_ID, true)));
    }

    @Test
    void hotbarChangesRestoreTheLockedTalismanSlot() {
        MountedFlightComponent flight = new MountedFlightComponent();
        flight.setLockedHotbarSlot(3);

        assertTrue(MountedFlightHotbarGuardSystem.shouldRestore(flight,
                new InventorySetActiveSlotEvent(InventoryComponent.HOTBAR_SECTION_ID, 3, (byte) 4)));
        assertFalse(MountedFlightHotbarGuardSystem.shouldRestore(flight,
                new InventorySetActiveSlotEvent(InventoryComponent.HOTBAR_SECTION_ID, 4, (byte) 3)));
    }

    private static InventoryActiveSlotRequestEvent request(int sectionId, boolean serverRequest) {
        return new InventoryActiveSlotRequestEvent(sectionId, 3, (byte) 4, serverRequest);
    }

    private static ItemStack itemStack(String itemId) throws ReflectiveOperationException {
        ItemStack itemStack = (ItemStack) unsafe().allocateInstance(ItemStack.class);
        setField(ItemStack.class, itemStack, "itemId", itemId);
        setField(ItemStack.class, itemStack, "quantity", 1);
        return itemStack;
    }

    private static void setField(Class<?> type, Object target, String fieldName, Object value)
            throws ReflectiveOperationException {
        Field field = type.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Unsafe unsafe() throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return (Unsafe) unsafe.get(null);
    }
}
