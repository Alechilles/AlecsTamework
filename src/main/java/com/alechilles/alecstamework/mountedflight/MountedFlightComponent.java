package com.alechilles.alecstamework.mountedflight;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.assets.MountedFlightCombatAbilitySlot;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Flight state of a rider: velocity, cooldowns, Vigour and effect timers.
 */
public final class MountedFlightComponent implements Component<EntityStore> {
    public static final BuilderCodec<MountedFlightComponent> CODEC = BuilderCodec.builder(
            MountedFlightComponent.class,
            MountedFlightComponent::new
    )
            .<String>append(new KeyedCodec<>("ConfigId", Codec.STRING),
                    MountedFlightComponent::setConfigId,
                    MountedFlightComponent::getConfigId)
            .add()
            .<String>append(new KeyedCodec<>("Mode", Codec.STRING),
                    MountedFlightComponent::setModeName,
                    MountedFlightComponent::getModeName)
            .add()
            .<Double>append(new KeyedCodec<>("VelocityX", Codec.DOUBLE),
                    MountedFlightComponent::setVelocityX,
                    MountedFlightComponent::getVelocityX)
            .add()
            .<Double>append(new KeyedCodec<>("VelocityY", Codec.DOUBLE),
                    MountedFlightComponent::setVelocityY,
                    MountedFlightComponent::getVelocityY)
            .add()
            .<Double>append(new KeyedCodec<>("VelocityZ", Codec.DOUBLE),
                    MountedFlightComponent::setVelocityZ,
                    MountedFlightComponent::getVelocityZ)
            .add()
            .<Double>append(new KeyedCodec<>("HudPitchRadians", Codec.DOUBLE),
                    MountedFlightComponent::setHudPitchRadians,
                    MountedFlightComponent::getHudPitchRadians)
            .add()
            .<Double>append(new KeyedCodec<>("HudTargetSpeedRatio", Codec.DOUBLE),
                    MountedFlightComponent::setHudTargetSpeedRatio,
                    MountedFlightComponent::getHudTargetSpeedRatio)
            .add()
            .<Double>append(new KeyedCodec<>("DiveLoad", Codec.DOUBLE),
                    MountedFlightComponent::setDiveLoad,
                    MountedFlightComponent::getDiveLoad)
            .add()
            .<Double>append(new KeyedCodec<>("ClimbLoad", Codec.DOUBLE),
                    MountedFlightComponent::setClimbLoad,
                    MountedFlightComponent::getClimbLoad)
            .add()
            .<Long>append(new KeyedCodec<>("NextJumpAtMs", Codec.LONG),
                    MountedFlightComponent::setNextJumpAtMs,
                    MountedFlightComponent::getNextJumpAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("NextBoostAtMs", Codec.LONG),
                    MountedFlightComponent::setNextBoostAtMs,
                    MountedFlightComponent::getNextBoostAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("NextLaunchAtMs", Codec.LONG),
                    MountedFlightComponent::setNextLaunchAtMs,
                    MountedFlightComponent::getNextLaunchAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("NextAbility2CombatAtMs", Codec.LONG),
                    MountedFlightComponent::setNextAbility2CombatAtMs,
                    MountedFlightComponent::getNextAbility2CombatAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("NextAbility3CombatAtMs", Codec.LONG),
                    MountedFlightComponent::setNextAbility3CombatAtMs,
                    MountedFlightComponent::getNextAbility3CombatAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("EnabledAtMs", Codec.LONG),
                    MountedFlightComponent::setEnabledAtMs,
                    MountedFlightComponent::getEnabledAtMs)
            .add()
            .<Double>append(new KeyedCodec<>("FlightXpQualifiedSeconds", Codec.DOUBLE),
                    MountedFlightComponent::setFlightXpQualifiedSeconds,
                    MountedFlightComponent::getFlightXpQualifiedSeconds)
            .add()
            .<Double>append(new KeyedCodec<>("FlightXpWindowAwardedXp", Codec.DOUBLE),
                    MountedFlightComponent::setFlightXpWindowAwardedXp,
                    MountedFlightComponent::getFlightXpWindowAwardedXp)
            .add()
            .<Long>append(new KeyedCodec<>("FlightXpWindowStartedAtMs", Codec.LONG),
                    MountedFlightComponent::setFlightXpWindowStartedAtMs,
                    MountedFlightComponent::getFlightXpWindowStartedAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("FlightXpLastSampleAtMs", Codec.LONG),
                    MountedFlightComponent::setFlightXpLastSampleAtMs,
                    MountedFlightComponent::getFlightXpLastSampleAtMs)
            .add()
            .<Double>append(new KeyedCodec<>("VigourCharges", Codec.DOUBLE),
                    MountedFlightComponent::setVigourCharges,
                    MountedFlightComponent::getVigourCharges)
            .add()
            .<Long>append(new KeyedCodec<>("LastVigourUpdateAtMs", Codec.LONG),
                    MountedFlightComponent::setLastVigourUpdateAtMs,
                    MountedFlightComponent::getLastVigourUpdateAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("VigourRechargeBlockedUntilMs", Codec.LONG),
                    MountedFlightComponent::setVigourRechargeBlockedUntilMs,
                    MountedFlightComponent::getVigourRechargeBlockedUntilMs)
            .add()
            .<String>append(new KeyedCodec<>("VigourRechargeMode", Codec.STRING),
                    MountedFlightComponent::setVigourRechargeMode,
                    MountedFlightComponent::getVigourRechargeMode)
            .add()
            .<String>append(new KeyedCodec<>("FlightFlapAudioMode", Codec.STRING),
                    MountedFlightComponent::setFlightFlapAudioMode,
                    MountedFlightComponent::getFlightFlapAudioMode)
            .add()
            .<Long>append(new KeyedCodec<>("NextFlightFlapAudioAtMs", Codec.LONG),
                    MountedFlightComponent::setNextFlightFlapAudioAtMs,
                    MountedFlightComponent::getNextFlightFlapAudioAtMs)
            .add()
            .<Boolean>append(new KeyedCodec<>("LaunchVfxOriginValid", Codec.BOOLEAN),
                    MountedFlightComponent::setLaunchVfxOriginValid,
                    MountedFlightComponent::isLaunchVfxOriginValid)
            .add()
            .<Double>append(new KeyedCodec<>("LaunchVfxOriginX", Codec.DOUBLE),
                    MountedFlightComponent::setLaunchVfxOriginX,
                    MountedFlightComponent::getLaunchVfxOriginX)
            .add()
            .<Double>append(new KeyedCodec<>("LaunchVfxOriginY", Codec.DOUBLE),
                    MountedFlightComponent::setLaunchVfxOriginY,
                    MountedFlightComponent::getLaunchVfxOriginY)
            .add()
            .<Double>append(new KeyedCodec<>("LaunchVfxOriginZ", Codec.DOUBLE),
                    MountedFlightComponent::setLaunchVfxOriginZ,
                    MountedFlightComponent::getLaunchVfxOriginZ)
            .add()
            .<Double>append(new KeyedCodec<>("LaunchVfxYawRadians", Codec.DOUBLE),
                    MountedFlightComponent::setLaunchVfxYawRadians,
                    MountedFlightComponent::getLaunchVfxYawRadians)
            .add()
            .<Long>append(new KeyedCodec<>("NextLaunchChargeVfxAtMs", Codec.LONG),
                    MountedFlightComponent::setNextLaunchChargeVfxAtMs,
                    MountedFlightComponent::getNextLaunchChargeVfxAtMs)
            .add()
            .<Long>append(new KeyedCodec<>("NextLaunchChargeAudioAtMs", Codec.LONG),
                    MountedFlightComponent::setNextLaunchChargeAudioAtMs,
                    MountedFlightComponent::getNextLaunchChargeAudioAtMs)
            .add()
            .<Boolean>append(new KeyedCodec<>("LaunchFullChargeAudioPlayed", Codec.BOOLEAN),
                    MountedFlightComponent::setLaunchFullChargeAudioPlayed,
                    MountedFlightComponent::isLaunchFullChargeAudioPlayed)
            .add()
            .<Integer>append(new KeyedCodec<>("FastGlideTrailChainId", Codec.INTEGER),
                    MountedFlightComponent::setFastGlideTrailChainId,
                    MountedFlightComponent::getFastGlideTrailChainId)
            .add()
            .<String>append(new KeyedCodec<>("ActiveTrailRootInteraction", Codec.STRING),
                    MountedFlightComponent::setActiveTrailRootInteraction,
                    MountedFlightComponent::getActiveTrailRootInteraction)
            .add()
            .<Long>append(new KeyedCodec<>("BurstTrailUntilMs", Codec.LONG),
                    MountedFlightComponent::setBurstTrailUntilMs,
                    MountedFlightComponent::getBurstTrailUntilMs)
            .add()
            .<Integer>append(new KeyedCodec<>("LockedHotbarSlot", Codec.INTEGER),
                    MountedFlightComponent::setLockedHotbarSlot,
                    MountedFlightComponent::getLockedHotbarSlot)
            .add()
            .<Integer>append(new KeyedCodec<>("PreviousUtilitySlot", Codec.INTEGER),
                    MountedFlightComponent::setPreviousUtilitySlot,
                    MountedFlightComponent::getPreviousUtilitySlot)
            .add()
            .build();

