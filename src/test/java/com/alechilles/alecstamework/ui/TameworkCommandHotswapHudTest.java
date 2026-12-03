package com.alechilles.alecstamework.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alechilles.alecstamework.items.CommandHotswapHudViewModel;
import com.hypixel.hytale.protocol.ToClientPacket;
import com.hypixel.hytale.protocol.ToServerPacket;
import com.hypixel.hytale.protocol.io.ChannelConnection;
import com.hypixel.hytale.protocol.packets.interface_.CustomHud;
import com.hypixel.hytale.server.core.io.PacketHandler;
import com.hypixel.hytale.server.core.io.ProtocolVersion;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Verifies the command hotswap HUD packet lifecycle. */
class TameworkCommandHotswapHudTest {
    @Test
    void hideNowClearsHudWithoutTargetingRemovedElements() {
        CapturingPacketHandler packets = new CapturingPacketHandler();
        PlayerRef playerRef = testPlayerRef(UUID.randomUUID(), "HudTester", "en-US", packets);
        TameworkCommandHotswapHud hud = new TameworkCommandHotswapHud(
                playerRef, hiddenModel());

        hud.hideNow();

        CustomHud packet = assertInstanceOf(CustomHud.class, packets.lastPacket);
        assertEquals(TameworkCommandHotswapHud.HUD_KEY, packet.hudId);
        assertTrue(packet.clear);
        assertTrue(packet.commands == null || packet.commands.length == 0,
                "A cleared HUD cannot target elements from its removed UI tree");
    }

    private static CommandHotswapHudViewModel hiddenModel() {
        return new CommandHotswapHudViewModel(
                CommandHotswapHudViewModel.Slot.hidden("LMB"),
                CommandHotswapHudViewModel.Slot.hidden("RMB"),
                CommandHotswapHudViewModel.Slot.hidden("Q"),
                CommandHotswapHudViewModel.Slot.hidden("E"),
                CommandHotswapHudViewModel.Slot.hidden("R"),
                CommandHotswapHudViewModel.GroupStatus.hidden());
    }

    private static final class CapturingPacketHandler extends PacketHandler {
        private ToClientPacket lastPacket;

        private CapturingPacketHandler() {
            super((ChannelConnection) null, new ProtocolVersion(0));
        }

        @Override
        public String getIdentifier() {
            return "hotswap-hud-test";
        }

        @Override
        public void accept(ToServerPacket packet) {
        }

        @Override
        public void writeNoCache(ToClientPacket packet) {
            assertNotNull(packet);
            lastPacket = packet;
        }
    }

    /**
     * Builds a PlayerRef without its constructor: in Hytale 0.8 the constructor creates a
     * WorldMapTracker that needs a running server. These tests use only identity, language and packets.
     */
    private static PlayerRef testPlayerRef(java.util.UUID uuid, String username, String language,
                                           com.hypixel.hytale.server.core.io.PacketHandler packetHandler) {
        try {
            java.lang.reflect.Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
            PlayerRef ref = (PlayerRef) unsafe.allocateInstance(PlayerRef.class);
            Object[][] values = {
                    {"uuid", uuid}, {"username", username}, {"language", language}, {"packetHandler", packetHandler}};
            for (Object[] value : values) {
                java.lang.reflect.Field field = PlayerRef.class.getDeclaredField((String) value[0]);
                unsafe.putObject(ref, unsafe.objectFieldOffset(field), value[1]);
            }
            return ref;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
