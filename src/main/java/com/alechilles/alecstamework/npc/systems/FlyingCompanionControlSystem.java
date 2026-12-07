package com.alechilles.alecstamework.npc.systems;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.compat.HytaleBlockStateAccess;
import com.alechilles.alecstamework.npc.components.TameworkFlyingCompanionComponent;
import com.alechilles.alecstamework.npc.compat.NpcSupportAccess;
import com.alechilles.alecstamework.util.StoreScopedState;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.math.util.ChunkUtil;
import org.joml.Vector3d;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.modules.collision.WorldUtil;
import com.hypixel.hytale.server.core.modules.splitvelocity.VelocityConfig;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.WorldChunk;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.movement.NavState;
import com.hypixel.hytale.server.npc.movement.controllers.MotionController;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.role.support.StateSupport;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Provides Java-side settle assistance for flying companions and similar flyers that need help settling on the ground.
 */
public final class FlyingCompanionControlSystem extends TickingSystem<EntityStore> {
    private static final long SWEEP_INTERVAL_MS = 50L;
    private static final int SAFE_VERTICAL_SCAN_STEPS = 8;
    private static final int SAFE_HORIZONTAL_SCAN_RADIUS = 2;
    private static final double SAFE_STAND_HEIGHT_OFFSET = 0.05;
    private static final double MIN_GROUNDED_HEIGHT_TOLERANCE = 0.35;
    private static final double LANDING_HORIZONTAL_HANDOFF_DISTANCE = 0.9;
    private static final double LANDING_APPROACH_HEIGHT = 4.0;
    private static final double LANDING_HORIZONTAL_GAIN = 2.0;
    private static final double LANDING_HORIZONTAL_MAX_SPEED = 0.28;
    private static final double LANDING_VERTICAL_MIN_SPEED = 0.035;
    private static final double LANDING_VERTICAL_EASE_DISTANCE = 1.0;

    private final StoreScopedState<FlyingTickState> statesByStore = new StoreScopedState<>(FlyingTickState::new);

    @Override
    public void tick(float dt, int systemIndex, @Nonnull Store<EntityStore> store) {
        FlyingTickState tickState = statesByStore.get(store);
        long nowMs = System.currentTimeMillis();
        if (nowMs < tickState.nextSweepAtMs) {
            return;
        }
        tickState.nextSweepAtMs = nowMs + SWEEP_INTERVAL_MS;

        ComponentType<EntityStore, NPCComponent> npcType = NPCComponent.getComponentType();
        ComponentType<EntityStore, TransformComponent> transformType = TransformComponent.getComponentType();
        ComponentType<EntityStore, TameworkFlyingCompanionComponent> flyingType =
                TameworkFlyingCompanionComponent.getComponentType();
        if (npcType == null || transformType == null || flyingType == null) {
            return;
        }

        List<Ref<EntityStore>> refs = tickState.candidates;
        refs.clear();
        store.forEachChunk(
                Query.and(npcType, transformType, flyingType),
                (ArchetypeChunk<EntityStore> chunk, CommandBuffer<EntityStore> commandBuffer) -> {
                    int size = chunk.size();
                    for (int i = 0; i < size; i++) {
                        Ref<EntityStore> ref = chunk.getReferenceTo(i);
                        if (ref == null || !ref.isValid()) {
                            continue;
                        }
                        refs.add(ref);
                    }
                }
        );

        for (Ref<EntityStore> ref : refs) {
            if (ref == null || !ref.isValid()) {
                continue;
            }
            tickCompanion(ref, store, tickState, npcType, transformType, flyingType);
        }
    }