    private String configId = "";
    private MountedFlightMode mode = MountedFlightMode.GROUNDED;
    private double velocityX;
    private double velocityY;
    private double velocityZ;
    private double hudPitchRadians;
    private double hudTargetSpeedRatio;
    private double diveLoad;
    private double climbLoad;
    private long nextJumpAtMs;
    private long nextBoostAtMs;
    private long nextLaunchAtMs;
    private long nextAbility2CombatAtMs;
    private long nextAbility3CombatAtMs;
    private long enabledAtMs;
    private double flightXpQualifiedSeconds;
    private double flightXpWindowAwardedXp;
    private long flightXpWindowStartedAtMs;
    private long flightXpLastSampleAtMs;
    private double vigourCharges;
    private long lastVigourUpdateAtMs;
    private long vigourRechargeBlockedUntilMs;
    private String vigourRechargeMode = MountedFlightVigourService.RechargeMode.NONE.name();
    private String flightFlapAudioMode = "";
    private long nextFlightFlapAudioAtMs;
    private boolean launchVfxOriginValid;
    private double launchVfxOriginX;
    private double launchVfxOriginY;
    private double launchVfxOriginZ;
    private double launchVfxYawRadians;
    private long nextLaunchChargeVfxAtMs;
    private long nextLaunchChargeAudioAtMs;
    private boolean launchFullChargeAudioPlayed;
    private int fastGlideTrailChainId;
    private String activeTrailRootInteraction = "";
    private long burstTrailUntilMs;
    private int lockedHotbarSlot = MountedFlightInventoryGuardService.NO_SLOT_CAPTURED;
    private int previousUtilitySlot = MountedFlightInventoryGuardService.NO_SLOT_CAPTURED;
    private boolean standInShown;

