package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.Tamework;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** NPC-side reverse link and role snapshot for an active mounted-flight mount session. */
public final class MountedFlightSourceComponent implements Component<EntityStore> {
    public static final BuilderCodec<MountedFlightSourceComponent> CODEC = BuilderCodec.builder(
            MountedFlightSourceComponent.class,
            MountedFlightSourceComponent::new
    )
            .append(new KeyedCodec<>("RiderUuid", Codec.STRING),
                    MountedFlightSourceComponent::setRiderUuid,
                    MountedFlightSourceComponent::getRiderUuid).add()
            .append(new KeyedCodec<>("RuntimeEpoch", Codec.STRING),
                    MountedFlightSourceComponent::setRuntimeEpoch,
                    MountedFlightSourceComponent::getRuntimeEpoch).add()
            .append(new KeyedCodec<>("OriginalRoleId", Codec.STRING),
                    MountedFlightSourceComponent::setOriginalRoleId,
                    MountedFlightSourceComponent::getOriginalRoleId).add()
            .append(new KeyedCodec<>("OriginalRoleIndex", Codec.INTEGER),
                    MountedFlightSourceComponent::setOriginalRoleIndex,
                    MountedFlightSourceComponent::getOriginalRoleIndex).add()
            .append(new KeyedCodec<>("PreviousState", Codec.STRING),
                    MountedFlightSourceComponent::setPreviousState,
                    MountedFlightSourceComponent::getPreviousState).add()
            .append(new KeyedCodec<>("PreviousSubState", Codec.STRING),
                    MountedFlightSourceComponent::setPreviousSubState,
                    MountedFlightSourceComponent::getPreviousSubState).add()
            .append(new KeyedCodec<>("PreviousMotionController", Codec.STRING),
                    MountedFlightSourceComponent::setPreviousMotionController,
                    MountedFlightSourceComponent::getPreviousMotionController).add()
            .append(new KeyedCodec<>("OriginX", Codec.DOUBLE),
                    MountedFlightSourceComponent::setOriginX,
                    MountedFlightSourceComponent::getOriginX).add()
            .append(new KeyedCodec<>("OriginY", Codec.DOUBLE),
                    MountedFlightSourceComponent::setOriginY,
                    MountedFlightSourceComponent::getOriginY).add()
            .append(new KeyedCodec<>("OriginZ", Codec.DOUBLE),
                    MountedFlightSourceComponent::setOriginZ,
                    MountedFlightSourceComponent::getOriginZ).add()
            .append(new KeyedCodec<>("OriginYaw", Codec.FLOAT),
                    MountedFlightSourceComponent::setOriginYaw,
                    MountedFlightSourceComponent::getOriginYaw).add()
            .append(new KeyedCodec<>("OriginPitch", Codec.FLOAT),
                    MountedFlightSourceComponent::setOriginPitch,
                    MountedFlightSourceComponent::getOriginPitch).add()
            .append(new KeyedCodec<>("OriginRoll", Codec.FLOAT),
                    MountedFlightSourceComponent::setOriginRoll,
                    MountedFlightSourceComponent::getOriginRoll).add()
            .append(new KeyedCodec<>("WasInteractable", Codec.BOOLEAN),
                    MountedFlightSourceComponent::setWasInteractable,
                    MountedFlightSourceComponent::wasInteractable).add()
            .append(new KeyedCodec<>("WasVisible", Codec.BOOLEAN),
                    MountedFlightSourceComponent::setWasVisible,
                    MountedFlightSourceComponent::wasVisible).add()
            .append(new KeyedCodec<>("WasFrozen", Codec.BOOLEAN),
                    MountedFlightSourceComponent::setWasFrozen,
                    MountedFlightSourceComponent::wasFrozen).add()
            .append(new KeyedCodec<>("WasIntangible", Codec.BOOLEAN),
                    MountedFlightSourceComponent::setWasIntangible,
                    MountedFlightSourceComponent::wasIntangible).add()
            .append(new KeyedCodec<>("WasInvulnerable", Codec.BOOLEAN),
                    MountedFlightSourceComponent::setWasInvulnerable,
                    MountedFlightSourceComponent::wasInvulnerable).add()
            .append(new KeyedCodec<>("Phase", Codec.STRING),
                    MountedFlightSourceComponent::setPhaseName,
                    MountedFlightSourceComponent::getPhaseName).add()
            .append(new KeyedCodec<>("SchemaVersion", Codec.INTEGER),
                    MountedFlightSourceComponent::setSchemaVersion,
                    MountedFlightSourceComponent::getSchemaVersion).add()
            .append(new KeyedCodec<>("OriginalModelId", Codec.STRING),
                    MountedFlightSourceComponent::setOriginalModelId,
                    MountedFlightSourceComponent::getOriginalModelId).add()
            .append(new KeyedCodec<>("OriginalModelScale", Codec.FLOAT),
                    MountedFlightSourceComponent::setOriginalModelScale,
                    MountedFlightSourceComponent::getOriginalModelScale).add()
            .build();

