package com.alechilles.alecstamework.npc.movement;

import com.alechilles.alecstamework.npc.components.TameworkRideMountComponent;
import com.hypixel.hytale.builtin.mounts.NPCMountComponent;
import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.server.core.entity.group.EntityGroup;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.physics.util.PhysicsMath;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.flock.FlockMembership;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.asset.builder.BuilderSupport;
import com.hypixel.hytale.server.npc.movement.Steering;
import com.hypixel.hytale.server.npc.movement.controllers.MotionController;
import com.hypixel.hytale.server.npc.movement.controllers.MotionControllerFly;
import com.hypixel.hytale.server.npc.movement.controllers.ProbeMoveData;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.sensorinfo.InfoProvider;
import java.util.concurrent.ThreadLocalRandom;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;

/** Target-relative orbit, approach, facing, loose waypoint, and pass-through flight steering. */
public final class BodyMotionTameworkFlyingOrbit extends TameworkBodyMotionBase {
    private static final double MIN_DIRECTION_LENGTH = 1.0E-6;
    private static final double MIN_APPROACH_SPEED_FACTOR = 0.2;
    private static final double RADIAL_CORRECTION_WEIGHT = 0.85;
    private static final double WANDER_ENVELOPE_RADIUS_MULTIPLIER = 1.75;
    private static final double WANDER_ENVELOPE_ALTITUDE_MARGIN = 8.0;
    private static final int WAYPOINT_CANDIDATE_LIMIT = 3;
    private static final double PASS_THROUGH_LANE_ANGLE = Math.toRadians(30.0);

    private final BuilderBodyMotionTameworkFlyingOrbit.Mode mode;
    private final double orbitRadius;
    private final double orbitRadiusTolerance;
    private final double orbitDurationMin;
    private final double orbitDurationMax;
    private final double approachDurationMin;
    private final double approachDurationMax;
    private final double approachStopDistance;
    private final double approachSlowDownDistance;
    private final double[] wanderRadiusRange;
    private final double[] wanderRetargetTimeRange;
    private final double wanderStopDistance;
    private final double passThroughDistance;
    private final double passThroughStopDistance;
    private final double relativeSpeed;
    private final double[] groundTargetAltitudeRange;
    @Nullable
    private final double[] airborneTargetAltitudeRange;
    /** Range in effect this tick; switches to the airborne range while the target is flying. */
    private double[] desiredAltitudeRange;
    private final double climbRelativeSpeed;
    private final double sinkRelativeSpeed;
    private final boolean avoidObstacles;
    private final boolean useTargetLeashPoint;
    private final FlyingObstacleAvoidance obstacleAvoidance = new FlyingObstacleAvoidance();
    private final ProbeMoveData obstacleProbeData = new ProbeMoveData();
    private final Vector3d targetPosition = new Vector3d();
    private final FollowFlightSteering followFlight = new FollowFlightSteering();
    private final KettleFlightState kettle = new KettleFlightState();
    private int kettleMemberIndex;
    private String kettleAnimation;
    private final Vector3d wanderDestination = new Vector3d();
    private final Vector3d waypointRoute = new Vector3d();
    private final Vector3d obstacleReference = new Vector3d();
    private final Vector3d obstacleProbeOrigin = new Vector3d();
    private final Vector3d passThroughDestination = new Vector3d();
    private final Vector3d translation = new Vector3d();
    private final Vector3d facingDirection = new Vector3d();
    private final Vector3d[] waypointCandidates = {
            new Vector3d(), new Vector3d(), new Vector3d()
    };
    private final double[] waypointClearances = new double[WAYPOINT_CANDIDATE_LIMIT];
    private final WaypointPreflightGate wanderPreflightGate = new WaypointPreflightGate();
    private final FlyingObstacleAvoidance.Probe obstacleProbe = this::probeObstacle;

    @Nullable
    private Ref<EntityStore> obstacleProbeRef;
    @Nullable
    private MotionControllerFly obstacleProbeController;
    @Nullable
    private ComponentAccessor<EntityStore> obstacleProbeAccessor;

    private Phase phase = Phase.ORBIT;
    private double phaseRemaining;
    private int orbitDirection = 1;
    private boolean hasWanderDestination;
    private double wanderRetargetRemaining;
    private boolean returningToWanderTarget;
    private boolean hasPassThroughDestination;