    public MountedFlightComponent() {
    }

    public MountedFlightComponent(@Nullable String configId, long enabledAtMs) {
        setConfigId(configId);
        this.enabledAtMs = enabledAtMs;
    }

    @Nullable
    public static ComponentType<EntityStore, MountedFlightComponent> getComponentType() {
        Tamework instance = Tamework.getInstance();
        return instance == null ? null : instance.getMountedFlightComponentType();
    }

    @Nonnull
    public String getConfigId() {
        return configId == null ? "" : configId;
    }

    public void setConfigId(@Nullable String configId) {
        this.configId = configId == null || configId.isBlank() ? "" : configId.trim();
    }

    @Nonnull
    public MountedFlightMode getMode() {
        return mode == null ? MountedFlightMode.GROUNDED : mode;
    }

    public void setMode(@Nullable MountedFlightMode mode) {
        this.mode = mode == null ? MountedFlightMode.GROUNDED : mode;
    }

    @Nonnull
    public String getModeName() {
        return getMode().name();
    }

    public void setModeName(@Nullable String value) {
        if (value == null || value.isBlank()) {
            mode = MountedFlightMode.GROUNDED;
            return;
        }
        try {
            mode = MountedFlightMode.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            mode = MountedFlightMode.GROUNDED;
        }
    }

