package com.alechilles.alecstamework.npc.movement;

import com.alechilles.alecstamework.damage.SimpleClaimsDamageHytaleFixture;
import com.hypixel.hytale.builtin.mounts.NPCMountComponent;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.TestEntityComponentStore;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementConfig;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/** Tests the isolated native-mount rider movement-settings scaling rule. */
class NativeMountMovementSettingsServiceTest {

    @Test
    void copiedSettingsScaleOnlyBaseSpeedOnce() {
        MovementConfig source = new TestMovementConfig(6.0F, 0.35F, 13.0F);

        MovementConfig scaled = NativeMountMovementSettingsService.copyWithScaledBaseSpeed(source, 1.25);

        assertNotSame(source, scaled);
        assertEquals(6.0F, source.getBaseSpeed());
        assertEquals(7.5F, scaled.getBaseSpeed());
        assertEquals(source.getAcceleration(), scaled.getAcceleration());
        assertEquals(source.getJumpForce(), scaled.getJumpForce());
    }

    @Test
    void invalidInputsUseNeutralMultiplier() {
        MovementConfig source = new TestMovementConfig(6.0F, 0.0F, 0.0F);

        assertEquals(6.0F,
                NativeMountMovementSettingsService.copyWithScaledBaseSpeed(source, Double.NaN).getBaseSpeed());
        assertEquals(6.0F,
                NativeMountMovementSettingsService.copyWithScaledBaseSpeed(source, 0.0).getBaseSpeed());
        assertEquals(0.0F,
                NativeMountMovementSettingsService.copyWithScaledBaseSpeed(null, 1.25).getBaseSpeed());
    }

    @Test
    void mountedProfileResolutionRetainsTheRememberedSourceProfile() {
        NativeMountMovementSettingsService service = new NativeMountMovementSettingsService();
        service.rememberLiveRoleProfile("Tetrabird_Descent_Test", null);

        assertEquals("Mount", service.resolveMountedMovementConfigId("Tetrabird_Descent_Test", null));
    }

    @Test
    void unmountedRoleRecoveryReturnsCurrentRole() {
        assertEquals("Wolf_Default", NativeMountMovementSettingsService.resolveManagedRoleId(
                false, null, "Wolf_Default"));
    }

    @Test
    void mountedRoleLookupPassesTheMountOriginalIndexToNpcPlugin() throws Exception {
        // Hytale 0.8 persists the mount's original role by name and maps it to an index through
        // the global NPCPlugin.
        NPCMountComponent mount = new NPCMountComponent();
        mount.setOriginalRoleName("Horse_Original");
        RecordingNpcPlugin plugin = allocate(RecordingNpcPlugin.class);
        plugin.originalRoleName = "Horse_Original";
        plugin.originalRoleIndex = 42;
        plugin.roleName = "Horse_Default";

        try (GlobalNpcPlugin ignored = GlobalNpcPlugin.install(plugin)) {
            assertEquals("Horse_Default", new NativeMountedRoleLookup(plugin).resolve(mount));
        }
        assertEquals(42, plugin.requestedIndex);
    }

    @Test
    void mountedRoleLookupReturnsNullWhenNpcPluginCannotMapOriginalIndex() throws Exception {
        NPCMountComponent mount = new NPCMountComponent();
        mount.setOriginalRoleName("Horse_Original");
        RecordingNpcPlugin plugin = allocate(RecordingNpcPlugin.class);
        plugin.originalRoleName = "Horse_Original";
        plugin.originalRoleIndex = 99;

        try (GlobalNpcPlugin ignored = GlobalNpcPlugin.install(plugin)) {
            assertNull(new NativeMountedRoleLookup(plugin).resolve(mount));
        }
        assertEquals(99, plugin.requestedIndex);
    }

