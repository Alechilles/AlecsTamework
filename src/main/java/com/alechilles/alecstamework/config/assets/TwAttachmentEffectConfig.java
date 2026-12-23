package com.alechilles.alecstamework.config.assets;

import com.hypixel.hytale.assetstore.AssetExtraInfo;
import com.hypixel.hytale.assetstore.AssetRegistry;
import com.hypixel.hytale.assetstore.AssetStore;
import com.hypixel.hytale.assetstore.codec.AssetBuilderCodec;
import com.hypixel.hytale.assetstore.map.DefaultAssetMap;
import com.hypixel.hytale.assetstore.map.JsonAssetWithMap;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.codecs.map.MapCodec;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Maps the values of one model attachment slot to entity effects that stay active on a tamed companion while the
 * value is selected. Stored under Server/Tamework/AttachmentEffects.
 *
 * <p>Every enabled config contributes, so separate packs can add equipment without replacing each other's configs.
 */
public final class TwAttachmentEffectConfig
        implements JsonAssetWithMap<String, DefaultAssetMap<String, TwAttachmentEffectConfig>>,
        TwParentFallbackAsset<TwAttachmentEffectConfig> {

    public static final AssetBuilderCodec<String, TwAttachmentEffectConfig> CODEC = AssetBuilderCodec.builder(
            TwAttachmentEffectConfig.class,
            TwAttachmentEffectConfig::new,
            Codec.STRING,
            (asset, id) -> asset.id = id,
            asset -> asset.id,
            (asset, data) -> asset.data = data,
            asset -> asset.data
    )
            .documentation("Applies entity effects to tamed companions while a model attachment is equipped.")
            .<Boolean>append(
                    new KeyedCodec<>("Enabled", Codec.BOOLEAN),
                    (asset, value) -> asset.enabled = value == null || value,
                    asset -> asset.enabled
            )
            .documentation("Turns this attachment effect config on or off. Inheritance: omitted inherits from the parent.")
            .add()
            .<String>append(
                    new KeyedCodec<>("Slot", Codec.STRING),
                    (asset, value) -> asset.slot = value,
                    asset -> asset.slot
            )
            .documentation("Model attachment slot this config reads. Inheritance: omitted inherits from the parent.")
            .add()
            .<Map<String, String>>append(
                    new KeyedCodec<>("Effects", MapCodec.STRING_HASH_MAP_CODEC),
                    (asset, value) -> asset.effects = value == null ? Map.of() : value,
                    asset -> asset.effects
            )
            .documentation("Map of attachment value to entity effect ID. Tamework adds and removes these effects itself, "
                    + "so use effects made only for this equipment. Inheritance: explicit maps replace the parent value.")
            .add()
            .build();

    private static AssetStore<String, TwAttachmentEffectConfig, DefaultAssetMap<String, TwAttachmentEffectConfig>>
            ASSET_STORE;
    private static final TwAssetInheritanceGate INHERITANCE_GATE = new TwAssetInheritanceGate();
    private static final Object INDEX_LOCK = new Object();
    private static volatile EffectIndex index;

    private AssetExtraInfo.Data data;
    private String id;
    private boolean enabled = true;
    private String slot;
    private Map<String, String> effects = Map.of();

    TwAttachmentEffectConfig() {
    }

    public static AssetStore<String, TwAttachmentEffectConfig, DefaultAssetMap<String, TwAttachmentEffectConfig>>
            getAssetStore() {
        if (ASSET_STORE == null) {
            ASSET_STORE = AssetRegistry.getAssetStore(TwAttachmentEffectConfig.class);
        }
        return ASSET_STORE;
    }

    @Nullable
    public static DefaultAssetMap<String, TwAttachmentEffectConfig> getAssetMap() {
        AssetStore<String, TwAttachmentEffectConfig, DefaultAssetMap<String, TwAttachmentEffectConfig>> store =
                getAssetStore();
        if (store == null) {
            return null;
        }
        DefaultAssetMap<String, TwAttachmentEffectConfig> assetMap =
                (DefaultAssetMap<String, TwAttachmentEffectConfig>) store.getAssetMap();
        INHERITANCE_GATE.repairIfDirty(assetMap);
        return assetMap;
    }

    /** Rebuilds the effect index after assets change, keeping retired effects managed so they can be removed. */
    public static void refreshIndex() {
        synchronized (INDEX_LOCK) {
            INHERITANCE_GATE.markDirty();
            DefaultAssetMap<String, TwAttachmentEffectConfig> assetMap = getAssetMap();
            Collection<TwAttachmentEffectConfig> configs =
                    assetMap == null || assetMap.getAssetMap() == null ? Set.of() : assetMap.getAssetMap().values();
            index = EffectIndex.build(configs, index);
        }
    }

    /** Returns the current immutable index of all enabled configs. */
    @Nonnull
    public static EffectIndex getIndex() {
        if (index == null) {
            synchronized (INDEX_LOCK) {
                if (index == null) {
                    refreshIndex();
                }
            }
        }
        return index;
    }

    @Override
    public void inheritMissingTopLevelFrom(@Nonnull TwAttachmentEffectConfig parent,
                                           @Nonnull Set<String> explicitTopLevelKeys) {
        if (!explicitTopLevelKeys.contains("Enabled")) enabled = parent.enabled;
        if (!explicitTopLevelKeys.contains("Slot")) slot = parent.slot;
        if (!explicitTopLevelKeys.contains("Effects")) effects = parent.effects;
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
    @Nullable
    public String getId() {
        return id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Returns whether this config names a slot and at least one effect. */
    public boolean hasEffects() {
        return !normalizeKey(slot).isEmpty() && !effects.isEmpty();
    }

    private static String normalizeKey(@Nullable String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    /** Immutable lookup from selected attachments to the entity effects they grant. */
    public static final class EffectIndex {
        private final Map<String, Map<String, Set<String>>> effectsBySlotAndValue;
        private final Set<String> managedEffectIds;

        private EffectIndex(@Nonnull Map<String, Map<String, Set<String>>> effectsBySlotAndValue,
                            @Nonnull Set<String> managedEffectIds) {
            this.effectsBySlotAndValue = effectsBySlotAndValue;
            this.managedEffectIds = Set.copyOf(managedEffectIds);
        }

        @Nonnull
        static EffectIndex build(@Nonnull Collection<TwAttachmentEffectConfig> configs,
                                 @Nullable EffectIndex previous) {
            Map<String, Map<String, Set<String>>> bySlot = new HashMap<>();
            Set<String> managed = new HashSet<>();
            if (previous != null) {
                managed.addAll(previous.managedEffectIds);
            }
            for (TwAttachmentEffectConfig config : configs) {
                if (config == null || !config.enabled || !config.hasEffects()) {
                    continue;
                }
                Map<String, Set<String>> byValue =
                        bySlot.computeIfAbsent(normalizeKey(config.slot), ignored -> new HashMap<>());
                for (Map.Entry<String, String> entry : config.effects.entrySet()) {
                    String value = normalizeKey(entry.getKey());
                    String effectId = entry.getValue() == null ? "" : entry.getValue().trim();
                    if (value.isEmpty() || effectId.isEmpty()) {
                        continue;
                    }
                    byValue.computeIfAbsent(value, ignored -> new LinkedHashSet<>()).add(effectId);
                    managed.add(effectId);
                }
            }
            return new EffectIndex(bySlot, managed);
        }

        /** Every effect this family has granted since startup, including effects of removed configs. */
        @Nonnull
        public Set<String> managedEffectIds() {
            return managedEffectIds;
        }

        /** Resolves the effects granted by the given attachment selections, keyed by slot. */
        @Nonnull
        public Set<String> resolve(@Nullable Map<String, String> attachments) {
            if (attachments == null || attachments.isEmpty() || effectsBySlotAndValue.isEmpty()) {
                return Set.of();
            }
            Set<String> resolved = new HashSet<>();
            for (Map.Entry<String, String> entry : attachments.entrySet()) {
                Map<String, Set<String>> byValue = effectsBySlotAndValue.get(normalizeKey(entry.getKey()));
                Set<String> effectIds = byValue == null ? null : byValue.get(normalizeKey(entry.getValue()));
                if (effectIds != null) {
                    resolved.addAll(effectIds);
                }
            }
            return resolved;
        }
    }
}