    public double getVelocityX() {
        return velocityX;
    }

    public void setVelocityX(@Nullable Double velocityX) {
        this.velocityX = finiteOrZero(velocityX);
    }

    public double getVelocityY() {
        return velocityY;
    }

    public void setVelocityY(@Nullable Double velocityY) {
        this.velocityY = finiteOrZero(velocityY);
    }

    public double getVelocityZ() {
        return velocityZ;
    }

    public void setVelocityZ(@Nullable Double velocityZ) {
        this.velocityZ = finiteOrZero(velocityZ);
    }

    public double getHudPitchRadians() {
        return finiteOrZero(hudPitchRadians);
    }

    public void setHudPitchRadians(@Nullable Double hudPitchRadians) {
        this.hudPitchRadians = finiteOrZero(hudPitchRadians);
    }

    public double getHudTargetSpeedRatio() {
        return clamp01(finiteOrZero(hudTargetSpeedRatio));
    }

    public void setHudTargetSpeedRatio(@Nullable Double hudTargetSpeedRatio) {
        this.hudTargetSpeedRatio = clamp01(finiteOrZero(hudTargetSpeedRatio));
    }

    public double getDiveLoad() {
        return clamp01(finiteOrZero(diveLoad));
    }

    public void setDiveLoad(@Nullable Double diveLoad) {
        this.diveLoad = clamp01(finiteOrZero(diveLoad));
    }

    public double getClimbLoad() {
        return clamp01(finiteOrZero(climbLoad));
    }

    public void setClimbLoad(@Nullable Double climbLoad) {
        this.climbLoad = clamp01(finiteOrZero(climbLoad));
    }

    public long getNextJumpAtMs() {
        return nextJumpAtMs;
    }

    public void setNextJumpAtMs(@Nullable Long nextJumpAtMs) {
        this.nextJumpAtMs = nextJumpAtMs == null ? 0L : nextJumpAtMs;
    }

    public long getNextBoostAtMs() {
        return nextBoostAtMs;
    }

    public void setNextBoostAtMs(@Nullable Long nextBoostAtMs) {
        this.nextBoostAtMs = nextBoostAtMs == null ? 0L : nextBoostAtMs;
    }

    public long getNextLaunchAtMs() {
        return nextLaunchAtMs;
    }

    public void setNextLaunchAtMs(@Nullable Long nextLaunchAtMs) {
        this.nextLaunchAtMs = nextLaunchAtMs == null ? 0L : nextLaunchAtMs;
    }

    public long getNextAbility2CombatAtMs() { return nextAbility2CombatAtMs; }
    public void setNextAbility2CombatAtMs(@Nullable Long value) { nextAbility2CombatAtMs = value == null ? 0L : value; }

    public long getNextAbility3CombatAtMs() { return nextAbility3CombatAtMs; }
    public void setNextAbility3CombatAtMs(@Nullable Long value) { nextAbility3CombatAtMs = value == null ? 0L : value; }

