package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.assets.MountedFlightMountingSettings;
import com.alechilles.alecstamework.config.assets.TwMountedFlightConfig;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.heightmap.HeightmapColumn;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.Role;
import java.util.UUID;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Orchestrates transactional start, rollback, and idempotent end of NPC-backed mounted flight. */
public final class MountedFlightMountLifecycleService {
    /** Blocks above a landing spot to start the ground search from. */
    private static final int STAND_SEARCH_HEADROOM = 1;
    /** Blocks below a landing spot to search for ground. */
    private static final int STAND_SEARCH_DEPTH = 64;
    private final MountedFlightMountPreflight preflight;
    private final MountedFlightNpcParkingService parking;
    private final MountedFlightActivator activator;

    public MountedFlightMountLifecycleService() {
        this(new MountedFlightMountPreflight(), new MountedFlightNpcParkingService(), new MountedFlightActivator());
    }

    MountedFlightMountLifecycleService(MountedFlightMountPreflight preflight,
                                      MountedFlightNpcParkingService parking,
                                      MountedFlightActivator activator) {
        this.preflight = preflight;
        this.parking = parking;
        this.activator = activator;
    }

    @Nonnull
    public Result start(@Nonnull Store<EntityStore> store,
                        @Nullable Ref<EntityStore> npcRef,
                        @Nullable Ref<EntityStore> playerRef,
                        @Nullable Role role,
                        @Nullable String configId) {
        MountedFlightMountPreflight.Result checked = preflight.prepare(store, npcRef, playerRef, role, configId);
        if (!checked.ok() || checked.prepared() == null || npcRef == null || playerRef == null || role == null) {
            return Result.fail("Mounted-flight mount rejected: " + checked.reason());
        }
        MountedFlightMountPreflight.Prepared prepared = checked.prepared();
        MountedFlightSourceComponent source = parking.capture(
                store, npcRef, role, prepared.playerUuid(), prepared.originalRoleIndex());
        if (source == null) {
            return Result.fail("Mounted-flight mount rejected: source_snapshot_failed");
        }
        MountedFlightMountSessionComponent session = createSession(store, npcRef, prepared);
        if (session == null) {
            return Result.fail("Mounted-flight mount rejected: session_snapshot_failed");
        }
        ComponentType<EntityStore, MountedFlightMountSessionComponent> sessionType =
                MountedFlightMountSessionComponent.getComponentType();
        ComponentType<EntityStore, MountedFlightSourceComponent> sourceType = MountedFlightSourceComponent.getComponentType();
        if (sessionType == null || sourceType == null) {
            return Result.fail("Mounted-flight mount rejected: component_type_unavailable");
        }
        // The flight system seats the rider on this NPC once the parked role lands.
        store.putComponent(playerRef, sessionType, session);
        store.putComponent(npcRef, sourceType, source);
        MountedFlightActivator.Result enabled = activator.enable(store, playerRef, prepared.config().getId());
        if (!enabled.ok()) {
            rollback(store, npcRef, playerRef, sessionType, sourceType, source, prepared.playerUuid());
            return Result.fail(enabled.message());
        }
        if (!parking.park(store, npcRef, playerRef, role, source, prepared.emptyRoleIndex())) {
            rollback(store, npcRef, playerRef, sessionType, sourceType, source, prepared.playerUuid());
            return Result.fail("Mounted-flight mount failed while parking source NPC.");
        }
        session.setPhase(MountedFlightMountPhase.ACTIVE);
        source.setPhase(MountedFlightMountPhase.ACTIVE);
        log(Level.INFO, "started", session, null);
        return Result.ok("Mounted flight mounted with config=" + safeConfigId(prepared.config()));
    }

    @Nonnull
    public Result end(@Nonnull Store<EntityStore> store,
                      @Nonnull Ref<EntityStore> playerRef,
                      @Nonnull UUID playerUuid,
                      @Nonnull EndReason reason) {
        ComponentType<EntityStore, MountedFlightMountSessionComponent> sessionType =
                MountedFlightMountSessionComponent.getComponentType();
        MountedFlightMountSessionComponent session = sessionType == null
                ? null : store.getComponent(playerRef, sessionType);
        if (session == null) {
            MountedFlightActivator.Result disabled = activator.disable(store, playerRef, playerUuid);
            return new Result(disabled.ok(), disabled.message());
        }
        if (isRestorationInProgress(session)) {
            return Result.ok("Mounted-flight mount cleanup already in progress.");
        }
        session.setPhase(MountedFlightMountPhase.RESTORING);
        releaseRider(store, playerRef, session, reason);
        MountedFlightRestorationPolicy.Position restoration = selectRestorationPosition(
                store, playerRef, session, reason);
        MountedFlightActivator.Result disabled = activator.disable(store, playerRef, playerUuid);
        restoreSourceAndPlacePlayer(store, playerRef, session, restoration, reason);
        store.tryRemoveComponent(playerRef, sessionType);
        log(reason == EndReason.NORMAL ? Level.INFO : Level.WARNING, "ended", session, reason);
        return Result.ok(disabled.message());
    }