    private String riderUuid = "";
    private String runtimeEpoch = "";
    private String originalRoleId = "";
    private int originalRoleIndex = -1;
    private String previousState = "";
    private String previousSubState = "";
    private String previousMotionController = "";
    private double originX;
    private double originY;
    private double originZ;
    private float originYaw;
    private float originPitch;
    private float originRoll;
    private boolean wasInteractable;
    private boolean wasVisible;
    private boolean wasFrozen;
    private boolean wasIntangible;
    private boolean wasInvulnerable;
    private MountedFlightMountPhase phase = MountedFlightMountPhase.PREPARING;
    private int schemaVersion = 2;
    private String originalModelId = "";
    private float originalModelScale;
    /** Not persisted: after a restart the source is restored by recovery, never resumed. */
    private final FlightBody flightBody = new FlightBody();

    public MountedFlightSourceComponent() {
    }

    public MountedFlightSourceComponent(@Nullable String riderUuid,
                                       @Nullable String originalRoleId,
                                       int originalRoleIndex) {
        setRiderUuid(riderUuid);
        setRuntimeEpoch(MountedFlightRuntimeEpoch.current());
        setOriginalRoleId(originalRoleId);
        setOriginalRoleIndex(originalRoleIndex);
    }

    @Nullable
    public static ComponentType<EntityStore, MountedFlightSourceComponent> getComponentType() {
        Tamework instance = Tamework.getInstance();
        return instance == null ? null : instance.getMountedFlightSourceComponentType();
    }

    public void captureOrigin(double x, double y, double z, float yaw, float pitch, float roll) {
        originX = finite(x);
        originY = finite(y);
        originZ = finite(z);
        originYaw = finite(yaw);
        originPitch = finite(pitch);
        originRoll = finite(roll);
    }