    /** Atomically reserves one mounted-flight combat slot until its configured cooldown expires. */
    public boolean tryStartCombatAbilityCooldown(@Nullable MountedFlightCombatAbilitySlot slot,
                                                 long nowMs,
                                                 double cooldownSeconds) {
        if (slot == null) return false;
        long nextAvailableAtMs = slot == MountedFlightCombatAbilitySlot.ABILITY_2
                ? nextAbility2CombatAtMs : nextAbility3CombatAtMs;
        if (nowMs < nextAvailableAtMs) return false;

        long cooldownMs = Math.round(Math.max(0.0, Double.isFinite(cooldownSeconds) ? cooldownSeconds : 0.0) * 1000.0);
        if (slot == MountedFlightCombatAbilitySlot.ABILITY_2) nextAbility2CombatAtMs = nowMs + cooldownMs;
        else nextAbility3CombatAtMs = nowMs + cooldownMs;
        return true;
    }

    public long getEnabledAtMs() {
        return enabledAtMs;
    }

    public void setEnabledAtMs(@Nullable Long enabledAtMs) {
        this.enabledAtMs = enabledAtMs == null ? 0L : enabledAtMs;
    }

    public double getFlightXpQualifiedSeconds() { return finiteOrZero(flightXpQualifiedSeconds); }
    public void setFlightXpQualifiedSeconds(@Nullable Double value) {
        flightXpQualifiedSeconds = finiteOrZero(value);
    }
    public double getFlightXpWindowAwardedXp() { return finiteOrZero(flightXpWindowAwardedXp); }
    public void setFlightXpWindowAwardedXp(@Nullable Double value) {
        flightXpWindowAwardedXp = finiteOrZero(value);
    }
    public long getFlightXpWindowStartedAtMs() { return flightXpWindowStartedAtMs; }
    public void setFlightXpWindowStartedAtMs(@Nullable Long value) {
        flightXpWindowStartedAtMs = value == null ? 0L : value;
    }
    public long getFlightXpLastSampleAtMs() { return flightXpLastSampleAtMs; }
    public void setFlightXpLastSampleAtMs(@Nullable Long value) {
        flightXpLastSampleAtMs = value == null ? 0L : value;
    }

    public double getVigourCharges() {
        return finiteOrZero(vigourCharges);
    }

    public void setVigourCharges(@Nullable Double vigourCharges) {
        this.vigourCharges = finiteOrZero(vigourCharges);
    }

    public long getLastVigourUpdateAtMs() {
        return lastVigourUpdateAtMs;
    }

    public void setLastVigourUpdateAtMs(@Nullable Long lastVigourUpdateAtMs) {
        this.lastVigourUpdateAtMs = lastVigourUpdateAtMs == null ? 0L : lastVigourUpdateAtMs;
    }

    public long getVigourRechargeBlockedUntilMs() {
        return vigourRechargeBlockedUntilMs;
    }

    public void setVigourRechargeBlockedUntilMs(@Nullable Long vigourRechargeBlockedUntilMs) {
        this.vigourRechargeBlockedUntilMs = vigourRechargeBlockedUntilMs == null ? 0L : vigourRechargeBlockedUntilMs;
    }

    @Nonnull
    public String getVigourRechargeMode() {
        return vigourRechargeMode == null || vigourRechargeMode.isBlank()
                ? MountedFlightVigourService.RechargeMode.NONE.name()
                : vigourRechargeMode;
    }

    public void setVigourRechargeMode(@Nullable String vigourRechargeMode) {
        if (vigourRechargeMode == null || vigourRechargeMode.isBlank()) {
            this.vigourRechargeMode = MountedFlightVigourService.RechargeMode.NONE.name();
            return;
        }
        String normalized = vigourRechargeMode.trim().toUpperCase(java.util.Locale.ROOT);
        for (MountedFlightVigourService.RechargeMode mode : MountedFlightVigourService.RechargeMode.values()) {
            if (mode.name().equals(normalized)) {
                this.vigourRechargeMode = normalized;
                return;
            }
        }
        this.vigourRechargeMode = MountedFlightVigourService.RechargeMode.NONE.name();
    }

    @Nonnull
    public String getFlightFlapAudioMode() {
        return flightFlapAudioMode == null ? "" : flightFlapAudioMode;
    }