    public boolean hasMountSession(@Nonnull Store<EntityStore> store, @Nonnull Ref<EntityStore> playerRef) {
        ComponentType<EntityStore, MountedFlightMountSessionComponent> type =
                MountedFlightMountSessionComponent.getComponentType();
        return type != null && store.getComponent(playerRef, type) != null;
    }

    /**
     * A persisted RESTORING marker belongs only to the process that started the teardown.
     * A later process must resume it so a crash cannot leave the player transformed forever.
     */
    static boolean isRestorationInProgress(@Nonnull MountedFlightMountSessionComponent session) {
        return session.getPhase() == MountedFlightMountPhase.RESTORING
                && MountedFlightRuntimeEpoch.isCurrent(session.getRuntimeEpoch());
    }

    private MountedFlightMountSessionComponent createSession(Store<EntityStore> store,
                                                            Ref<EntityStore> npcRef,
                                                            MountedFlightMountPreflight.Prepared prepared) {
        TransformComponent transform = store.getComponent(npcRef, TransformComponent.getComponentType());
        if (transform == null || transform.getPosition() == null || transform.getRotation() == null) return null;
        MountedFlightMountSessionComponent session = new MountedFlightMountSessionComponent(
                prepared.npcUuid(),
                store.getExternalData().getWorld().getName(),
                prepared.config().getId(),
                System.currentTimeMillis()
        );
        session.captureOrigin(transform.getPosition().x, transform.getPosition().y,
                transform.getPosition().z, transform.getRotation().yaw());
        session.captureLastSafeGround(transform.getPosition().x, transform.getPosition().y,
                transform.getPosition().z, transform.getRotation().yaw());
        return session;
    }

    /**
     * Takes the rider off the source NPC, removes the rider's-eye camera anchor and gives back
     * their camera. On disconnect the camera packet is skipped because the connection is
     * already closing.
     */
    private static void releaseRider(Store<EntityStore> store,
                                           Ref<EntityStore> playerRef,
                                           MountedFlightMountSessionComponent session,
                                           EndReason reason) {
        Ref<EntityStore> npcRef = null;
        try {
            npcRef = resolve(store, session.getSourceNpcUuid());
            MountedFlightRider.dismount(store, playerRef, npcRef);
        } catch (RuntimeException exception) {
            log(Level.WARNING, "dismount_failed", session, reason);
        }
        try {
            MountedFlightViewAnchor.removeFrom(store, npcRef);
        } catch (RuntimeException exception) {
            // The anchor removes itself within seconds of the last flight tick.
        }
        if (reason != EndReason.DISCONNECT) {
            MountedFlightRider.resetCamera(store.getComponent(playerRef, PlayerRef.getComponentType()));
        }
    }

    private void rollback(Store<EntityStore> store,
                          Ref<EntityStore> npcRef,
                          Ref<EntityStore> playerRef,
                          ComponentType<EntityStore, MountedFlightMountSessionComponent> sessionType,
                          ComponentType<EntityStore, MountedFlightSourceComponent> sourceType,
                          MountedFlightSourceComponent source,
                          String playerUuid) {
        activator.disable(store, playerRef, UUID.fromString(playerUuid));
        parking.restore(store, npcRef, source,
                source.getOriginX(), source.getOriginY(), source.getOriginZ(), source.getOriginYaw());
        store.tryRemoveComponent(npcRef, sourceType);
        store.tryRemoveComponent(playerRef, sessionType);
    }

    private void restoreSourceAndPlacePlayer(Store<EntityStore> store,
                                             Ref<EntityStore> playerRef,
                                             MountedFlightMountSessionComponent session,
                                             MountedFlightRestorationPolicy.Position restoration,
                                             EndReason reason) {
        Ref<EntityStore> sourceRef = resolve(store, session.getSourceNpcUuid());
        TwMountedFlightConfig config = TwMountedFlightConfig.resolve(session.getConfigId());
        MountedFlightMountingSettings settings = config == null
                ? new MountedFlightMountingSettings()
                : config.getMounting();
        if (sourceRef != null && sourceRef.isValid()) {
            ComponentType<EntityStore, MountedFlightSourceComponent> sourceType =
                    MountedFlightSourceComponent.getComponentType();
            MountedFlightSourceComponent source = sourceType == null ? null : store.getComponent(sourceRef, sourceType);
            if (source != null) {
                source.setPhase(MountedFlightMountPhase.RESTORING);
                parking.restore(store, sourceRef, source,
                        restoration.x(), restoration.y(), restoration.z(), restoration.yaw());
                store.tryRemoveComponent(sourceRef, sourceType);
            }
        }
        MountedFlightRestorationPolicy.Position playerPosition =
                MountedFlightRestorationPolicy.selectPlayerPosition(restoration, settings, reason);
        placePlayer(store, playerRef, onStandableGround(store, playerPosition));
    }