    private void tickCompanion(@Nonnull Ref<EntityStore> ref,
                               @Nonnull Store<EntityStore> store,
                               @Nonnull FlyingTickState tickState,
                               @Nonnull ComponentType<EntityStore, NPCComponent> npcType,
                               @Nonnull ComponentType<EntityStore, TransformComponent> transformType,
                               @Nonnull ComponentType<EntityStore, TameworkFlyingCompanionComponent> flyingType) {
        NPCComponent npc = safeGetComponent(store, ref, npcType);
        TransformComponent transform = safeGetComponent(store, ref, transformType);
        TameworkFlyingCompanionComponent component = safeGetComponent(store, ref, flyingType);
        if (npc == null || transform == null || component == null) {
            return;
        }

        if (component.isSettledMode()) {
            tickState.landingTargets.remove(ref);
            return;
        }

        if (!component.isHoldMode()) {
            tickState.landingTargets.remove(ref);
            tickState.debugSignatures.remove(ref);
            if (!TameworkFlyingCompanionComponent.PHASE_FOLLOWING.equals(component.getPhase())
                    || component.getStableTickCount() != 0
                    || component.getNextCommandAtMs() != 0L) {
                component.enterFollowingPhase();
            }
            return;
        }

        Vector3d currentPosition = transform.getPosition();
        double currentY = currentPosition.y;
        String currentState = resolveCurrentStateSpec(ref, store, npc);
        Vector3d standPosition = resolveLandingTarget(ref, store, tickState, npc, component, currentPosition);
        double horizontalDistanceToStand = standPosition == null
                ? Double.MAX_VALUE
                : horizontalDistance(currentPosition, standPosition);
        boolean horizontallyReadyToLand = standPosition != null
                && horizontalDistanceToStand <= LANDING_HORIZONTAL_HANDOFF_DISTANCE;
        boolean groundedByController = isGroundedByController(npc.getRole());
        logDebugSignature(ref, store, tickState, npc, component, currentState, currentY, standPosition, groundedByController);
        double groundedHeightTolerance = Math.max(
                MIN_GROUNDED_HEIGHT_TOLERANCE,
                component.getVerticalMovementEpsilon() * 4.0
        );

        if (groundedByController && matchesState(currentState, component.getGroundedState())) {
            if (!component.isGroundedPhase()) {
                component.enterGroundedPhase(currentY);
            }
            stopMotion(npc);
            if (!component.isSettledMode()) {
                component.setMode(TameworkFlyingCompanionComponent.MODE_SETTLED);
            }
            tickState.landingTargets.remove(ref);
            component.setLastObservedY(currentY);
            return;
        }

        if (!TameworkFlyingCompanionComponent.PHASE_LANDING.equals(component.getPhase())) {
            component.enterLandingPhase(currentY);
        }
        component.setLastObservedY(currentY);

        if (standPosition != null
                && horizontallyReadyToLand
                && Math.abs(currentY - standPosition.y) <= groundedHeightTolerance) {
            if (groundedByController) {
                if (!component.isGroundedPhase()) {
                    logDebugEvent(ref, store, npc, "finalizeGroundedWithoutPrepare targetY=" + formatDouble(standPosition.y));
                    component.enterGroundedPhase(currentY);
                }
                if (!component.isSettledMode()) {
                    component.setMode(TameworkFlyingCompanionComponent.MODE_SETTLED);
                }
                stopMotion(npc);
                if (!matchesState(currentState, component.getGroundedState())) {
                    logDebugEvent(ref, store, npc, "reapplyGroundedState state=" + safeValue(component.getGroundedState()));
                    applyState(npc.getRole(), ref, store, component.getGroundedState());
                }
                tickState.landingTargets.remove(ref);
                component.setLastObservedY(currentY);
                return;
            }
            if (component.isGroundedPhase()) {
                if (!matchesState(currentState, component.getGroundedState())) {
                    logDebugEvent(ref, store, npc, "reapplyGroundedState state=" + safeValue(component.getGroundedState()));
                    applyState(npc.getRole(), ref, store, component.getGroundedState());
                }
                tickState.landingTargets.remove(ref);
                component.setLastObservedY(currentY);
                return;
            }
            prepareGroundedHandoff(ref, store, npc, standPosition);
            if (isGroundedByController(npc.getRole())) {
                finalizeGroundedHandoff(ref, store, tickState, npc, component, standPosition);
            }
            return;
        }

        long nowMs = System.currentTimeMillis();
        if (nowMs < component.getNextCommandAtMs()) {
            return;
        }

        if (standPosition != null) {
            applySmoothLandingMotion(ref, store, npc, component, currentPosition, standPosition);
        } else {
            stopMotion(npc);
        }
        component.setNextCommandAtMs(nowMs + component.getReissueDelayMs());
        if (!matchesState(currentState, component.getLandingState())) {
            applyState(npc.getRole(), ref, store, component.getLandingState());
        }
    }