    public void setFlightFlapAudioMode(@Nullable String flightFlapAudioMode) {
        this.flightFlapAudioMode = flightFlapAudioMode == null ? "" : flightFlapAudioMode.trim();
    }

    public long getNextFlightFlapAudioAtMs() {
        return nextFlightFlapAudioAtMs;
    }

    public void setNextFlightFlapAudioAtMs(@Nullable Long nextFlightFlapAudioAtMs) {
        this.nextFlightFlapAudioAtMs = nextFlightFlapAudioAtMs == null ? 0L : nextFlightFlapAudioAtMs;
    }

    public boolean isLaunchVfxOriginValid() { return launchVfxOriginValid; }
    public void setLaunchVfxOriginValid(@Nullable Boolean value) { launchVfxOriginValid = value != null && value; }
    public double getLaunchVfxOriginX() { return finiteOrZero(launchVfxOriginX); }
    public void setLaunchVfxOriginX(@Nullable Double value) { launchVfxOriginX = finiteOrZero(value); }
    public double getLaunchVfxOriginY() { return finiteOrZero(launchVfxOriginY); }
    public void setLaunchVfxOriginY(@Nullable Double value) { launchVfxOriginY = finiteOrZero(value); }
    public double getLaunchVfxOriginZ() { return finiteOrZero(launchVfxOriginZ); }
    public void setLaunchVfxOriginZ(@Nullable Double value) { launchVfxOriginZ = finiteOrZero(value); }
    public double getLaunchVfxYawRadians() { return finiteOrZero(launchVfxYawRadians); }
    public void setLaunchVfxYawRadians(@Nullable Double value) { launchVfxYawRadians = finiteOrZero(value); }
    public long getNextLaunchChargeVfxAtMs() { return nextLaunchChargeVfxAtMs; }
    public void setNextLaunchChargeVfxAtMs(@Nullable Long value) { nextLaunchChargeVfxAtMs = value == null ? 0L : value; }
    public long getNextLaunchChargeAudioAtMs() { return nextLaunchChargeAudioAtMs; }
    public void setNextLaunchChargeAudioAtMs(@Nullable Long value) { nextLaunchChargeAudioAtMs = value == null ? 0L : value; }
    public boolean isLaunchFullChargeAudioPlayed() { return launchFullChargeAudioPlayed; }
    public void setLaunchFullChargeAudioPlayed(@Nullable Boolean value) { launchFullChargeAudioPlayed = value != null && value; }
    public int getFastGlideTrailChainId() { return fastGlideTrailChainId; }
    public void setFastGlideTrailChainId(@Nullable Integer value) { fastGlideTrailChainId = value == null ? 0 : value; }
    @Nonnull
    public String getActiveTrailRootInteraction() {
        return activeTrailRootInteraction == null ? "" : activeTrailRootInteraction;
    }
    public void setActiveTrailRootInteraction(@Nullable String value) {
        activeTrailRootInteraction = value == null ? "" : value.trim();
    }
    public long getBurstTrailUntilMs() { return burstTrailUntilMs; }
    public void setBurstTrailUntilMs(@Nullable Long value) { burstTrailUntilMs = value == null ? 0L : value; }
    public int getLockedHotbarSlot() { return lockedHotbarSlot; }
    public void setLockedHotbarSlot(@Nullable Integer value) {
        lockedHotbarSlot = value == null ? MountedFlightInventoryGuardService.NO_SLOT_CAPTURED : value;
    }
    public int getPreviousUtilitySlot() { return previousUtilitySlot; }
    public void setPreviousUtilitySlot(@Nullable Integer value) {
        previousUtilitySlot = value == null ? MountedFlightInventoryGuardService.NO_SLOT_CAPTURED : value;
    }
    /**
     * True while the source NPC's model draws a stand-in for this rider, so the real
     * rider is hidden from other viewers. Not saved: after a restart the rider is visible until
     * recovery ends the flight.
     */
    public boolean isStandInShown() { return standInShown; }
    public void setStandInShown(boolean value) { standInShown = value; }
    public void captureLaunchVfxOrigin(double x, double y, double z, double yawRadians) {
        launchVfxOriginValid = true;
        launchVfxOriginX = finiteOrZero(x);
        launchVfxOriginY = finiteOrZero(y);
        launchVfxOriginZ = finiteOrZero(z);
        launchVfxYawRadians = finiteOrZero(yawRadians);
    }