    BodyMotionTameworkFlyingOrbit(@Nonnull BuilderBodyMotionTameworkFlyingOrbit builder,
                                  @Nonnull BuilderSupport support) {
        super(builder);
        mode = builder.getMode(support);
        orbitRadius = builder.getOrbitRadius(support);
        orbitRadiusTolerance = builder.getOrbitRadiusTolerance(support);
        orbitDurationMin = Math.min(builder.getOrbitDurationMin(support), builder.getOrbitDurationMax(support));
        orbitDurationMax = Math.max(builder.getOrbitDurationMin(support), builder.getOrbitDurationMax(support));
        approachDurationMin = Math.min(
                builder.getApproachDurationMin(support), builder.getApproachDurationMax(support));
        approachDurationMax = Math.max(
                builder.getApproachDurationMin(support), builder.getApproachDurationMax(support));
        approachStopDistance = builder.getApproachStopDistance(support);
        approachSlowDownDistance = Math.max(builder.getApproachSlowDownDistance(support), approachStopDistance);
        wanderRadiusRange = builder.getWanderRadiusRange(support);
        wanderRetargetTimeRange = builder.getWanderRetargetTimeRange(support);
        wanderStopDistance = builder.getWanderStopDistance(support);
        passThroughDistance = builder.getPassThroughDistance(support);
        passThroughStopDistance = builder.getPassThroughStopDistance(support);
        relativeSpeed = builder.getRelativeSpeed(support);
        groundTargetAltitudeRange = builder.getDesiredAltitudeRange(support);
        airborneTargetAltitudeRange = builder.getAirborneTargetAltitudeRange(support);
        desiredAltitudeRange = groundTargetAltitudeRange;
        climbRelativeSpeed = builder.getClimbRelativeSpeed(support);
        sinkRelativeSpeed = builder.getSinkRelativeSpeed(support);
        avoidObstacles = builder.isAvoidObstacles(support);
        useTargetLeashPoint = builder.usesTargetLeashPoint(support);
        beginOrbit();
    }

    @Override
    public void activate(@Nonnull Ref<EntityStore> ref,
                         @Nonnull Role role,
                         @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        hasWanderDestination = false;
        wanderRetargetRemaining = 0.0;
        returningToWanderTarget = false;
        wanderPreflightGate.reset();
        hasPassThroughDestination = false;
        obstacleAvoidance.reset();
        kettle.reset();
        followFlight.reset();
        if (mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.CYCLE) {
            beginOrbit();
        }
    }

    @Override
    public void deactivate(@Nonnull Ref<EntityStore> ref,
                           @Nonnull Role role,
                           @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        clearKettleAnimation(ref, componentAccessor);
        if (mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.FOLLOW_FORMATION
                && role.getActiveMotionController() instanceof MotionControllerTameworkFormationFly fly) {
            fly.requestFollowArrival(false);
        }
    }