    private void applyState(Role role,
                            Ref<EntityStore> npcRef,
                            Store<EntityStore> store,
                            String stateSpec) {
        StateSupport support = NpcSupportAccess.state(role, npcRef, store);
        if (role == null || support == null || stateSpec == null || stateSpec.isBlank()) {
            return;
        }
        String state = stateSpec;
        String subState = null;
        if (state.contains(".")) {
            String[] parts = state.split("\\.", 2);
            state = parts[0];
            subState = parts[1];
        }
        if (support.getStateHelper() != null) {
            int stateIndex = support.getStateHelper().getStateIndex(state);
            if (stateIndex == StateSupport.NO_STATE) {
                return;
            }
            String resolvedSubState = subState;
            if (resolvedSubState == null || resolvedSubState.isBlank()) {
                String defaultSubState = support.getStateHelper().getDefaultSubState();
                resolvedSubState = defaultSubState == null ? "" : defaultSubState;
            }
            support.setState(npcRef, state, resolvedSubState, store);
            return;
        }
        support.setState(npcRef, state, subState == null ? "" : subState, store);
    }

    private void prepareGroundedHandoff(@Nonnull Ref<EntityStore> ref,
                                        @Nonnull Store<EntityStore> store,
                                        @Nonnull NPCComponent npc,
                                        @Nonnull Vector3d standPosition) {
        logDebugEvent(ref, store, npc, "prepareGroundedHandoff targetY=" + formatDouble(standPosition.y));
        Role role = npc.getRole();
        if (role != null) {
            role.setActiveMotionController(ref, npc, "Walk", store);
        }
        stopMotion(npc);
        npc.moveTo(ref, standPosition.x, standPosition.y, standPosition.z, store);
    }

    private void finalizeGroundedHandoff(@Nonnull Ref<EntityStore> ref,
                                         @Nonnull Store<EntityStore> store,
                                         @Nonnull FlyingTickState tickState,
                                         @Nonnull NPCComponent npc,
                                         @Nonnull TameworkFlyingCompanionComponent component,
                                         @Nonnull Vector3d standPosition) {
        logDebugEvent(ref, store, npc, "finalizeGroundedHandoff targetY=" + formatDouble(standPosition.y));
        Role role = npc.getRole();
        tickState.landingTargets.remove(ref);
        component.enterGroundedPhase(standPosition.y);
        component.setMode(TameworkFlyingCompanionComponent.MODE_SETTLED);
        stopMotion(npc);
        applyState(role, ref, store, component.getGroundedState());
    }