    @Test
    void activeRiderLookupUsesSuppliedUuidAndReturnsPlayerEntity() throws Exception {
        UUID riderId = UUID.randomUUID();
        RecordingWorld world = allocate(RecordingWorld.class);
        EntityStore entityStore = new EntityStore(world);
        try (SimpleClaimsDamageHytaleFixture.HytaleModuleScope ignored =
                     SimpleClaimsDamageHytaleFixture.HytaleModuleScope.install();
             TestEntityComponentStore store = new TestEntityComponentStore(entityStore)) {
            Ref<EntityStore> riderRef = store.createReference();
            store.put(riderRef, Player.getComponentType(), allocate(Player.class));
            world.result = riderRef;

            Ref<EntityStore> resolved = new ActiveWorldRiderLookup(world, store).resolve(riderId);

            assertSame(riderRef, resolved);
            assertEquals(riderId, world.requestedUuid);
        }
    }

    @Test
    void activeRiderLookupRejectsMissingWorldEntity() throws Exception {
        UUID riderId = UUID.randomUUID();
        RecordingWorld world = allocate(RecordingWorld.class);
        EntityStore entityStore = new EntityStore(world);
        try (SimpleClaimsDamageHytaleFixture.HytaleModuleScope ignored =
                     SimpleClaimsDamageHytaleFixture.HytaleModuleScope.install();
             TestEntityComponentStore store = new TestEntityComponentStore(entityStore)) {
            assertNull(new ActiveWorldRiderLookup(world, store).resolve(riderId));
            assertEquals(riderId, world.requestedUuid);
        }
    }

    @Test
    void activeRiderLookupRejectsEntityWithoutPlayerComponent() throws Exception {
        UUID riderId = UUID.randomUUID();
        RecordingWorld world = allocate(RecordingWorld.class);
        EntityStore entityStore = new EntityStore(world);
        try (SimpleClaimsDamageHytaleFixture.HytaleModuleScope ignored =
                     SimpleClaimsDamageHytaleFixture.HytaleModuleScope.install();
             TestEntityComponentStore store = new TestEntityComponentStore(entityStore)) {
            world.result = store.createReference();

            assertNull(new ActiveWorldRiderLookup(world, store).resolve(riderId));
            assertEquals(riderId, world.requestedUuid);
        }
    }

    /** Makes a plugin the global NPCPlugin for the scope and restores the previous one. */
    private static final class GlobalNpcPlugin implements AutoCloseable {
        private final Field instance;
        private final Object previous;

        private GlobalNpcPlugin(Field instance, Object previous) {
            this.instance = instance;
            this.previous = previous;
        }

        static GlobalNpcPlugin install(NPCPlugin plugin) throws Exception {
            Field instance = NPCPlugin.class.getDeclaredField("instance");
            instance.setAccessible(true);
            GlobalNpcPlugin scope = new GlobalNpcPlugin(instance, instance.get(null));
            instance.set(null, plugin);
            return scope;
        }

        @Override
        public void close() throws Exception {
            instance.set(null, previous);
        }
    }

    private static final class RecordingNpcPlugin extends NPCPlugin {
        private String roleName;
        private String originalRoleName;
        private int originalRoleIndex = Integer.MIN_VALUE;
        private int requestedIndex = Integer.MIN_VALUE;

        private RecordingNpcPlugin() {
            super(null);
        }

        @Override
        public int getIndex(String name) {
            return name != null && name.equals(originalRoleName) ? originalRoleIndex : Integer.MIN_VALUE;
        }

        @Override
        public String getName(int originalRoleIndex) {
            requestedIndex = originalRoleIndex;
            return roleName;
        }
    }

    private static final class TestMovementConfig extends MovementConfig {
        private TestMovementConfig(float baseSpeed, float acceleration, float jumpForce) {
            super();
            this.baseSpeed = baseSpeed;
            this.acceleration = acceleration;
            this.jumpForce = jumpForce;
        }
    }

    private static final class RecordingWorld extends World {
        private UUID requestedUuid;
        private Ref<EntityStore> result;

        private RecordingWorld() throws java.io.IOException {
            super("unused", Path.of("."),
                    new com.hypixel.hytale.server.core.universe.world.WorldConfig());
        }

        @Override
        public Ref<EntityStore> getEntityRef(UUID riderUuid) {
            requestedUuid = riderUuid;
            return result;
        }
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((Unsafe) field.get(null)).allocateInstance(type));
    }
}