    public void clearLaunchVfxState() {
        launchVfxOriginValid = false;
        launchVfxOriginX = 0.0;
        launchVfxOriginY = 0.0;
        launchVfxOriginZ = 0.0;
        launchVfxYawRadians = 0.0;
        nextLaunchChargeVfxAtMs = 0L;
    }

    public void clearLaunchAudioState() {
        nextLaunchChargeAudioAtMs = 0L;
        launchFullChargeAudioPlayed = false;
    }

    public void setVelocity(double x, double y, double z) {
        velocityX = finiteOrZero(x);
        velocityY = finiteOrZero(y);
        velocityZ = finiteOrZero(z);
    }

    @Override
    public MountedFlightComponent clone() {
        MountedFlightComponent clone = new MountedFlightComponent(configId, enabledAtMs);
        clone.mode = getMode();
        clone.velocityX = velocityX;
        clone.velocityY = velocityY;
        clone.velocityZ = velocityZ;
        clone.hudPitchRadians = getHudPitchRadians();
        clone.hudTargetSpeedRatio = getHudTargetSpeedRatio();
        clone.diveLoad = getDiveLoad();
        clone.climbLoad = getClimbLoad();
        clone.nextJumpAtMs = nextJumpAtMs;
        clone.nextBoostAtMs = nextBoostAtMs;
        clone.nextLaunchAtMs = nextLaunchAtMs;
        clone.nextAbility2CombatAtMs = nextAbility2CombatAtMs;
        clone.nextAbility3CombatAtMs = nextAbility3CombatAtMs;
        clone.flightXpQualifiedSeconds = getFlightXpQualifiedSeconds();
        clone.flightXpWindowAwardedXp = getFlightXpWindowAwardedXp();
        clone.flightXpWindowStartedAtMs = flightXpWindowStartedAtMs;
        clone.flightXpLastSampleAtMs = flightXpLastSampleAtMs;
        clone.vigourCharges = getVigourCharges();
        clone.lastVigourUpdateAtMs = lastVigourUpdateAtMs;
        clone.vigourRechargeBlockedUntilMs = vigourRechargeBlockedUntilMs;
        clone.vigourRechargeMode = getVigourRechargeMode();
        clone.flightFlapAudioMode = getFlightFlapAudioMode();
        clone.nextFlightFlapAudioAtMs = nextFlightFlapAudioAtMs;
        clone.launchVfxOriginValid = launchVfxOriginValid;
        clone.launchVfxOriginX = getLaunchVfxOriginX();
        clone.launchVfxOriginY = getLaunchVfxOriginY();
        clone.launchVfxOriginZ = getLaunchVfxOriginZ();
        clone.launchVfxYawRadians = getLaunchVfxYawRadians();
        clone.nextLaunchChargeVfxAtMs = nextLaunchChargeVfxAtMs;
        clone.nextLaunchChargeAudioAtMs = nextLaunchChargeAudioAtMs;
        clone.launchFullChargeAudioPlayed = launchFullChargeAudioPlayed;
        clone.fastGlideTrailChainId = fastGlideTrailChainId;
        clone.activeTrailRootInteraction = getActiveTrailRootInteraction();
        clone.burstTrailUntilMs = burstTrailUntilMs;
        clone.lockedHotbarSlot = lockedHotbarSlot;
        clone.previousUtilitySlot = previousUtilitySlot;
        clone.standInShown = standInShown;
        return clone;
    }

    private static double finiteOrZero(@Nullable Double value) {
        return value != null && Double.isFinite(value) ? value : 0.0;
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