    private void applySmoothLandingMotion(@Nonnull Ref<EntityStore> ref,
                                          @Nonnull Store<EntityStore> store,
                                          @Nonnull NPCComponent npc,
                                          @Nonnull TameworkFlyingCompanionComponent component,
                                          @Nonnull Vector3d currentPosition,
                                          @Nonnull Vector3d standPosition) {
        Role role = npc.getRole();
        if (role == null) {
            return;
        }
        logDebugEvent(ref, store, npc, "applySmoothLandingMotion targetY=" + formatDouble(standPosition.y));
        MotionController controller = role.getActiveMotionController();
        if (controller != null) {
            controller.setNavState(NavState.AT_GOAL, 0.0, 0.0);
        }

        double horizontalDx = standPosition.x - currentPosition.x;
        double horizontalDz = standPosition.z - currentPosition.z;
        double horizontalDistance = Math.sqrt(horizontalDx * horizontalDx + horizontalDz * horizontalDz);
        if (controller != null && controller.onGround() && horizontalDistance > LANDING_HORIZONTAL_HANDOFF_DISTANCE) {
            role.setActiveMotionController(ref, npc, "Fly", store);
        }
        double horizontalSpeed = Math.min(LANDING_HORIZONTAL_MAX_SPEED, horizontalDistance * LANDING_HORIZONTAL_GAIN);
        double velocityX = 0.0;
        double velocityZ = 0.0;
        if (horizontalDistance > 1.0e-4 && horizontalSpeed > 0.0) {
            velocityX = horizontalDx / horizontalDistance * horizontalSpeed;
            velocityZ = horizontalDz / horizontalDistance * horizontalSpeed;
        }

        double configuredVerticalSpeed = Math.max(LANDING_VERTICAL_MIN_SPEED, component.getDescendStep());
        double velocityY;
        if (horizontalDistance > LANDING_HORIZONTAL_HANDOFF_DISTANCE) {
            double approachY = standPosition.y + LANDING_APPROACH_HEIGHT;
            double verticalDelta = approachY - currentPosition.y;
            if (Math.abs(verticalDelta) <= component.getVerticalMovementEpsilon()) {
                velocityY = 0.0;
            } else {
                double approachSpeed = Math.min(
                        configuredVerticalSpeed,
                        Math.max(LANDING_VERTICAL_MIN_SPEED, Math.abs(verticalDelta) / LANDING_APPROACH_HEIGHT * configuredVerticalSpeed)
                );
                velocityY = Math.copySign(approachSpeed, verticalDelta);
            }
        } else {
            double verticalDistance = Math.max(0.0, currentPosition.y - standPosition.y);
            double easedVerticalSpeed = Math.min(
                    configuredVerticalSpeed,
                    Math.max(LANDING_VERTICAL_MIN_SPEED, verticalDistance / LANDING_VERTICAL_EASE_DISTANCE * configuredVerticalSpeed)
            );
            velocityY = -easedVerticalSpeed;
        }

        role.setVelocity(new Vector3d(velocityX, velocityY, velocityZ), (VelocityConfig) null, true);
    }

    private void stopMotion(@Nonnull NPCComponent npc) {
        Role role = npc.getRole();
        if (role == null) {
            return;
        }
        role.setVelocity(new Vector3d(0.0, 0.0, 0.0), (VelocityConfig) null, true);
    }

    @Nullable
    private Vector3d resolveLandingTarget(@Nonnull Ref<EntityStore> ref,
                                          @Nonnull Store<EntityStore> store,
                                          @Nonnull FlyingTickState tickState,
                                          @Nonnull NPCComponent npc,
                                          @Nonnull TameworkFlyingCompanionComponent component,
                                          @Nonnull Vector3d currentPosition) {
        Vector3d configuredOrigin = resolveConfiguredLandingOrigin(ref, store, npc, component);
        if (configuredOrigin != null) {
            Vector3d configuredTarget = resolveNearestSafeStandPosition(store, configuredOrigin);
            if (configuredTarget != null) {
                return configuredTarget;
            }
        }
        if (component.hasLandingTargetPosition() || component.hasLandingTargetSlot()) {
            return null;
        }

        Vector3d existing = tickState.landingTargets.get(ref);
        if (existing != null) {
            return existing;
        }
        Vector3d resolved = resolveNearestSafeStandPosition(store, currentPosition);
        if (resolved != null) {
            tickState.landingTargets.put(ref, resolved);
        }
        return resolved;
    }

    @Nullable
    private Vector3d resolveConfiguredLandingOrigin(@Nonnull Ref<EntityStore> npcRef,
                                                    @Nonnull Store<EntityStore> store,
                                                    @Nonnull NPCComponent npc,
                                                    @Nonnull TameworkFlyingCompanionComponent component) {
        Vector3d fixedPosition = component.getLandingTargetPosition();
        if (fixedPosition != null) {
            return fixedPosition;
        }
        if (!component.hasLandingTargetSlot()) {
            return null;
        }
        Role role = npc.getRole();
        if (role == null) {
            return null;
        }
        com.hypixel.hytale.server.npc.role.support.MarkedEntitySupport markedEntitySupport =
                NpcSupportAccess.markedEntity(role, npcRef, store);
        if (markedEntitySupport == null) {
            return null;
        }
        // The index is saved with the component but belongs to the role that set it; a role with
        // fewer slots (role swap, edited asset) would throw past the engine's unchecked lookup.
        long slotIndex = component.getLandingTargetSlotIndex();
        if (slotIndex < 0 || slotIndex >= markedEntitySupport.getEntityTargets().length) {
            return null;
        }
        Ref<EntityStore> targetRef = markedEntitySupport.getMarkedEntityRef((int) slotIndex);
        if (targetRef == null || !targetRef.isValid()) {
            return null;
        }
        TransformComponent targetTransform = store.getComponent(targetRef, TransformComponent.getComponentType());
        return targetTransform != null ? targetTransform.getPosition() : null;
    }

