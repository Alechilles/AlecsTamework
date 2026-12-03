package com.alechilles.alecstamework.npc.movement;

import com.alechilles.alecstamework.Tamework;
import com.hypixel.hytale.builtin.mounts.NPCMountComponent;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.GameMode;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementConfig;
import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementManager;
import com.hypixel.hytale.server.core.modules.physics.component.PhysicsValues;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.util.expression.StdScope;
import com.alechilles.alecstamework.npc.params.StdScopeLookupCache;
import java.util.UUID;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Applies a native mount's copied rider profile with its exact clamped companion speed multiplier.
 */
public final class NativeMountMovementSettingsService {
    public static final String DEFAULT_MOUNT_MOVEMENT_CONFIG_ID = "Mount";
    private static final String MOUNT_MOVEMENT_CONFIG_PARAM = "MountMovementConfig";
    private static final NativeMountMovementProfileMemory LIVE_PROFILE_MEMORY =
            new NativeMountMovementProfileMemory();
    private final StdScopeLookupCache scopeLookupCache = new StdScopeLookupCache();

    /**
     * Records the profile resolved from the live role before native mounting replaces that role with Empty_Role.
     */
    public void rememberLiveRoleProfile(@Nullable String sourceRoleId, @Nullable StdScope[] sourceRoleScopes) {
        LIVE_PROFILE_MEMORY.remember(sourceRoleId, resolveMovementConfigIdFromScope(sourceRoleScopes));
    }

    /** Resolves the source movement profile retained for a currently native-mounted role. */
    @Nullable
    public String resolveMountedMovementConfigId(@Nullable String sourceRoleId,
                                                 @Nullable StdScope[] sourceRoleScopes) {
        if (sourceRoleId == null || sourceRoleId.isBlank()) {
            return null;
        }
        return resolveMovementConfigId(sourceRoleId, sourceRoleScopes);
    }

    /** Applies the selected source-role movement profile to the active rider without mutating its asset. */
    public boolean applyScaledSettings(@Nullable String sourceRoleId,
                                       @Nullable StdScope[] sourceRoleScopes,
                                       @Nullable Ref<EntityStore> riderRef,
                                       @Nullable PlayerRef riderPlayerRef,
                                       @Nullable Player rider,
                                       @Nullable Store<EntityStore> store,
                                       double quantizedMultiplier) {
        if (sourceRoleId == null || sourceRoleId.isBlank() || riderRef == null || !riderRef.isValid()
                || riderPlayerRef == null || rider == null || store == null) {
            return false;
        }
        PhysicsValues physics = store.getComponent(riderRef, PhysicsValues.getComponentType());
        MovementManager manager = store.getComponent(riderRef, MovementManager.getComponentType());
        String movementConfigId = resolveMovementConfigId(sourceRoleId, sourceRoleScopes);
        MovementConfig profile = MovementConfig.getAssetMap().getAsset(movementConfigId);
        if (physics == null || manager == null || profile == null) {
            return false;
        }
        MovementConfig settings = copyWithScaledBaseSpeed(profile, quantizedMultiplier);
        if (!setDefaultProfile(manager, settings, physics, rider.getGameMode())) {
            return false;
        }
        manager.applyDefaultSettings();
        manager.update(riderPlayerRef.getPacketHandler());
        logAppliedSettings(
                sourceRoleId, movementConfigId, profile.getBaseSpeed(), settings.getBaseSpeed());
        return true;
    }

