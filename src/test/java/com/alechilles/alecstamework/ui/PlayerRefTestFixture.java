package com.alechilles.alecstamework.ui;

import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.server.core.io.PacketHandler;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.modules.entity.player.ChunkTracker;
import java.lang.reflect.Field;
import java.util.UUID;
import sun.misc.Unsafe;

public final class PlayerRefTestFixture {
    private PlayerRefTestFixture() {
    }

    public static PlayerRef create(Holder<EntityStore> holder, UUID uuid, String username, String language,
                                   PacketHandler packetHandler, ChunkTracker chunkTracker) {
        try {
            // The 0.8 constructor registers world-map listeners with a running server.
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            PlayerRef player = (PlayerRef) ((Unsafe) unsafeField.get(null)).allocateInstance(PlayerRef.class);
            set(player, "holder", holder);
            set(player, "uuid", uuid);
            set(player, "username", username);
            set(player, "language", language);
            set(player, "packetHandler", packetHandler);
            set(player, "chunkTracker", chunkTracker);
            return player;
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void set(PlayerRef player, String name, Object value) throws ReflectiveOperationException {
        Field field = PlayerRef.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(player, value);
    }
}