    private String resolveCurrentStateSpec(@Nonnull Ref<EntityStore> npcRef,
                                           @Nonnull Store<EntityStore> store,
                                           NPCComponent npc) {
        if (npc == null || npc.getRole() == null) {
            return null;
        }
        StateSupport support = NpcSupportAccess.state(npc.getRole(), npcRef, store);
        if (support == null) {
            return null;
        }
        String stateName = support.getStateName();
        if (stateName == null || stateName.isBlank()) {
            return null;
        }
        if (support.getStateHelper() == null) {
            return stateName;
        }
        int currentState = support.getStateIndex();
        int currentSubState = support.getSubStateIndex();
        String subStateName = support.getStateHelper().getSubStateName(currentState, currentSubState);
        if (subStateName == null || subStateName.isBlank() || "Default".equalsIgnoreCase(subStateName)) {
            return stateName;
        }
        return stateName + "." + subStateName;
    }

    private boolean matchesState(String currentState, String expectedState) {
        if (currentState == null || expectedState == null || expectedState.isBlank()) {
            return false;
        }
        if (currentState.equalsIgnoreCase(expectedState)) {
            return true;
        }
        int currentDot = currentState.indexOf('.');
        if (currentDot >= 0 && expectedState.equalsIgnoreCase(currentState.substring(0, currentDot))) {
            return true;
        }
        int expectedDot = expectedState.indexOf('.');
        if (expectedDot >= 0 && currentState.equalsIgnoreCase(expectedState.substring(0, expectedDot))) {
            return true;
        }
        return false;
    }

    private boolean isGroundedByController(@Nullable Role role) {
        if (role == null) {
            return false;
        }
        MotionController controller = role.getActiveMotionController();
        if (controller == null) {
            return false;
        }
        return controller.onGround();
    }

    private void logDebugSignature(@Nonnull Ref<EntityStore> ref,
                                   @Nonnull Store<EntityStore> store,
                                   @Nonnull FlyingTickState tickState,
                                   @Nonnull NPCComponent npc,
                                   @Nonnull TameworkFlyingCompanionComponent component,
                                   @Nullable String currentState,
                                   double currentY,
                                   @Nullable Vector3d standPosition,
                                   boolean groundedByController) {
        if (!shouldLogDebug(npc)) {
            return;
        }
        String controllerType = resolveControllerType(npc.getRole());
        String signature = String.format(
                "mode=%s phase=%s state=%s controller=%s grounded=%s y=%s standY=%s",
                safeValue(component.getMode()),
                safeValue(component.getPhase()),
                safeValue(currentState),
                safeValue(controllerType),
                groundedByController,
                formatDouble(currentY),
                standPosition == null ? "<none>" : formatDouble(standPosition.y)
        );
        String previous = tickState.debugSignatures.get(ref);
        if (signature.equals(previous)) {
            return;
        }
        tickState.debugSignatures.put(ref, signature);
        logDebugEvent(ref, store, npc, signature);
    }

    private void logDebugEvent(@Nonnull Ref<EntityStore> ref,
                               @Nonnull Store<EntityStore> store,
                               @Nonnull NPCComponent npc,
                               @Nonnull String message) {
        Tamework plugin = Tamework.getInstance();
        if (plugin == null || plugin.getLogger() == null || !plugin.isDebugFlyingCompanionEnabled()) {
            return;
        }
        String roleName = npc.getRoleName() == null || npc.getRoleName().isBlank() ? "<unknown>" : npc.getRoleName();
        String uuid = resolveUuid(store, ref);
        plugin.getLogger().at(Level.INFO).log(
                "[FlyingCompanionDebug] role=" + roleName + " uuid=" + uuid + " " + message
        );
    }