    @Override
    public boolean computeSteering(@Nonnull Ref<EntityStore> ref,
                                   @Nonnull Role role,
                                   @Nullable InfoProvider sensorInfo,
                                   double dt,
                                   @Nonnull Steering desiredSteering,
                                   @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        desiredSteering.clear();
        MotionController active = role.getActiveMotionController();
        boolean kettling = mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.KETTLE;
        boolean followingFormation = mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.FOLLOW_FORMATION;
        if (!(active instanceof MotionControllerFly fly)
                || (kettling ? !resolveKettleCenter(ref, componentAccessor)
                : !resolveTargetPosition(sensorInfo, componentAccessor))) {
            clearKettleAnimation(ref, componentAccessor);
            returningToWanderTarget = updateWanderReturnState(
                    returningToWanderTarget, false, 0.0,
                    wanderRadiusRange[0], wanderRadiusRange[1]);
            obstacleAvoidance.reset();
            followFlight.reset();
            return true;
        }

        TransformComponent transform = componentAccessor.getComponent(ref, TransformComponent.getComponentType());
        if (transform == null) {
            clearKettleAnimation(ref, componentAccessor);
            returningToWanderTarget = updateWanderReturnState(
                    returningToWanderTarget, false, 0.0,
                    wanderRadiusRange[0], wanderRadiusRange[1]);
            obstacleAvoidance.reset();
            return true;
        }

        if (airborneTargetAltitudeRange != null && !kettling) {
            double[] range = selectAltitudeRange(
                    isTargetFlying(sensorInfo, componentAccessor),
                    groundTargetAltitudeRange, airborneTargetAltitudeRange);
            if (range != desiredAltitudeRange) {
                desiredAltitudeRange = range;
                hasWanderDestination = false;
            }
        }

        Vector3d selfPosition = transform.getPosition();
        TameworkRideMountComponent tameworkRide = avoidObstacles
                ? this.tameworkRide(ref, componentAccessor) : null;
        NPCMountComponent nativeMount = avoidObstacles
                ? this.resolveNativeMount(ref, componentAccessor) : null;
        boolean autonomousAvoidance = avoidObstacles && !isRiderControlled(tameworkRide, nativeMount);
        if (kettling && (fly.onGround() || fly.inWater() || isRiderControlled(
                this.tameworkRide(ref, componentAccessor), this.resolveNativeMount(ref, componentAccessor)))) {
            clearKettleAnimation(ref, componentAccessor);
            return false;
        }
        if (autonomousAvoidance) {
            obstacleAvoidance.beginUpdate(dt);
            bindObstacleProbe(ref, selfPosition, fly, componentAccessor);
        } else {
            obstacleAvoidance.reset();
        }

        try {
            if (mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.CYCLE) {
                tickPhase(dt);
            }
            boolean approaching = usesApproachSteering(mode, phase);
            boolean facingTarget = facesTarget(mode, phase);
            boolean wandering = mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.WANDER_TARGET;
            boolean passingThrough = mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.PASS_THROUGH_TARGET;
            boolean deferWaypointMovement = false;
            if (followingFormation) {
                followFlight.resolve(selfPosition, targetPosition, relativeSpeed, approachSlowDownDistance,
                        climbRelativeSpeed, sinkRelativeSpeed, translation);
            } else if (wandering) {
                double targetOffsetX = selfPosition.x() - targetPosition.x();
                double targetOffsetZ = selfPosition.z() - targetPosition.z();
                returningToWanderTarget = updateWanderReturnState(
                        returningToWanderTarget,
                        true,
                        targetOffsetX * targetOffsetX + targetOffsetZ * targetOffsetZ,
                        wanderRadiusRange[0], wanderRadiusRange[1]);
                if (returningToWanderTarget) {
                    hasWanderDestination = false;
                    wanderPreflightGate.reset();
                } else if (!wanderPreflightGate.consumeMovementPending()) {
                    boolean preflighted = updateWanderDestination(
                            selfPosition, targetPosition, dt, autonomousAvoidance, fly);
                    if (preflighted) {
                        wanderPreflightGate.markPreflighted();
                        deferWaypointMovement = true;
                    }
                }
                resolveWanderTranslation(
                        returningToWanderTarget,
                        selfPosition, targetPosition, wanderDestination,
                        wanderRadiusRange[0], wanderStopDistance,
                        relativeSpeed, translation);
            } else if (passingThrough) {
                if (!hasPassThroughDestination) {
                    double altitudeOffset = randomDuration(desiredAltitudeRange[0], desiredAltitudeRange[1]);
                    resolvePassThroughCandidates(
                            selfPosition.x(), selfPosition.z(),
                            targetPosition.x(), targetPosition.y(), targetPosition.z(),
                            passThroughDistance, altitudeOffset, waypointCandidates);
                    passThroughDestination.set(waypointCandidates[0]);
                    if (autonomousAvoidance) {
                        int candidateCount = probeWaypointCandidates(
                                selfPosition, waypointCandidates, WAYPOINT_CANDIDATE_LIMIT, fly);
                        selectWaypointDestination(
                                waypointCandidates, waypointClearances,
                                candidateCount, passThroughDestination);
                        deferWaypointMovement = true;
                    }
                    hasPassThroughDestination = true;
                }
                resolveWaypointTranslation(
                        selfPosition.x(), selfPosition.y(), selfPosition.z(),
                        passThroughDestination.x(), passThroughDestination.y(), passThroughDestination.z(),
                        passThroughStopDistance, relativeSpeed, translation);
            } else if (mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.FACE_TARGET) {
                translation.zero();
            } else if (!approaching) {
                if (kettling) {
                    kettle.advance(dt);
                }
                resolveOrbitTranslation(
                        selfPosition.x(), selfPosition.z(), targetPosition.x(), targetPosition.z(),
                        kettling ? KettleFlightState.radius(kettleMemberIndex, orbitRadius) : orbitRadius,
                        orbitRadiusTolerance, kettling ? KettleFlightState.direction(kettleMemberIndex) : orbitDirection,
                        kettling ? KettleFlightState.relativeSpeed(kettleMemberIndex, relativeSpeed) : relativeSpeed,
                        translation);
            } else {
                resolveApproachTranslation(
                        selfPosition.x(), selfPosition.z(), targetPosition.x(), targetPosition.z(),
                        approachStopDistance, approachSlowDownDistance, relativeSpeed, translation);
            }

            double altitudeCorrection = followingFormation ? translation.y : 0.0;
            if (!followingFormation
                    && shouldApplyTargetRelativeAltitude(wandering, passingThrough, returningToWanderTarget)) {
                altitudeCorrection = resolveTargetRelativeAltitudeCorrection(
                        selfPosition.y(), targetPosition.y(), desiredAltitudeRange,
                        climbRelativeSpeed, sinkRelativeSpeed);
                translation.y = altitudeCorrection;
                if (kettling) {
                    double desiredY = targetPosition.y() + kettle.altitude(
                            kettleMemberIndex, desiredAltitudeRange[0], desiredAltitudeRange[1]);
                    translation.y = clamp((desiredY - selfPosition.y()) * 0.15,
                            -sinkRelativeSpeed, climbRelativeSpeed);
                }
            }

            deferPreflightedWaypointMovement(deferWaypointMovement, translation);

            if (shouldApplyObstacleAvoidance(
                    avoidObstacles, tameworkRide, nativeMount, translation)) {
                resolveTargetDirection(
                        selfPosition.x(), selfPosition.z(),
                        targetPosition.x(), targetPosition.z(), obstacleReference);
                obstacleAvoidance.adjust(
                        translation,
                        obstacleReference,
                        fly.getMaximumSpeed(),
                        fly.getCurrentTurnRadius(),
                        obstacleProbe,
                        translation);
            }

            desiredSteering.setTranslation(translation);
            if (followingFormation && active instanceof MotionControllerTameworkFormationFly formationFly) {
                formationFly.requestFollowArrival(translation.lengthSquared() == 0);
            }
            Vector3d yawDirection = facingTarget
                    ? resolveTargetDirection(
                            selfPosition.x(), selfPosition.z(),
                            targetPosition.x(), targetPosition.z(), facingDirection)
                    : translation;
            if (yawDirection.lengthSquared() > MIN_DIRECTION_LENGTH * MIN_DIRECTION_LENGTH) {
                desiredSteering.setYaw(PhysicsMath.headingFromDirection(yawDirection.x, yawDirection.z));
            }
            if (altitudeCorrection != 0.0
                    && translation.x * translation.x + translation.z * translation.z
                    <= MIN_DIRECTION_LENGTH * MIN_DIRECTION_LENGTH) {
                desiredSteering.setPitch(
                        altitudeCorrection > 0.0 ? fly.getMaxClimbAngle() : -fly.getMaxSinkAngle());
            }
            desiredSteering.setRelativeTurnSpeed(1.0);
            if (kettling) {
                updateKettleAnimation(ref, componentAccessor);
            }
            return true;
        } finally {
            clearObstacleProbeContext();
        }
    }