    /**
     * Sets the default movement profile of a player. Returns false, without throwing, when an
     * input is missing or the engine rejects the profile, so mount and glide flows treat it as
     * not applied.
     */
    public static boolean setDefaultProfile(@Nullable MovementManager manager,
                                            @Nullable MovementConfig profile,
                                            @Nullable PhysicsValues physics,
                                            @Nullable GameMode gameMode) {
        if (manager == null || profile == null || physics == null || gameMode == null) {
            return false;
        }
        try {
            manager.setDefaultSettings(profile, physics, gameMode);
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    /** Returns the active role ID, retaining the pre-Empty_Role role while natively mounted. */
    @Nullable
    public static String resolveManagedRoleId(@Nullable Ref<EntityStore> npcRef,
                                              @Nullable Store<EntityStore> store) {
        if (npcRef == null || !npcRef.isValid() || store == null) {
            return null;
        }
        NPCMountComponent mount = store.getComponent(npcRef, NPCMountComponent.getComponentType());
        if (mount != null) {
            String originalRoleId = new NativeMountedRoleLookup(NPCPlugin.get()).resolve(mount);
            return resolveManagedRoleId(true, originalRoleId, null);
        }
        NPCComponent npc = store.getComponent(npcRef, NPCComponent.getComponentType());
        return resolveManagedRoleId(false, null, npc == null ? null : npc.getRoleName());
    }

    /** Resolves the mounted rider through the mount's stable player reference in the active entity store. */
    @Nullable
    public static Ref<EntityStore> resolveMountedRiderRef(@Nullable NPCMountComponent mount,
                                                           @Nullable Store<EntityStore> store) {
        PlayerRef owner = mount == null ? null : mount.getOwnerPlayerRef();
        UUID ownerUuid = owner == null ? null : owner.getUuid();
        World world = store == null || store.getExternalData() == null
                ? null : store.getExternalData().getWorld();
        return new ActiveWorldRiderLookup(world, store).resolve(ownerUuid);
    }

    /** Resolves the original mounted role's configured parameter scope for a later rider refresh. */
    @Nullable
    public static StdScope[] resolveMountedSourceRoleScopes(@Nullable NPCMountComponent mount) {
        return new NativeMountMovementScopeResolver().resolve(mount);
    }

    @Nullable
    static String resolveManagedRoleId(boolean nativeMountPresent,
                                       @Nullable String originalMountedRoleId,
                                       @Nullable String currentRoleId) {
        if (nativeMountPresent) {
            return originalMountedRoleId == null || originalMountedRoleId.isBlank() ? null : originalMountedRoleId;
        }
        return currentRoleId == null || currentRoleId.isBlank() ? null : currentRoleId;
    }

    static MovementConfig copyWithScaledBaseSpeed(@Nullable MovementConfig source, double multiplier) {
        double effectiveMultiplier = Double.isFinite(multiplier) && multiplier > 0.0 ? multiplier : 1.0;
        return source == null
                ? new ScaledMovementConfig()
                : new ScaledMovementConfig(source, effectiveMultiplier);
    }

    private String resolveMovementConfigId(@Nullable String sourceRoleId, @Nullable StdScope[] sourceRoleScopes) {
        return LIVE_PROFILE_MEMORY.resolve(sourceRoleId, resolveMovementConfigIdFromScope(sourceRoleScopes));
    }

    private String resolveMovementConfigIdFromScope(@Nullable StdScope[] sourceRoleScopes) {
        if (sourceRoleScopes == null) {
            return DEFAULT_MOUNT_MOVEMENT_CONFIG_ID;
        }
        for (StdScope scope : sourceRoleScopes) {
            String configured = scopeLookupCache.getString(scope, MOUNT_MOVEMENT_CONFIG_PARAM);
            if (configured != null && !configured.isBlank()) {
                return configured.trim();
            }
        }
        return DEFAULT_MOUNT_MOVEMENT_CONFIG_ID;
    }

    private static void logAppliedSettings(String sourceRoleId,
                                           String movementConfigId,
                                           float profileBaseSpeed,
                                           float appliedBaseSpeed) {
        Tamework instance = Tamework.getInstance();
        if (instance == null || !instance.isDebugRideEnabled() || instance.getLogger() == null) {
            return;
        }
        instance.getLogger().at(Level.INFO).log(
                "TameworkMount debug: stage=native_settings sourceRole=%s movementConfig=%s "
                        + "profileBaseSpeed=%s appliedBaseSpeed=%s",
                sourceRoleId, movementConfigId, profileBaseSpeed, appliedBaseSpeed
        );
    }

    private static final class ScaledMovementConfig extends MovementConfig {
        private ScaledMovementConfig() {
            super();
        }

        private ScaledMovementConfig(@Nonnull MovementConfig source, double multiplier) {
            super(source);
            baseSpeed = (float) (baseSpeed * multiplier);
        }
    }
}