    private boolean shouldLogDebug(@Nonnull NPCComponent npc) {
        Tamework plugin = Tamework.getInstance();
        if (plugin == null || !plugin.isDebugFlyingCompanionEnabled()) {
            return false;
        }
        String roleName = npc.getRoleName();
        return roleName != null && roleName.toLowerCase().contains("wyvern");
    }

    @Nullable
    private String resolveControllerType(@Nullable Role role) {
        if (role == null) {
            return null;
        }
        MotionController controller = role.getActiveMotionController();
        return controller == null ? null : controller.getType();
    }

    @Nonnull
    private String resolveUuid(@Nonnull Store<EntityStore> store, @Nonnull Ref<EntityStore> ref) {
        ComponentType<EntityStore, UUIDComponent> uuidType = UUIDComponent.getComponentType();
        if (uuidType == null) {
            return "<no-uuid-type>";
        }
        UUIDComponent component = store.getComponent(ref, uuidType);
        if (component == null || component.getUuid() == null) {
            return "<no-uuid>";
        }
        return component.getUuid().toString();
    }

    @Nonnull
    private String safeValue(@Nullable String value) {
        return value == null || value.isBlank() ? "<none>" : value;
    }

    @Nonnull
    private String formatDouble(double value) {
        return String.format("%.3f", value);
    }

    @Nullable
    private Vector3d resolveNearestSafeStandPosition(@Nonnull Store<EntityStore> store, @Nonnull Vector3d origin) {
        World world = store.getExternalData() != null ? store.getExternalData().getWorld() : null;
        if (world == null || world.getChunkStore() == null) {
            return null;
        }
        ChunkStore chunkStore = world.getChunkStore();
        Store<ChunkStore> chunkStoreStore = chunkStore != null ? chunkStore.getStore() : null;
        if (chunkStoreStore == null) {
            return null;
        }

        int originBlockX = (int) Math.floor(origin.x);
        int originBlockY = (int) Math.floor(origin.y);
        int originBlockZ = (int) Math.floor(origin.z);
        Vector3d best = null;
        double bestDistanceSquared = Double.MAX_VALUE;
        Map<Long, WorldChunk> chunkCache = new HashMap<>();

        for (int dx = -SAFE_HORIZONTAL_SCAN_RADIUS; dx <= SAFE_HORIZONTAL_SCAN_RADIUS; dx++) {
            for (int dz = -SAFE_HORIZONTAL_SCAN_RADIUS; dz <= SAFE_HORIZONTAL_SCAN_RADIUS; dz++) {
                int blockX = originBlockX + dx;
                int blockZ = originBlockZ + dz;
                for (int step = 0; step <= SAFE_VERTICAL_SCAN_STEPS; step++) {
                    int upY = originBlockY + step;
                    if (canStandAt(chunkStore, chunkStoreStore, blockX, upY, blockZ, chunkCache)) {
                        Vector3d candidate = toStandPosition(blockX, upY, blockZ);
                        double distanceSquared = distanceSquared(candidate, origin);
                        if (distanceSquared < bestDistanceSquared) {
                            best = candidate;
                            bestDistanceSquared = distanceSquared;
                        }
                        break;
                    }
                    if (step == 0) {
                        continue;
                    }
                    int downY = originBlockY - step;
                    if (canStandAt(chunkStore, chunkStoreStore, blockX, downY, blockZ, chunkCache)) {
                        Vector3d candidate = toStandPosition(blockX, downY, blockZ);
                        double distanceSquared = distanceSquared(candidate, origin);
                        if (distanceSquared < bestDistanceSquared) {
                            best = candidate;
                            bestDistanceSquared = distanceSquared;
                        }
                        break;
                    }
                }
            }
        }

        return best;
    }