    /**
     * Drops a rider's landing spot onto the first ground at or below it, searching from a
     * little above so a spot inside a slope still finds its surface. Keeps the spot when no loaded
     * ground is found.
     */
    private static MountedFlightRestorationPolicy.Position onStandableGround(
            Store<EntityStore> store,
            MountedFlightRestorationPolicy.Position position) {
        World world = store.getExternalData() == null ? null : store.getExternalData().getWorld();
        if (world == null || !Double.isFinite(position.x()) || !Double.isFinite(position.y())
                || !Double.isFinite(position.z())) {
            return position;
        }
        int bx = (int) Math.floor(position.x());
        int by = Math.min(ChunkUtil.HEIGHT_MINUS_1, (int) Math.floor(position.y()) + STAND_SEARCH_HEADROOM);
        int bz = (int) Math.floor(position.z());
        ChunkStore chunkStore = world.getChunkStore();
        Ref<ChunkStore> chunkRef = chunkStore.getChunkReference(ChunkUtil.indexChunkFromBlock(bx, bz));
        HeightmapColumn column = chunkRef == null || !chunkRef.isValid()
                ? null : chunkStore.getStore().getComponent(chunkRef, HeightmapColumn.getComponentType());
        if (column == null) {
            return position;
        }
        int floor = column.getFloor(chunkStore, ChunkUtil.localCoordinate(bx), by,
                ChunkUtil.localCoordinate(bz), STAND_SEARCH_DEPTH);
        if (floor == HeightmapColumn.NO_HEIGHT) {
            return position;
        }
        return new MountedFlightRestorationPolicy.Position(position.x(), floor + 1.0, position.z(), position.yaw());
    }

    private MountedFlightRestorationPolicy.Position selectRestorationPosition(
            Store<EntityStore> store,
            Ref<EntityStore> playerRef,
            MountedFlightMountSessionComponent session,
            EndReason reason
    ) {
        TwMountedFlightConfig config = TwMountedFlightConfig.resolve(session.getConfigId());
        MountedFlightMountingSettings settings = config == null
                ? new MountedFlightMountingSettings()
                : config.getMounting();
        Ref<EntityStore> sourceRef = resolve(store, session.getSourceNpcUuid());
        ComponentType<EntityStore, MountedFlightSourceComponent> sourceType =
                MountedFlightSourceComponent.getComponentType();
        MountedFlightSourceComponent source = sourceRef == null || !sourceRef.isValid() || sourceType == null
                ? null : store.getComponent(sourceRef, sourceType);
        TransformComponent npcTransform = source == null
                ? null : store.getComponent(sourceRef, TransformComponent.getComponentType());
        Boolean grounded = source == null || !source.getFlightBody().initialized
                ? null : source.getFlightBody().onGround;
        return MountedFlightRestorationPolicy.select(
                session, settings, reason, currentPosition(npcTransform), grounded);
    }

    @Nullable
    private static MountedFlightRestorationPolicy.Position currentPosition(@Nullable TransformComponent transform) {
        if (transform == null || transform.getPosition() == null || transform.getRotation() == null) {
            return null;
        }
        return new MountedFlightRestorationPolicy.Position(
                transform.getPosition().x,
                transform.getPosition().y,
                transform.getPosition().z,
                transform.getRotation().yaw()
        );
    }

    private static void placePlayer(Store<EntityStore> store,
                                    Ref<EntityStore> playerRef,
                                    MountedFlightRestorationPolicy.Position position) {
        Player player = store.getComponent(playerRef, Player.getComponentType());
        if (player == null) return;
        player.moveTo(
                playerRef,
                position.x(), position.y(), position.z(),
                store
        );
    }

    @Nullable
    private static Ref<EntityStore> resolve(Store<EntityStore> store, String uuid) {
        if (uuid == null || uuid.isBlank()) return null;
        try {
            return store.getExternalData().getWorld().getEntityRef(UUID.fromString(uuid));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static void log(Level level,
                            String action,
                            MountedFlightMountSessionComponent session,
                            @Nullable EndReason reason) {
        Tamework plugin = Tamework.getInstance();
        if (plugin == null || plugin.getLogger() == null) return;
        plugin.getLogger().at(level).log(
                "TameworkMountedFlight mount %s: playerSource=%s config=%s phase=%s reason=%s",
                action,
                session.getSourceNpcUuid(),
                session.getConfigId(),
                session.getPhaseName(),
                reason == null ? "<none>" : reason
        );
    }

    private static String safeConfigId(TwMountedFlightConfig config) {
        return config.getId() == null || config.getId().isBlank() ? "<default>" : config.getId();
    }

    public enum EndReason {
        NORMAL,
        COMMAND,
        PLAYER_DEAD,
        SOURCE_MISSING,
        CONFIG_UNAVAILABLE,
        WORLD_TRANSFER,
        DISCONNECT,
        SERVER_RESTART,
        ORPHAN_RECOVERY
    }

    public record Result(boolean ok, @Nonnull String message) {
        static Result ok(String message) { return new Result(true, message); }
        static Result fail(String message) { return new Result(false, message); }
    }
}
