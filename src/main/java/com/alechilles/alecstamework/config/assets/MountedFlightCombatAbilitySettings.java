package com.alechilles.alecstamework.config.assets;

import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Immutable-facing configuration for one mounted-flight combat ability interaction. */
public final class MountedFlightCombatAbilitySettings {
    public static final BuilderCodec<MountedFlightCombatAbilitySettings> CODEC = BuilderCodec.builder(
            MountedFlightCombatAbilitySettings.class,
            MountedFlightCombatAbilitySettings::new
    )
            .<String>append(new KeyedCodec<>("RootInteraction", Codec.STRING),
                    (settings, value) -> settings.rootInteraction = normalized(value),
                    settings -> settings.rootInteraction)
            .documentation("Root interaction to execute for this ability. Blank or omitted values disable the ability.")
            .add()
            .<String>append(new KeyedCodec<>("Glyph", Codec.STRING),
                    (settings, value) -> settings.glyph = normalized(value),
                    settings -> settings.glyph)
            .documentation("Fallback glyph text shown when no GlyphTexturePath is configured.")
            .add()
            .<String>append(new KeyedCodec<>("GlyphTexturePath", Codec.STRING),
                    (settings, value) -> settings.glyphTexturePath = normalized(value),
                    settings -> settings.glyphTexturePath)
            .documentation("Optional UI texture path for this glyph. It can display the HUD control without fallback text. "
                    + "Blank uses a bundled glyph texture or text fallback. "
                    + "CombatAbilities is a map: an explicit map replaces the parent map; an omitted map inherits it.")
            .add()
            .<Double>append(new KeyedCodec<>("CooldownSeconds", Codec.DOUBLE),
                    (settings, value) -> settings.cooldownSeconds = nonNegativeFinite(value),
                    settings -> settings.getCooldownSeconds())
            .documentation("Real-time cooldown in seconds for this ability slot. Zero or omitted disables the cooldown.")
            .add()
            .build();

    private String rootInteraction = "";
    private String glyph = "";
    private String glyphTexturePath = "";
    private double cooldownSeconds;

    @Nonnull
    public String getRootInteraction() { return normalized(rootInteraction); }

    @Nonnull
    public String getGlyph() { return normalized(glyph); }

    /** Returns the optional per-config UI texture path for this combat glyph. */
    @Nonnull
    public String getGlyphTexturePath() { return normalized(glyphTexturePath); }

    /** Returns the real-time cooldown for this ability slot, clamped to a usable value. */
    public double getCooldownSeconds() { return nonNegativeFinite(cooldownSeconds); }

    public boolean isConfigured() { return !getRootInteraction().isEmpty(); }

    @Nonnull
    private static String normalized(@Nullable String value) { return value == null ? "" : value.trim(); }

    private static double nonNegativeFinite(@Nullable Double value) {
        return value == null || !Double.isFinite(value) ? 0.0 : Math.max(0.0, value);
    }
}