    private void updateKettleAnimation(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor) {
        String animation = kettle.shouldGlide(kettleMemberIndex) ? "Tw_Kettle_Glide" : "Tw_Kettle_Flap";
        if (animation.equals(kettleAnimation)) {
            return;
        }
        NPCComponent npc = accessor.getComponent(ref, NPCComponent.getComponentType());
        if (npc != null) {
            npc.playAnimation(ref, AnimationSlot.Movement, animation, accessor);
            kettleAnimation = animation;
        }
    }

    private void clearKettleAnimation(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor) {
        if (kettleAnimation == null) {
            return;
        }
        NPCComponent npc = ref.isValid() ? accessor.getComponent(ref, NPCComponent.getComponentType()) : null;
        if (npc != null) {
            npc.playAnimation(ref, AnimationSlot.Movement, null, accessor);
        }
        kettleAnimation = null;
    }

    private boolean updateWanderDestination(@Nonnull Vector3d selfPosition,
                                            @Nonnull Vector3d currentTargetPosition,
                                            double dt,
                                            boolean preflight,
                                            @Nonnull MotionControllerFly fly) {
        wanderRetargetRemaining -= Math.max(0.0, dt);
        boolean reachedDestination = selfPosition.distanceSquared(wanderDestination)
                <= wanderStopDistance * wanderStopDistance;
        boolean outsideSafetyEnvelope = isOutsideTargetEnvelope(
                selfPosition.x(), selfPosition.y(), selfPosition.z(),
                currentTargetPosition.x(), currentTargetPosition.y(), currentTargetPosition.z(),
                wanderRadiusRange, desiredAltitudeRange);
        if (!hasWanderDestination || wanderRetargetRemaining <= 0.0
                || reachedDestination || outsideSafetyEnvelope) {
            return chooseWanderDestination(selfPosition, currentTargetPosition, preflight, fly);
        }
        return false;
    }

    private boolean chooseWanderDestination(@Nonnull Vector3d selfPosition,
                                            @Nonnull Vector3d currentTargetPosition,
                                            boolean preflight,
                                            @Nonnull MotionControllerFly fly) {
        if (!preflight) {
            generateWanderCandidate(currentTargetPosition, wanderDestination);
        } else {
            for (Vector3d candidate : waypointCandidates) {
                generateWanderCandidate(currentTargetPosition, candidate);
            }
            int candidateCount = probeWaypointCandidates(
                    selfPosition, waypointCandidates, WAYPOINT_CANDIDATE_LIMIT, fly);
            if (selectWaypointDestination(
                    waypointCandidates, waypointClearances, candidateCount, wanderDestination) == null) {
                generateWanderCandidate(currentTargetPosition, wanderDestination);
            }
        }
        wanderRetargetRemaining = randomDuration(wanderRetargetTimeRange[0], wanderRetargetTimeRange[1]);
        hasWanderDestination = true;
        return preflight;
    }

    private int probeWaypointCandidates(@Nonnull Vector3d selfPosition,
                                        @Nonnull Vector3d[] candidates,
                                        int candidateCount,
                                        @Nonnull MotionControllerFly fly) {
        int limit = Math.min(candidateCount, candidates.length);
        int probed = 0;
        for (int i = 0; i < limit; i++) {
            waypointRoute.set(candidates[i]).sub(selfPosition);
            double clearance = obstacleAvoidance.probeWaypoint(
                    waypointRoute,
                    fly.getMaximumSpeed(),
                    fly.getCurrentTurnRadius(),
                    obstacleProbe);
            waypointClearances[i] = clearance;
            probed++;
            if (clearance >= 1.0) {
                break;
            }
        }
        return probed;
    }