    @Nonnull public String getRiderUuid() { return clean(riderUuid); }
    public void setRiderUuid(@Nullable String value) { riderUuid = clean(value); }
    @Nonnull public String getRuntimeEpoch() { return clean(runtimeEpoch); }
    public void setRuntimeEpoch(@Nullable String value) { runtimeEpoch = clean(value); }
    @Nonnull public String getOriginalRoleId() { return clean(originalRoleId); }
    public void setOriginalRoleId(@Nullable String value) { originalRoleId = clean(value); }
    public int getOriginalRoleIndex() { return originalRoleIndex; }
    public void setOriginalRoleIndex(int value) { originalRoleIndex = value; }
    @Nonnull public String getPreviousState() { return clean(previousState); }
    public void setPreviousState(@Nullable String value) { previousState = clean(value); }
    @Nonnull public String getPreviousSubState() { return clean(previousSubState); }
    public void setPreviousSubState(@Nullable String value) { previousSubState = clean(value); }
    @Nonnull public String getPreviousMotionController() { return clean(previousMotionController); }
    public void setPreviousMotionController(@Nullable String value) { previousMotionController = clean(value); }
    public double getOriginX() { return originX; }
    public void setOriginX(double value) { originX = finite(value); }
    public double getOriginY() { return originY; }
    public void setOriginY(double value) { originY = finite(value); }
    public double getOriginZ() { return originZ; }
    public void setOriginZ(double value) { originZ = finite(value); }
    public float getOriginYaw() { return originYaw; }
    public void setOriginYaw(float value) { originYaw = finite(value); }
    public float getOriginPitch() { return originPitch; }
    public void setOriginPitch(float value) { originPitch = finite(value); }
    public float getOriginRoll() { return originRoll; }
    public void setOriginRoll(float value) { originRoll = finite(value); }
    public boolean wasInteractable() { return wasInteractable; }
    public void setWasInteractable(boolean value) { wasInteractable = value; }
    public boolean wasVisible() { return wasVisible; }
    public void setWasVisible(boolean value) { wasVisible = value; }
    public boolean wasFrozen() { return wasFrozen; }
    public void setWasFrozen(boolean value) { wasFrozen = value; }
    public boolean wasIntangible() { return wasIntangible; }
    public void setWasIntangible(boolean value) { wasIntangible = value; }
    public boolean wasInvulnerable() { return wasInvulnerable; }
    public void setWasInvulnerable(boolean value) { wasInvulnerable = value; }
    @Nonnull public MountedFlightMountPhase getPhase() { return phase == null ? MountedFlightMountPhase.PREPARING : phase; }
    public void setPhase(@Nullable MountedFlightMountPhase value) { phase = value == null ? MountedFlightMountPhase.PREPARING : value; }
    @Nonnull public String getPhaseName() { return getPhase().name(); }
    public void setPhaseName(@Nullable String value) { phase = MountedFlightMountPhase.parse(value); }
    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int value) { schemaVersion = Math.max(1, value); }
    /** The NPC's model asset id before mounted flight swapped it, or empty when no swap happened. */
    @Nonnull public String getOriginalModelId() { return clean(originalModelId); }
    public void setOriginalModelId(@Nullable String value) { originalModelId = clean(value); }
    /** The NPC's model scale before mounted flight swapped it, or 0 when no swap happened. */
    public float getOriginalModelScale() { return originalModelScale; }
    public void setOriginalModelScale(@Nullable Float value) {
        originalModelScale = value == null || !Float.isFinite(value) || value < 0.0f ? 0.0f : value;
    }
    @Nonnull public FlightBody getFlightBody() { return flightBody; }

    @Override
    public MountedFlightSourceComponent clone() {
        MountedFlightSourceComponent copy = new MountedFlightSourceComponent(riderUuid, originalRoleId, originalRoleIndex);
        copy.runtimeEpoch = runtimeEpoch;
        copy.previousState = previousState;
        copy.previousSubState = previousSubState;
        copy.previousMotionController = previousMotionController;
        copy.captureOrigin(originX, originY, originZ, originYaw, originPitch, originRoll);
        copy.wasInteractable = wasInteractable;
        copy.wasVisible = wasVisible;
        copy.wasFrozen = wasFrozen;
        copy.wasIntangible = wasIntangible;
        copy.wasInvulnerable = wasInvulnerable;
        copy.phase = getPhase();
        copy.schemaVersion = schemaVersion;
        copy.originalModelId = originalModelId;
        copy.originalModelScale = originalModelScale;
        flightBody.copyInto(copy.flightBody);
        return copy;
    }

    /**
     * Transient body state for a mounted flight. The engine may clone the component while the
     * NPC is reloaded for its role change, so {@link #clone()} copies it.
     */
    public static final class FlightBody {
        /** Ticks spent waiting for the parked NPC to be ready for a passenger. */
        public int pendingTicks;
        /** True once the player is seated and the camera follows the NPC. */
        public boolean mounted;
        /** Consecutive ticks the player's mount was missing or pointed elsewhere. */
        public int missingMountTicks;
        /** False until the body angles are seeded from the NPC's transform. */
        public boolean initialized;
        public float yaw;
        public float pitch;
        public float roll;
        /** Vertical speed of the grounded walk, in blocks per second. */
        public double verticalSpeed;
        public boolean onGround;
        public boolean inFluid;
        /** Ticks left during which the head follows the rider's camera to aim an ability. */
        public int aimTicks;
        /** Ticks left before a lost seat may be restored again. */
        public int reseatCooldownTicks;
        /** True while the camera last sent to the rider is the rider's-eye view. */
        public boolean riderView;
        /** The entity the rider's-eye camera follows, or null before the first switch to that view. */
        @Nullable
        public UUID viewAnchorUuid;
        public int viewAnchorNetworkId;
        /** Ticks left before a missing view anchor may be spawned again. */
        public int viewAnchorGraceTicks;
        /** The rider's armour as drawn on the stand-in rider, to notice a change. */
        @Nonnull
        public String standInArmorSignature = "";
        /** Ticks left before the rider's armour is compared again. */
        public int standInCheckTicks;
        /**
         * The rider while the rider's-eye view hides the stand-in rider from their own client,
         * or null. The flight tick writes it and {@link MountedFlightRiderOwnModelSystem} acts on it.
         */
        @Nullable
        public Ref<EntityStore> standInHiddenFor;
        /** The rider whose client holds its own copy of the mount's model, or null when it holds the shared one. */
        @Nullable
        public Ref<EntityStore> ownModelRider;
        /** The model component that copy was made from, to notice a newer shared model. */
        @Nullable
        public ModelComponent ownModelSource;
        /** The entity scale that copy was sent with. */
        public float ownModelScale;
        /** The heading held while the rider looks around. */
        public final MountedFlightFreelook freelook = new MountedFlightFreelook();

        void copyInto(@Nonnull FlightBody target) {
            target.pendingTicks = pendingTicks;
            target.mounted = mounted;
            target.missingMountTicks = missingMountTicks;
            target.initialized = initialized;
            target.yaw = yaw;
            target.pitch = pitch;
            target.roll = roll;
            target.verticalSpeed = verticalSpeed;
            target.onGround = onGround;
            target.inFluid = inFluid;
            target.aimTicks = aimTicks;
            target.reseatCooldownTicks = reseatCooldownTicks;
            target.riderView = riderView;
            target.viewAnchorUuid = viewAnchorUuid;
            target.viewAnchorNetworkId = viewAnchorNetworkId;
            target.viewAnchorGraceTicks = viewAnchorGraceTicks;
            target.standInArmorSignature = standInArmorSignature;
            target.standInCheckTicks = standInCheckTicks;
            target.standInHiddenFor = standInHiddenFor;
            target.ownModelRider = ownModelRider;
            target.ownModelSource = ownModelSource;
            target.ownModelScale = ownModelScale;
            freelook.copyInto(target.freelook);
        }
    }

    private static String clean(@Nullable String value) {
        return value == null || value.isBlank() ? "" : value.trim();
    }

    private static double finite(double value) { return Double.isFinite(value) ? value : 0.0; }
    private static float finite(float value) { return Float.isFinite(value) ? value : 0.0f; }
}
