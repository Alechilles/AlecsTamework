package com.alechilles.alecstamework.damage;

import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.lang.reflect.Field;
import sun.misc.Unsafe;

public final class TestNpcComponentScope implements AutoCloseable {
    private final Field instance;
    private final Object previous;

    public TestNpcComponentScope(ComponentType<EntityStore, NPCComponent> type) throws Exception {
        instance = NPCPlugin.class.getDeclaredField("instance");
        instance.setAccessible(true);
        previous = instance.get(null);
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        NPCPlugin plugin = (NPCPlugin) ((Unsafe) unsafeField.get(null)).allocateInstance(TestNpcPlugin.class);
        Field componentType = NPCPlugin.class.getDeclaredField("npcComponentType");
        componentType.setAccessible(true);
        componentType.set(plugin, type);
        Field legacyType = NPCPlugin.class.getDeclaredField("legacyNpcEntityComponentType");
        legacyType.setAccessible(true);
        legacyType.set(plugin, new ComponentType<>());
        instance.set(null, plugin);
    }

    private static final class TestNpcPlugin extends NPCPlugin {
        private TestNpcPlugin() {
            super(null);
        }

        @Override
        public int getIndex(String roleName) {
            return -1;
        }
    }

    @Override
    public void close() throws Exception {
        instance.set(null, previous);
    }
}