    private void generateWanderCandidate(@Nonnull Vector3d currentTargetPosition,
                                         @Nonnull Vector3d output) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double minimumRadius = wanderRadiusRange[0];
        double maximumRadius = wanderRadiusRange[1];
        double radiusSquared = randomDuration(
                minimumRadius * minimumRadius, maximumRadius * maximumRadius);
        double radius = Math.sqrt(radiusSquared);
        double angle = random.nextDouble(Math.PI * 2.0);
        double altitude = randomDuration(desiredAltitudeRange[0], desiredAltitudeRange[1]);
        output.set(
                currentTargetPosition.x() + Math.cos(angle) * radius,
                currentTargetPosition.y() + altitude,
                currentTargetPosition.z() + Math.sin(angle) * radius);
    }

    @Nullable
    private TameworkRideMountComponent tameworkRide(
            @Nonnull Ref<EntityStore> ref,
            @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        ComponentType<EntityStore, TameworkRideMountComponent> type =
                TameworkRideMountComponent.getComponentType();
        return type == null ? null : componentAccessor.getComponent(ref, type);
    }

    @Nullable
    private NPCMountComponent resolveNativeMount(
            @Nonnull Ref<EntityStore> ref,
            @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        ComponentType<EntityStore, NPCMountComponent> type = NPCMountComponent.getComponentType();
        return type == null ? null : componentAccessor.getComponent(ref, type);
    }

    private void bindObstacleProbe(@Nonnull Ref<EntityStore> ref,
                                   @Nonnull Vector3d selfPosition,
                                   @Nonnull MotionControllerFly fly,
                                   @Nonnull ComponentAccessor<EntityStore> componentAccessor) {
        obstacleProbeRef = ref;
        obstacleProbeOrigin.set(selfPosition);
        obstacleProbeController = fly;
        obstacleProbeAccessor = componentAccessor;
    }

    private double probeObstacle(@Nonnull Vector3d direction) {
        Ref<EntityStore> ref = obstacleProbeRef;
        MotionControllerFly fly = obstacleProbeController;
        ComponentAccessor<EntityStore> componentAccessor = obstacleProbeAccessor;
        if (ref == null || fly == null || componentAccessor == null) {
            return 0.0;
        }
        return fly.probeMove(ref, obstacleProbeOrigin, direction, obstacleProbeData, componentAccessor);
    }

    private void clearObstacleProbeContext() {
        obstacleProbeRef = null;
        obstacleProbeController = null;
        obstacleProbeAccessor = null;
    }

    private void tickPhase(double dt) {
        phaseRemaining -= Math.max(0.0, dt);
        if (phaseRemaining > 0.0) {
            return;
        }
        if (phase == Phase.ORBIT) {
            phase = Phase.APPROACH;
            phaseRemaining = randomDuration(approachDurationMin, approachDurationMax);
        } else {
            beginOrbit();
        }
    }

    private void beginOrbit() {
        phase = Phase.ORBIT;
        phaseRemaining = randomDuration(orbitDurationMin, orbitDurationMax);
        orbitDirection = ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
    }

    private static double randomDuration(double min, double max) {
        return max <= min ? min : ThreadLocalRandom.current().nextDouble(min, max);
    }

    static boolean usesApproachSteering(@Nonnull BuilderBodyMotionTameworkFlyingOrbit.Mode mode,
                                        @Nonnull Phase phase) {
        return mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.APPROACH
                || mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.CYCLE && phase == Phase.APPROACH;
    }

    static boolean facesTarget(@Nonnull BuilderBodyMotionTameworkFlyingOrbit.Mode mode,
                               @Nonnull Phase phase) {
        return mode == BuilderBodyMotionTameworkFlyingOrbit.Mode.FACE_TARGET
                || usesApproachSteering(mode, phase);
    }

    static boolean isRiderControlled(@Nullable TameworkRideMountComponent tameworkRide,
                                     @Nullable NPCMountComponent nativeMount) {
        return tameworkRide != null || nativeMount != null;
    }

    static boolean shouldApplyObstacleAvoidance(boolean enabled,
                                                @Nullable TameworkRideMountComponent tameworkRide,
                                                @Nullable NPCMountComponent nativeMount,
                                                @Nonnull Vector3d desiredTranslation) {
        return enabled
                && !isRiderControlled(tameworkRide, nativeMount)
                && Double.isFinite(desiredTranslation.x)
                && Double.isFinite(desiredTranslation.y)
                && Double.isFinite(desiredTranslation.z)
                && desiredTranslation.lengthSquared() > MIN_DIRECTION_LENGTH * MIN_DIRECTION_LENGTH;
    }

    static int selectWaypointCandidate(@Nonnull double[] clearanceFractions, int candidateCount) {
        int limit = Math.min(Math.max(0, candidateCount), clearanceFractions.length);
        int bestIndex = -1;
        double bestClearance = -1.0;
        for (int i = 0; i < limit; i++) {
            double clearance = clearanceFractions[i];
            if (clearance >= 1.0) {
                return i;
            }
            if (clearance > bestClearance) {
                bestClearance = clearance;
                bestIndex = i;
            }
        }
        return bestIndex;
    }

    @Nullable
    static Vector3d selectWaypointDestination(@Nonnull Vector3d[] candidates,
                                              @Nonnull double[] clearances,
                                              int candidateCount,
                                              @Nonnull Vector3d output) {
        int selected = selectWaypointCandidate(clearances, candidateCount);
        return selected >= 0 && selected < candidates.length
                ? output.set(candidates[selected]) : null;
    }

    static void deferPreflightedWaypointMovement(boolean preflighted,
                                                 @Nonnull Vector3d translation) {
        if (preflighted) {
            translation.zero();
        }
    }

    static boolean updateWanderReturnState(boolean returning,
                                           boolean distanceAvailable,
                                           double horizontalDistanceSquared,
                                           double minimumRadius,
                                           double maximumRadius) {
        if (!distanceAvailable) {
            return returning;
        }
        double boundary = returning ? minimumRadius : maximumRadius;
        return horizontalDistanceSquared > boundary * boundary;
    }

    static boolean shouldApplyTargetRelativeAltitude(boolean wandering,
                                                     boolean passingThrough,
                                                     boolean returningToWanderTarget) {
        return !passingThrough && (!wandering || returningToWanderTarget);
    }

    static Vector3d resolveWanderTranslation(boolean returning,
                                             @Nonnull Vector3d selfPosition,
                                             @Nonnull Vector3d targetPosition,
                                             @Nonnull Vector3d wanderDestination,
                                             double minimumRadius,
                                             double wanderStopDistance,
                                             double speed,
                                             @Nonnull Vector3d output) {
        if (returning) {
            return resolveApproachTranslation(
                    selfPosition.x(), selfPosition.z(), targetPosition.x(), targetPosition.z(),
                    minimumRadius, minimumRadius, speed, output);
        }
        return resolveWaypointTranslation(
                selfPosition.x(), selfPosition.y(), selfPosition.z(),
                wanderDestination.x(), wanderDestination.y(), wanderDestination.z(),
                wanderStopDistance, speed, output);
    }

    static double resolveAltitudeCorrection(double currentY,
                                            double minimumY,
                                            double maximumY,
                                            double climbSpeed,
                                            double sinkSpeed) {
        if (currentY < minimumY) {
            return climbSpeed;
        }
        if (currentY > maximumY) {
            return -sinkSpeed;
        }
        return 0.0;
    }

    static double resolveTargetRelativeAltitudeCorrection(double selfY,
                                                          double targetY,
                                                          double[] altitudeRange,
                                                          double climbSpeed,
                                                          double sinkSpeed) {
        return resolveAltitudeCorrection(
                selfY, targetY + altitudeRange[0], targetY + altitudeRange[1], climbSpeed, sinkSpeed);
    }

    /**
     * A fixed offset above the target has no stable answer when two flyers target each other, so
     * a flying target uses the airborne range when the asset provides one.
     */
    static double[] selectAltitudeRange(boolean targetFlying,
                                        @Nonnull double[] groundRange,
                                        @Nullable double[] airborneRange) {
        return targetFlying && airborneRange != null ? airborneRange : groundRange;
    }

    private static boolean isTargetFlying(@Nullable InfoProvider sensorInfo,
                                          @Nonnull ComponentAccessor<EntityStore> accessor) {
        if (sensorInfo == null || sensorInfo.getPositionProvider() == null) {
            return false;
        }
        Ref<EntityStore> targetRef = sensorInfo.getPositionProvider().getTarget();
        if (targetRef == null || !targetRef.isValid()) {
            return false;
        }
        MovementStatesComponent movement = accessor.getComponent(
                targetRef, MovementStatesComponent.getComponentType());
        return movement != null && movement.getMovementStates() != null
                && movement.getMovementStates().flying;
    }

    static Vector3d resolveTargetDirection(double selfX,
                                           double selfZ,
                                           double targetX,
                                           double targetZ,
                                           @Nonnull Vector3d output) {
        return output.set(targetX - selfX, 0.0, targetZ - selfZ);
    }

    static boolean isWithinTargetBand(double pointX,
                                      double pointY,
                                      double pointZ,
                                      double targetX,
                                      double targetY,
                                      double targetZ,
                                      double[] radiusRange,
                                      double[] altitudeRange) {
        double offsetX = pointX - targetX;
        double offsetZ = pointZ - targetZ;
        double horizontalDistanceSquared = offsetX * offsetX + offsetZ * offsetZ;
        double minimumRadiusSquared = radiusRange[0] * radiusRange[0];
        double maximumRadiusSquared = radiusRange[1] * radiusRange[1];
        double altitude = pointY - targetY;
        return horizontalDistanceSquared >= minimumRadiusSquared
                && horizontalDistanceSquared <= maximumRadiusSquared
                && altitude >= altitudeRange[0]
                && altitude <= altitudeRange[1];
    }

    static boolean isOutsideTargetEnvelope(double pointX,
                                           double pointY,
                                           double pointZ,
                                           double targetX,
                                           double targetY,
                                           double targetZ,
                                           double[] radiusRange,
                                           double[] altitudeRange) {
        double offsetX = pointX - targetX;
        double offsetZ = pointZ - targetZ;
        double maximumRadius = radiusRange[1] * WANDER_ENVELOPE_RADIUS_MULTIPLIER;
        double altitude = pointY - targetY;
        return offsetX * offsetX + offsetZ * offsetZ > maximumRadius * maximumRadius
                || altitude < altitudeRange[0] - WANDER_ENVELOPE_ALTITUDE_MARGIN
                || altitude > altitudeRange[1] + WANDER_ENVELOPE_ALTITUDE_MARGIN;
    }

    static Vector3d resolvePassThroughDestination(double selfX,
                                                  double selfZ,
                                                  double targetX,
                                                  double targetY,
                                                  double targetZ,
                                                  double passThroughDistance,
                                                  double altitudeOffset,
                                                  @Nonnull Vector3d output) {
        return resolvePassThroughCandidate(
                selfX, selfZ, targetX, targetY, targetZ,
                passThroughDistance, altitudeOffset, 0.0, output);
    }

    static void resolvePassThroughCandidates(double selfX,
                                             double selfZ,
                                             double targetX,
                                             double targetY,
                                             double targetZ,
                                             double passThroughDistance,
                                             double altitudeOffset,
                                             @Nonnull Vector3d[] output) {
        resolvePassThroughCandidate(
                selfX, selfZ, targetX, targetY, targetZ,
                passThroughDistance, altitudeOffset, 0.0, output[0]);
        resolvePassThroughCandidate(
                selfX, selfZ, targetX, targetY, targetZ,
                passThroughDistance, altitudeOffset, -PASS_THROUGH_LANE_ANGLE, output[1]);
        resolvePassThroughCandidate(
                selfX, selfZ, targetX, targetY, targetZ,
                passThroughDistance, altitudeOffset, PASS_THROUGH_LANE_ANGLE, output[2]);
    }

    private static Vector3d resolvePassThroughCandidate(double selfX,
                                                        double selfZ,
                                                        double targetX,
                                                        double targetY,
                                                        double targetZ,
                                                        double passThroughDistance,
                                                        double altitudeOffset,
                                                        double laneAngle,
                                                        @Nonnull Vector3d output) {
        double directionX = targetX - selfX;
        double directionZ = targetZ - selfZ;
        double directionLength = Math.sqrt(directionX * directionX + directionZ * directionZ);
        if (directionLength <= MIN_DIRECTION_LENGTH) {
            directionX = 0.0;
            directionZ = 1.0;
        } else {
            directionX /= directionLength;
            directionZ /= directionLength;
        }
        double angleCos = Math.cos(laneAngle);
        double angleSin = Math.sin(laneAngle);
        double laneX = directionX * angleCos - directionZ * angleSin;
        double laneZ = directionX * angleSin + directionZ * angleCos;
        return output.set(
                targetX + laneX * passThroughDistance,
                targetY + altitudeOffset,
                targetZ + laneZ * passThroughDistance);
    }

    static Vector3d resolveWaypointTranslation(double selfX,
                                               double selfY,
                                               double selfZ,
                                               double waypointX,
                                               double waypointY,
                                               double waypointZ,
                                               double stopDistance,
                                               double speed,
                                               @Nonnull Vector3d output) {
        double moveX = waypointX - selfX;
        double moveY = waypointY - selfY;
        double moveZ = waypointZ - selfZ;
        double distance = Math.sqrt(moveX * moveX + moveY * moveY + moveZ * moveZ);
        if (distance <= stopDistance || distance <= MIN_DIRECTION_LENGTH) {
            return output.zero();
        }
        return output.set(moveX / distance * speed, moveY / distance * speed, moveZ / distance * speed);
    }

    /** Read the native leader's home point on the NPC update thread; never orbit a moving follower. */
    private boolean resolveKettleCenter(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor) {
        NPCComponent anchor = accessor.getComponent(ref, NPCComponent.getComponentType());
        kettleMemberIndex = 0;
        ComponentType<EntityStore, FlockMembership> type = FlockMembership.getComponentType();
        FlockMembership membership = type == null ? null : accessor.getComponent(ref, type);
        Ref<EntityStore> flockRef = membership == null ? null : membership.getFlockRef();
        if (flockRef != null && flockRef.isValid()) {
            EntityGroup group = accessor.getComponent(flockRef, EntityGroup.getComponentType());
            Ref<EntityStore> leader = group == null || group.isDissolved() ? null : group.getLeaderRef();
            if (leader != null && leader.isValid()) {
                NPCComponent leaderNpc = accessor.getComponent(leader, NPCComponent.getComponentType());
                if (leaderNpc != null) {
                    anchor = leaderNpc;
                    var members = group.getMemberList();
                    for (int i = 0; i < members.size(); i++) {
                        if (ref.equals(members.get(i))) {
                            kettleMemberIndex = i;
                            break;
                        }
                    }
                }
            }
        }
        if (anchor == null) {
            return false;
        }
        targetPosition.set(anchor.getLeashPoint());
        return Double.isFinite(targetPosition.x) && Double.isFinite(targetPosition.y)
                && Double.isFinite(targetPosition.z);
    }

    /** Resolves either the live sensor target position or the target NPC's persistent home point. */
    private boolean resolveTargetPosition(@Nullable InfoProvider sensorInfo,
                                          @Nonnull ComponentAccessor<EntityStore> accessor) {
        if (sensorInfo == null || !sensorInfo.hasPosition() || sensorInfo.getPositionProvider() == null) {
            return false;
        }
        if (!useTargetLeashPoint) {
            return sensorInfo.getPositionProvider().providePosition(targetPosition);
        }
        Ref<EntityStore> targetRef = sensorInfo.getPositionProvider().getTarget();
        if (targetRef == null || !targetRef.isValid()) {
            return false;
        }
        NPCComponent targetNpc = accessor.getComponent(targetRef, NPCComponent.getComponentType());
        return copyTargetLeashPoint(targetNpc, targetPosition);
    }

    static boolean copyTargetLeashPoint(@Nullable NPCComponent targetNpc, @Nonnull Vector3d output) {
        if (targetNpc == null) {
            return false;
        }
        Vector3d leashPoint = targetNpc.getLeashPoint();
        if (leashPoint == null || !Double.isFinite(leashPoint.x) || !Double.isFinite(leashPoint.y)
                || !Double.isFinite(leashPoint.z)) {
            return false;
        }
        output.set(leashPoint);
        return true;
    }

    static Vector3d resolveOrbitTranslation(double selfX,
                                            double selfZ,
                                            double targetX,
                                            double targetZ,
                                            double radius,
                                            double tolerance,
                                            int direction,
                                            double speed,
                                            @Nonnull Vector3d output) {
        double outwardX = selfX - targetX;
        double outwardZ = selfZ - targetZ;
        double distance = Math.sqrt(outwardX * outwardX + outwardZ * outwardZ);
        if (distance <= MIN_DIRECTION_LENGTH) {
            return output.set(speed * (direction < 0 ? -1.0 : 1.0), 0.0, 0.0);
        }

        outwardX /= distance;
        outwardZ /= distance;
        double side = direction < 0 ? -1.0 : 1.0;
        double tangentX = -outwardZ * side;
        double tangentZ = outwardX * side;
        double radiusError = clamp((distance - radius) / Math.max(tolerance, MIN_DIRECTION_LENGTH), -1.0, 1.0);
        double moveX = tangentX - outwardX * radiusError * RADIAL_CORRECTION_WEIGHT;
        double moveZ = tangentZ - outwardZ * radiusError * RADIAL_CORRECTION_WEIGHT;
        double moveLength = Math.sqrt(moveX * moveX + moveZ * moveZ);
        return output.set(moveX / moveLength * speed, 0.0, moveZ / moveLength * speed);
    }

    static Vector3d resolveApproachTranslation(double selfX,
                                               double selfZ,
                                               double targetX,
                                               double targetZ,
                                               double stopDistance,
                                               double slowDownDistance,
                                               double speed,
                                               @Nonnull Vector3d output) {
        double moveX = targetX - selfX;
        double moveZ = targetZ - selfZ;
        double distance = Math.sqrt(moveX * moveX + moveZ * moveZ);
        if (distance <= stopDistance || distance <= MIN_DIRECTION_LENGTH) {
            return output.zero();
        }
        double slowRange = Math.max(slowDownDistance - stopDistance, MIN_DIRECTION_LENGTH);
        double speedFactor = clamp((distance - stopDistance) / slowRange, MIN_APPROACH_SPEED_FACTOR, 1.0);
        return output.set(moveX / distance * speed * speedFactor, 0.0, moveZ / distance * speed * speedFactor);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    static final class WaypointPreflightGate {
        private boolean movementPending;

        void markPreflighted() {
            movementPending = true;
        }

        boolean consumeMovementPending() {
            boolean pending = movementPending;
            movementPending = false;
            return pending;
        }

        void reset() {
            movementPending = false;
        }
    }

    enum Phase {
        ORBIT,
        APPROACH
    }
}
