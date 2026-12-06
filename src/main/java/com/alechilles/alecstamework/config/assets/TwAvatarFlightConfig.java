package com.alechilles.alecstamework.config.assets;

import com.hypixel.hytale.assetstore.AssetExtraInfo;
import com.hypixel.hytale.assetstore.AssetStore;
import com.hypixel.hytale.assetstore.codec.AssetBuilderCodec;
import com.hypixel.hytale.assetstore.map.DefaultAssetMap;
import com.hypixel.hytale.assetstore.map.JsonAssetWithMap;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.codec.codecs.map.MapCodec;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Asset-backed tuning for transformed-player avatar flight.
 *
 * <p>Stored under {@code Server/Tamework/AvatarFlight}.
 */
public final class TwAvatarFlightConfig implements
        JsonAssetWithMap<String, DefaultAssetMap<String, TwAvatarFlightConfig>>,
        TwParentFallbackAsset<TwAvatarFlightConfig> {
    private static final String DEFAULT_MODEL_ID = "NordicDrake";

    private static final BuilderCodec<ModelSettings> MODEL_CODEC = BuilderCodec.builder(
            ModelSettings.class,
            ModelSettings::new
    )
            .<Boolean>append(new KeyedCodec<>("ApplyModel", Codec.BOOLEAN),
                    (settings, value) -> settings.applyModel = value != null && value,
                    settings -> settings.applyModel)
            .documentation("Whether the flown creature takes ModelId as its flight model, with a stand-in rider drawn on it, when RiderVisual.ShowRider is also on. Disabled by default. Inheritance: missing nested key inherits parent value.")
            .add()
            .<String>append(new KeyedCodec<>("ModelId", Codec.STRING),
                    (settings, value) -> settings.modelId = stringOrDefault(value, DEFAULT_MODEL_ID),
                    settings -> settings.modelId)
            .documentation("Model used when ApplyModel is enabled. Inheritance: missing nested key inherits parent value.")
            .add()
            .build();

    private static final BuilderCodec<InputSettings> INPUT_CODEC = BuilderCodec.builder(
            InputSettings.class,
            InputSettings::new
    )
            .<Double>append(new KeyedCodec<>("IntentTimeoutMs", Codec.DOUBLE),
                    (settings, value) -> settings.intentTimeoutMs = positiveOrDefault(value, 250.0),
                    settings -> settings.intentTimeoutMs)
            .documentation("Milliseconds a queued boost or launch release stays valid. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("ForwardDeadzone", Codec.DOUBLE),
                    (settings, value) -> settings.forwardDeadzone = clamp01(value, 0.25),
                    settings -> settings.forwardDeadzone)
            .documentation("Absolute forward-axis threshold for W/S intent. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("StrafeDeadzone", Codec.DOUBLE),
                    (settings, value) -> settings.strafeDeadzone = clamp01(value, 0.25),
                    settings -> settings.strafeDeadzone)
            .documentation("Absolute strafe-axis threshold for future A/D tuning. Inheritance: missing nested key inherits parent value.")
            .add()
            .build();

    private static final BuilderCodec<MovementSettings> MOVEMENT_CODEC =
            TwAvatarFlightMovementCodec.create();
    private static final BuilderCodec<JumpSettings> JUMP_CODEC = BuilderCodec.builder(
            JumpSettings.class,
            JumpSettings::new
    )
            .<Double>append(new KeyedCodec<>("UpwardImpulse", Codec.DOUBLE),
                    (settings, value) -> settings.upwardImpulse = nonNegativeOrDefault(value, 7.0),
                    settings -> settings.upwardImpulse)
            .documentation("Vertical impulse applied by jump/flap. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("CooldownSeconds", Codec.DOUBLE),
                    (settings, value) -> settings.cooldownSeconds = positiveOrDefault(value, 0.75),
                    settings -> settings.cooldownSeconds)
            .documentation("Seconds between jump/flap impulses, including held jump repeats. Inheritance: missing nested key inherits parent value.")
            .add()
            .build();

    private static final BuilderCodec<BoostSettings> BOOST_CODEC = BuilderCodec.builder(
            BoostSettings.class,
            BoostSettings::new
    )
            .<Double>append(new KeyedCodec<>("ForwardImpulse", Codec.DOUBLE),
                    (settings, value) -> settings.forwardImpulse = nonNegativeOrDefault(value, 7.0),
                    settings -> settings.forwardImpulse)
            .documentation("Forward velocity impulse applied by sprint/shift. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("CooldownSeconds", Codec.DOUBLE),
                    (settings, value) -> settings.cooldownSeconds = positiveOrDefault(value, 1.0),
                    settings -> settings.cooldownSeconds)
            .documentation("Seconds between sprint/shift boosts. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("DurationSeconds", Codec.DOUBLE),
                    (settings, value) -> settings.durationSeconds = positiveOrDefault(value, 0.45),
                    settings -> settings.durationSeconds)
            .documentation("Seconds a detected sprint/shift pulse remains an active forward boost. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Boolean>append(new KeyedCodec<>("Directional", Codec.BOOLEAN),
                    (settings, value) -> settings.directional = value == null || value,
                    settings -> settings.directional)
            .documentation("Whether boost impulse follows look pitch instead of applying only forward speed. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("UpwardPitchLiftMultiplier", Codec.DOUBLE),
                    (settings, value) -> settings.upwardPitchLiftMultiplier = nonNegativeOrDefault(value, 0.45),
                    settings -> settings.upwardPitchLiftMultiplier)
            .documentation("Multiplier applied to upward directional boost lift before cap. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("UpwardPitchLiftCap", Codec.DOUBLE),
                    (settings, value) -> settings.upwardPitchLiftCap = nonNegativeOrDefault(value, 3.0),
                    settings -> settings.upwardPitchLiftCap)
            .documentation("Maximum upward vertical impulse from directional boost. Inheritance: missing nested key inherits parent value.")
            .add()
            .build();

    private static final BuilderCodec<VigourSettings> VIGOUR_CODEC = BuilderCodec.builder(
            VigourSettings.class,
            VigourSettings::new
    )
            .<Boolean>append(new KeyedCodec<>("Enabled", Codec.BOOLEAN),
                    (settings, value) -> settings.enabled = value == null || value,
                    settings -> settings.enabled)
            .documentation("Whether avatar flight vigour spending and recharge are enabled. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("MaxCharges", Codec.DOUBLE),
                    (settings, value) -> settings.maxCharges = nonNegativeOrDefault(value, 6.0),
                    settings -> settings.maxCharges)
            .documentation("Maximum vigour charges available for avatar flight actions. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("UpwardFlapCost", Codec.DOUBLE),
                    (settings, value) -> settings.upwardFlapCost = nonNegativeOrDefault(value, 1.0),
                    settings -> settings.upwardFlapCost)
            .documentation("Vigour charges spent by an upward flap. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("ForwardBoostCost", Codec.DOUBLE),
                    (settings, value) -> settings.forwardBoostCost = nonNegativeOrDefault(value, 1.0),
                    settings -> settings.forwardBoostCost)
            .documentation("Vigour charges spent by a forward boost. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("GroundedRechargeSecondsPerCharge", Codec.DOUBLE),
                    (settings, value) -> settings.groundedRechargeSecondsPerCharge = positiveOrDefault(value, 4.0),
                    settings -> settings.groundedRechargeSecondsPerCharge)
            .documentation("Grounded recharge seconds required for each vigour charge. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("FastFlightRechargeSecondsPerCharge", Codec.DOUBLE),
                    (settings, value) -> settings.fastFlightRechargeSecondsPerCharge = positiveOrDefault(value, 8.0),
                    settings -> settings.fastFlightRechargeSecondsPerCharge)
            .documentation("Fast-flight recharge seconds required for each vigour charge while above the configured speed ratio. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("FastFlightRechargeSpeedRatio", Codec.DOUBLE),
                    (settings, value) -> settings.fastFlightRechargeSpeedRatio = clamp01(value, 0.80),
                    settings -> settings.fastFlightRechargeSpeedRatio)
            .documentation("Normalized sustainable glide-speed ratio that activates the fast-flight animation and airborne vigour recharge. Clamped to 0..1. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("RechargeDelayAfterSpendSeconds", Codec.DOUBLE),
                    (settings, value) -> settings.rechargeDelayAfterSpendSeconds = nonNegativeOrDefault(value, 0.75),
                    settings -> settings.rechargeDelayAfterSpendSeconds)
            .documentation("Recharge delay after spending vigour. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Boolean>append(new KeyedCodec<>("HudEnabled", Codec.BOOLEAN),
                    (settings, value) -> settings.hudEnabled = value == null || value,
                    settings -> settings.hudEnabled)
            .documentation("Whether avatar flight sends vigour HUD updates. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("HudResendIntervalMs", Codec.DOUBLE),
                    (settings, value) -> settings.hudResendIntervalMs = positiveOrDefault(value, 100.0),
                    settings -> settings.hudResendIntervalMs)
            .documentation("Minimum milliseconds between changed vigour HUD updates; unchanged state is not resent. Inheritance: missing nested key inherits parent value.")
            .add()
            .build();

    private static final BuilderCodec<RiderVisualSettings> RIDER_VISUAL_CODEC = BuilderCodec.builder(
            RiderVisualSettings.class,
            RiderVisualSettings::new
    )
            .<Boolean>append(new KeyedCodec<>("ShowRider", Codec.BOOLEAN),
                    (settings, value) -> settings.showRider = value != null && value,
                    settings -> settings.showRider)
            .documentation("Whether a stand-in copy of the rider is drawn on the flight model. Needs Model.ApplyModel. Disabled by default. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Boolean>append(new KeyedCodec<>("IncludeAppearanceAttachments", Codec.BOOLEAN),
                    (settings, value) -> settings.includeAppearanceAttachments = value != null && value,
                    settings -> settings.includeAppearanceAttachments)
            .documentation("Whether the stand-in rider includes skin, cosmetic, and equipment attachments in addition to its body model. Enabled by default; disable only when an integration intentionally needs a body-only rider. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("SeatOffsetX", Codec.DOUBLE),
                    (settings, value) -> settings.seatOffsetX = finiteOrDefault(value, 0.0),
                    settings -> settings.seatOffsetX)
            .documentation("Seat offset X from the creature's origin, for the rider and the stand-in rider. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("SeatOffsetY", Codec.DOUBLE),
                    (settings, value) -> settings.seatOffsetY = finiteOrDefault(value, 1.35),
                    settings -> settings.seatOffsetY)
            .documentation("Seat offset Y from the creature's origin, for the rider and the stand-in rider. Inheritance: missing nested key inherits parent value.")
            .add()
            .<Double>append(new KeyedCodec<>("SeatOffsetZ", Codec.DOUBLE),
                    (settings, value) -> settings.seatOffsetZ = finiteOrDefault(value, -0.25),
                    settings -> settings.seatOffsetZ)
            .documentation("Seat offset Z from the creature's origin, for the rider and the stand-in rider. Inheritance: missing nested key inherits parent value.")
            .add()
            .build();

    private static final BuilderCodec<DebugSettings> DEBUG_CODEC = BuilderCodec.builder(
            DebugSettings.class,
            DebugSettings::new
    )
            .<Boolean>append(new KeyedCodec<>("LogControllerTicks", Codec.BOOLEAN),
                    (settings, value) -> settings.logControllerTicks = value != null && value,
                    settings -> settings.logControllerTicks)
            .documentation("Verbose throttled controller diagnostics. Inheritance: missing nested key inherits parent value.")
            .add()
            .build();

    private static final MapCodec<AvatarFlightCombatAbilitySettings,
            Map<String, AvatarFlightCombatAbilitySettings>> COMBAT_ABILITIES_CODEC =
            new MapCodec<>(AvatarFlightCombatAbilitySettings.CODEC, HashMap::new);

    public static final AssetBuilderCodec<String, TwAvatarFlightConfig> CODEC = AssetBuilderCodec.builder(
            TwAvatarFlightConfig.class,
            TwAvatarFlightConfig::new,
            Codec.STRING,
            (asset, id) -> asset.id = id,
            asset -> asset.id,
            (asset, data) -> asset.data = data,
            asset -> asset.data
    )
            .documentation("Flight tuning for a ridden companion.")
            .<Boolean>append(new KeyedCodec<>("Enabled", Codec.BOOLEAN),
                    (asset, value) -> asset.enabled = value == null || value,
                    asset -> asset.enabled)
            .documentation("Enables this avatar-flight profile.")
            .add()
            .<Integer>append(new KeyedCodec<>("Priority", Codec.INTEGER),
                    (asset, value) -> asset.priority = value == null ? 0 : value,
                    asset -> asset.priority)
            .documentation("Priority used when no explicit config id is requested; higher values win.")
            .add()
            .<ModelSettings>append(new KeyedCodec<>("Model", MODEL_CODEC),
                    (asset, value) -> asset.model = value == null ? new ModelSettings() : value,
                    asset -> asset.model)
            .documentation("Avatar model settings. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<InputSettings>append(new KeyedCodec<>("Input", INPUT_CODEC),
                    (asset, value) -> asset.input = value == null ? new InputSettings() : value,
                    asset -> asset.input)
            .documentation("Packet-derived input interpretation. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<MovementSettings>append(new KeyedCodec<>("Movement", MOVEMENT_CODEC),
                    (asset, value) -> asset.movement = value == null ? new MovementSettings() : value,
                    asset -> asset.movement)
            .documentation("Avatar flight movement values. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<AvatarFlightCurveSettings>append(new KeyedCodec<>("Curve", AvatarFlightCurveSettings.CODEC),
                    (asset, value) -> asset.curve = value == null ? new AvatarFlightCurveSettings() : value,
                    asset -> asset.curve)
            .documentation("Avatar flight pitch-load curve values. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<JumpSettings>append(new KeyedCodec<>("Jump", JUMP_CODEC),
                    (asset, value) -> asset.jump = value == null ? new JumpSettings() : value,
                    asset -> asset.jump)
            .documentation("Cooldown-gated upward jump/flap values. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<BoostSettings>append(new KeyedCodec<>("Boost", BOOST_CODEC),
                    (asset, value) -> asset.boost = value == null ? new BoostSettings() : value,
                    asset -> asset.boost)
            .documentation("Sprint/shift forward boost values. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<AvatarFlightLaunchSettings>append(new KeyedCodec<>("Launch", AvatarFlightLaunchSettings.CODEC),
                    (asset, value) -> asset.launch = value == null ? new AvatarFlightLaunchSettings() : value,
                    asset -> asset.launch)
            .documentation("Charged avatar launch input and impulse values. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<AvatarFlightVfxSettings>append(new KeyedCodec<>("Vfx", AvatarFlightVfxSettings.CODEC),
                    (asset, value) -> asset.vfx = value == null ? new AvatarFlightVfxSettings() : value,
                    asset -> asset.vfx)
            .documentation("Avatar-flight particle presentation. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<AvatarFlightAudioSettings>append(new KeyedCodec<>("Audio", AvatarFlightAudioSettings.CODEC),
                    (asset, value) -> asset.audio = value == null ? new AvatarFlightAudioSettings() : value,
                    asset -> asset.audio)
            .documentation("Avatar-flight launch audio presentation. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<AvatarFlightTrailSettings>append(new KeyedCodec<>("Trails", AvatarFlightTrailSettings.CODEC),
                    (asset, value) -> asset.trails = value == null ? new AvatarFlightTrailSettings() : value,
                    asset -> asset.trails)
            .documentation("Interaction-authored avatar-flight model trails. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<VigourSettings>append(new KeyedCodec<>("Vigour", VIGOUR_CODEC),
                    (asset, value) -> asset.vigour = value == null ? new VigourSettings() : value,
                    asset -> asset.vigour)
            .documentation("Vigour charge costs, recharge rates, and HUD values. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<RiderVisualSettings>append(new KeyedCodec<>("RiderVisual", RIDER_VISUAL_CODEC),
                    (asset, value) -> asset.riderVisual = value == null ? new RiderVisualSettings() : value,
                    asset -> asset.riderVisual)
            .documentation("Avatar-flight rider visual and transformed-owner equipment visibility settings. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<AvatarFlightMountingSettings>append(new KeyedCodec<>("Mounting", AvatarFlightMountingSettings.CODEC),
                    (asset, value) -> asset.mounting = value == null ? new AvatarFlightMountingSettings() : value,
                    asset -> asset.mounting)
            .documentation("NPC-backed mounting and voluntary dismount settings. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<AvatarFlightHybridSettings>append(new KeyedCodec<>("Hybrid", AvatarFlightHybridSettings.CODEC),
                    (asset, value) -> asset.hybrid = value == null ? new AvatarFlightHybridSettings() : value,
                    asset -> asset.hybrid)
            .documentation("Hybrid-mode camera and body steering. Used only when Mode is Hybrid. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<DebugSettings>append(new KeyedCodec<>("Debug", DEBUG_CODEC),
                    (asset, value) -> asset.debug = value == null ? new DebugSettings() : value,
                    asset -> asset.debug)
            .documentation("Avatar-flight diagnostics. Inheritance: omitted section inherits; explicit nested keys override missing nested keys.")
            .add()
            .<Map<String, AvatarFlightCombatAbilitySettings>>append(
                    new KeyedCodec<>("CombatAbilities", COMBAT_ABILITIES_CODEC),
                    (asset, value) -> asset.combatAbilities = immutableCombatAbilities(value),
                    asset -> asset.combatAbilities)
            .documentation("Combat abilities keyed by Ability2 or Ability3. Inheritance: explicit map replaces parent map (no merge); omitted map inherits parent map.")
            .add()
            .build();

    private AssetExtraInfo.Data data;
    private String id;
    boolean enabled = true;
    int priority;
    ModelSettings model = new ModelSettings();
    InputSettings input = new InputSettings();
    MovementSettings movement = new MovementSettings();
    AvatarFlightCurveSettings curve = new AvatarFlightCurveSettings();
    JumpSettings jump = new JumpSettings();
    BoostSettings boost = new BoostSettings();
    AvatarFlightLaunchSettings launch = new AvatarFlightLaunchSettings();
    AvatarFlightVfxSettings vfx = new AvatarFlightVfxSettings();
    AvatarFlightAudioSettings audio = new AvatarFlightAudioSettings();
    AvatarFlightTrailSettings trails = new AvatarFlightTrailSettings();
    VigourSettings vigour = new VigourSettings();
    RiderVisualSettings riderVisual = new RiderVisualSettings();
    AvatarFlightMountingSettings mounting = new AvatarFlightMountingSettings();
    AvatarFlightHybridSettings hybrid = new AvatarFlightHybridSettings();
    DebugSettings debug = new DebugSettings();
    Map<String, AvatarFlightCombatAbilitySettings> combatAbilities = Map.of();

    protected TwAvatarFlightConfig() {
    }

    @Nullable
    public static AssetStore<String, TwAvatarFlightConfig, DefaultAssetMap<String, TwAvatarFlightConfig>> getAssetStore() {
        return TwAvatarFlightConfigRegistry.getAssetStore();
    }

    @Nullable
    public static DefaultAssetMap<String, TwAvatarFlightConfig> getAssetMap() {
        return TwAvatarFlightConfigRegistry.getAssetMap();
    }

    public static void clearCache() {
        TwAvatarFlightConfigRegistry.clearCache();
    }

    @Nonnull
    public static TwAvatarFlightConfig resolveActive() {
        return TwAvatarFlightConfigRegistry.resolveActive();
    }

    @Nonnull
    public static TwAvatarFlightConfig resolve(@Nullable String configId) {
        return TwAvatarFlightConfigRegistry.resolve(configId);
    }

    @Nonnull
    public static TwAvatarFlightConfig defaultConfig() {
        return new TwAvatarFlightConfig();
    }

    @Override
    @Nullable
    public String getParentIdForFallback() {
        if (data == null || data.getParentKey() == null) {
            return null;
        }
        String parentId = data.getParentKey().toString();
        return parentId == null || parentId.isBlank() ? null : parentId;
    }

    @Override
    public void inheritMissingTopLevelFrom(@Nonnull TwAvatarFlightConfig parent,
                                           @Nonnull Set<String> explicitTopLevelKeys) {
        inheritMissingTopLevelFrom(parent, explicitTopLevelKeys, null);
    }

    @Override
    public void inheritMissingTopLevelFrom(@Nonnull TwAvatarFlightConfig parent,
                                           @Nonnull Set<String> explicitTopLevelKeys,
                                           @Nullable Map<String, Set<String>> explicitNestedKeysByTopLevel) {
        TwAvatarFlightConfigInheritance.inheritMissingFrom(
                this,
                parent,
                explicitTopLevelKeys,
                explicitNestedKeysByTopLevel
        );
    }

    public String getId() { return id; }
    public boolean isEnabled() { return enabled; }
    public int getPriority() { return priority; }
    public ModelSettings getModel() { return model == null ? new ModelSettings() : model; }
    public InputSettings getInput() { return input == null ? new InputSettings() : input; }
    public MovementSettings getMovement() { return movement == null ? new MovementSettings() : movement; }
    public AvatarFlightCurveSettings getCurve() { return curve == null ? new AvatarFlightCurveSettings() : curve; }
    public JumpSettings getJump() { return jump == null ? new JumpSettings() : jump; }
    public BoostSettings getBoost() { return boost == null ? new BoostSettings() : boost; }
    public AvatarFlightLaunchSettings getLaunch() { return launch == null ? new AvatarFlightLaunchSettings() : launch; }
    public AvatarFlightVfxSettings getVfx() { return vfx == null ? new AvatarFlightVfxSettings() : vfx; }
    public AvatarFlightAudioSettings getAudio() { return audio == null ? new AvatarFlightAudioSettings() : audio; }
    public AvatarFlightTrailSettings getTrails() {
        return trails == null ? new AvatarFlightTrailSettings() : trails;
    }
    public VigourSettings getVigour() { return vigour == null ? new VigourSettings() : vigour; }
    public RiderVisualSettings getRiderVisual() { return riderVisual == null ? new RiderVisualSettings() : riderVisual; }
    public AvatarFlightMountingSettings getMounting() {
        return mounting == null ? new AvatarFlightMountingSettings() : mounting;
    }
    public AvatarFlightHybridSettings getHybrid() {
        return hybrid == null ? new AvatarFlightHybridSettings() : hybrid;
    }

    public DebugSettings getDebug() { return debug == null ? new DebugSettings() : debug; }
    @Nonnull
    public Map<String, AvatarFlightCombatAbilitySettings> getCombatAbilities() {
        return immutableCombatAbilities(combatAbilities);
    }

    @Nullable
    public AvatarFlightCombatAbilitySettings getCombatAbility(@Nullable AvatarFlightCombatAbilitySlot slot) {
        if (slot == null || combatAbilities == null) return null;
        AvatarFlightCombatAbilitySettings settings = combatAbilities.get(slot.getSerializedKey());
        return settings != null && settings.isConfigured() ? settings : null;
    }

    private static String stringOrDefault(@Nullable String value, @Nonnull String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    @Nonnull
    private static Map<String, AvatarFlightCombatAbilitySettings> immutableCombatAbilities(
            @Nullable Map<String, AvatarFlightCombatAbilitySettings> values) {
        if (values == null || values.isEmpty()) return Map.of();
        HashMap<String, AvatarFlightCombatAbilitySettings> copy = new HashMap<>();
        for (Map.Entry<String, AvatarFlightCombatAbilitySettings> entry : values.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) copy.put(entry.getKey(), entry.getValue());
        }
        return copy.isEmpty() ? Map.of() : Map.copyOf(copy);
    }

    @Nonnull
    private static String blankOrTrim(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    private static double positiveOrDefault(@Nullable Double value, double fallback) {
        return value != null && Double.isFinite(value) && value > 0.0 ? value : fallback;
    }

    private static double nonNegativeOrDefault(@Nullable Double value, double fallback) {
        return value != null && Double.isFinite(value) && value >= 0.0 ? value : fallback;
    }

    private static double finiteOrDefault(@Nullable Double value, double fallback) {
        return value != null && Double.isFinite(value) ? value : fallback;
    }

    private static double clamp01(@Nullable Double value, double fallback) {
        double resolved = value != null && Double.isFinite(value) ? value : fallback;
        return Math.max(0.0, Math.min(1.0, resolved));
    }

    public static final class ModelSettings {
        boolean applyModel;
        String modelId = DEFAULT_MODEL_ID;

        public boolean isApplyModel() { return applyModel; }
        public String getModelId() { return modelId; }
    }

    public static final class InputSettings {
        double intentTimeoutMs = 750.0;
        double forwardDeadzone = 0.25;
        double strafeDeadzone = 0.25;

        public long getIntentTimeoutMs() { return Math.round(intentTimeoutMs); }
        public double getForwardDeadzone() { return forwardDeadzone; }
        public double getStrafeDeadzone() { return strafeDeadzone; }
    }

    public static final class MovementSettings {
        double groundedMoveSpeed = 8.0;
        double maxForwardSpeed = 14.0;
        double maxGlideSpeed = 15.0;
        double neutralGlideSpeed = 6.0;
        double neutralGlideAcceleration = 4.0;
        double neutralGlideDeceleration = 0.15;
        double glideStartKickSpeed = 1.5;
        double maxBackwardSpeed = 3.0;
        double backwardAcceleration = 8.0;
        double airbrakeDeceleration = 18.0;
        double hoverHorizontalDamping = 10.0;
        double hoverVerticalDamping = 8.0;
        double glideSinkSpeed = 1.0;
        double glideSinkAcceleration = 2.0;
        double stallSpeedThreshold = 8.0;
        double stallSinkSpeed = 5.0;
        double descendSpeed = 7.0;
        double maxFallSpeed = 14.0;
        double pitchUpLiftScale = 5.0;
        double pitchUpSpeedCost = 3.0;
        double pitchDownDiveScale = 5.0;
        double pitchDownSpeedGain = 3.0;

        public double getGroundedMoveSpeed() { return groundedMoveSpeed; }
        public double getMaxForwardSpeed() { return maxForwardSpeed; }
        public double getMaxGlideSpeed() { return Math.max(maxForwardSpeed, maxGlideSpeed); }
        public double getNeutralGlideSpeed() { return Math.max(0.0, Math.min(getMaxGlideSpeed(), neutralGlideSpeed)); }
        public double getNeutralGlideAcceleration() { return Math.max(0.0, neutralGlideAcceleration); }
        public double getNeutralGlideDeceleration() { return Math.max(0.0, neutralGlideDeceleration); }
        public double getGlideStartKickSpeed() {
            return Math.max(0.0, Math.min(getNeutralGlideSpeed(), glideStartKickSpeed));
        }
        public double getMaxBackwardSpeed() { return maxBackwardSpeed; }
        public double getBackwardAcceleration() { return backwardAcceleration; }
        public double getAirbrakeDeceleration() { return airbrakeDeceleration; }
        public double getHoverHorizontalDamping() { return hoverHorizontalDamping; }
        public double getHoverVerticalDamping() { return hoverVerticalDamping; }
        public double getGlideSinkSpeed() { return Math.max(0.0, glideSinkSpeed); }
        public double getGlideSinkAcceleration() { return Math.max(0.0, glideSinkAcceleration); }
        public double getStallSpeedThreshold() { return Math.max(0.0, stallSpeedThreshold); }
        public double getStallSinkSpeed() { return Math.max(getGlideSinkSpeed(), stallSinkSpeed); }
        public double getDescendSpeed() { return descendSpeed; }
        public double getMaxFallSpeed() { return maxFallSpeed; }
        public double getPitchUpLiftScale() { return pitchUpLiftScale; }
        public double getPitchUpSpeedCost() { return pitchUpSpeedCost; }
        public double getPitchDownDiveScale() { return pitchDownDiveScale; }
        public double getPitchDownSpeedGain() { return pitchDownSpeedGain; }
    }

    public static final class JumpSettings {
        double upwardImpulse = 7.0;
        double cooldownSeconds = 0.75;

        public double getUpwardImpulse() { return upwardImpulse; }
        public double getCooldownSeconds() { return cooldownSeconds; }
    }

    public static final class BoostSettings {
        double forwardImpulse = 7.0;
        double cooldownSeconds = 1.0;
        double durationSeconds = 0.45;
        boolean directional = true;
        double upwardPitchLiftMultiplier = 0.45;
        double upwardPitchLiftCap = 3.0;

        public double getForwardImpulse() { return forwardImpulse; }
        public double getCooldownSeconds() { return cooldownSeconds; }
        public double getDurationSeconds() { return durationSeconds; }
        public boolean isDirectional() { return directional; }
        public double getUpwardPitchLiftMultiplier() { return Math.max(0.0, upwardPitchLiftMultiplier); }
        public double getUpwardPitchLiftCap() { return Math.max(0.0, upwardPitchLiftCap); }
    }

    /** Vigour charge, recharge, and HUD tuning for avatar flight. */
    public static final class VigourSettings {
        boolean enabled = true;
        double maxCharges = 6.0;
        double upwardFlapCost = 1.0;
        double forwardBoostCost = 1.0;
        double groundedRechargeSecondsPerCharge = 4.0;
        double fastFlightRechargeSecondsPerCharge = 8.0;
        double fastFlightRechargeSpeedRatio = 0.80;
        double rechargeDelayAfterSpendSeconds = 0.75;
        boolean hudEnabled = true;
        double hudResendIntervalMs = 100.0;

        public boolean isEnabled() { return enabled; }
        public double getMaxCharges() { return maxCharges; }
        public double getUpwardFlapCost() { return upwardFlapCost; }
        public double getForwardBoostCost() { return forwardBoostCost; }
        public double getGroundedRechargeSecondsPerCharge() { return groundedRechargeSecondsPerCharge; }
        public double getFastFlightRechargeSecondsPerCharge() { return fastFlightRechargeSecondsPerCharge; }
        public double getFastFlightRechargeSpeedRatio() {
            return Math.max(0.0, Math.min(1.0, fastFlightRechargeSpeedRatio));
        }
        public double getRechargeDelayAfterSpendSeconds() { return rechargeDelayAfterSpendSeconds; }
        public boolean isHudEnabled() { return hudEnabled; }
        public long getHudResendIntervalMs() { return Math.round(Math.max(1.0, hudResendIntervalMs)); }
    }

    public static final class RiderVisualSettings {
        boolean showRider;
        boolean includeAppearanceAttachments = true;
        double seatOffsetX;
        double seatOffsetY = 1.35;
        double seatOffsetZ = -0.25;

        public boolean isShowRider() { return showRider; }
        public boolean isIncludeAppearanceAttachments() { return includeAppearanceAttachments; }
        public double getSeatOffsetX() { return seatOffsetX; }
        public double getSeatOffsetY() { return seatOffsetY; }
        public double getSeatOffsetZ() { return seatOffsetZ; }
    }

    public static final class DebugSettings {
        boolean logControllerTicks;

        public boolean isLogControllerTicks() { return logControllerTicks; }
    }
}