    private boolean canStandAt(@Nonnull ChunkStore chunkStore,
                               @Nonnull Store<ChunkStore> chunkStoreStore,
                               int blockX,
                               int blockY,
                               int blockZ,
                               @Nonnull Map<Long, WorldChunk> chunkCache) {
        WorldChunk feetChunk = resolveWorldChunk(chunkStore, chunkStoreStore, blockX, blockZ, chunkCache);
        WorldChunk headChunk = resolveWorldChunk(chunkStore, chunkStoreStore, blockX, blockZ, chunkCache);
        WorldChunk groundChunk = resolveWorldChunk(chunkStore, chunkStoreStore, blockX, blockZ, chunkCache);
        if (feetChunk == null || headChunk == null || groundChunk == null) {
            return false;
        }
        int feetFluid = HytaleBlockStateAccess.fluidIdAt(chunkStoreStore, feetChunk, blockX, blockY, blockZ);
        int headFluid = HytaleBlockStateAccess.fluidIdAt(chunkStoreStore, headChunk, blockX, blockY + 1, blockZ);
        int groundFluid = HytaleBlockStateAccess.fluidIdAt(chunkStoreStore, groundChunk, blockX, blockY - 1, blockZ);
        if (feetFluid != 0 || headFluid != 0) {
            return false;
        }
        int feetBlockId = HytaleBlockStateAccess.blockIdAt(chunkStoreStore, feetChunk, blockX, blockY, blockZ);
        int headBlockId = HytaleBlockStateAccess.blockIdAt(chunkStoreStore, headChunk, blockX, blockY + 1, blockZ);
        int groundBlockId = HytaleBlockStateAccess.blockIdAt(chunkStoreStore, groundChunk, blockX, blockY - 1, blockZ);
        if (isSolidBlock(feetBlockId, feetFluid) || isSolidBlock(headBlockId, headFluid)) {
            return false;
        }
        return isSolidBlock(groundBlockId, groundFluid);
    }

    @Nullable
    private WorldChunk resolveWorldChunk(@Nonnull ChunkStore chunkStore,
                                         @Nonnull Store<ChunkStore> chunkStoreStore,
                                         int blockX,
                                         int blockZ,
                                         @Nonnull Map<Long, WorldChunk> chunkCache) {
        long chunkIndex = ChunkUtil.indexChunkFromBlock(blockX, blockZ);
        if (chunkCache.containsKey(chunkIndex)) {
            return chunkCache.get(chunkIndex);
        }
        Ref<ChunkStore> chunkRef = chunkStore.getChunkReference(chunkIndex);
        if (chunkRef == null || !chunkRef.isValid()) {
            chunkCache.put(chunkIndex, null);
            return null;
        }
        WorldChunk worldChunk = chunkStoreStore.getComponent(chunkRef, WorldChunk.getComponentType());
        chunkCache.put(chunkIndex, worldChunk);
        return worldChunk;
    }

    @Nonnull
    private Vector3d toStandPosition(int blockX, int blockY, int blockZ) {
        return new Vector3d(blockX + 0.5, blockY + SAFE_STAND_HEIGHT_OFFSET, blockZ + 0.5);
    }

    private boolean isSolidBlock(int blockId, int fluidId) {
        if (blockId <= 0) {
            return false;
        }
        BlockType blockType = BlockType.getAssetMap().getAsset(blockId);
        if (blockType == null || blockType == BlockType.UNKNOWN) {
            return false;
        }
        return WorldUtil.isSolidOnlyBlock(blockType, fluidId);
    }

    private double distanceSquared(@Nonnull Vector3d a, @Nonnull Vector3d b) {
        double dx = a.x - b.x;
        double dy = a.y - b.y;
        double dz = a.z - b.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private double horizontalDistance(@Nonnull Vector3d a, @Nonnull Vector3d b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private <T extends Component<EntityStore>> T safeGetComponent(@Nonnull Store<EntityStore> store,
                                                                  @Nonnull Ref<EntityStore> reference,
                                                                  @Nonnull ComponentType<EntityStore, T> componentType) {
        try {
            return store.getComponent(reference, componentType);
        } catch (IndexOutOfBoundsException | IllegalArgumentException ex) {
            return null;
        }
    }

    private static final class FlyingTickState {
        private long nextSweepAtMs;
        private final List<Ref<EntityStore>> candidates = new ArrayList<>();
        private final Map<Ref<EntityStore>, Vector3d> landingTargets = new HashMap<>();
        private final Map<Ref<EntityStore>, String> debugSignatures = new HashMap<>();
    }
}
