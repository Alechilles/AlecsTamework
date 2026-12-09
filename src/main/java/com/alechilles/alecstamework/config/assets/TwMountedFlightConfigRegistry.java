package com.alechilles.alecstamework.config.assets;

import com.hypixel.hytale.assetstore.AssetRegistry;
import com.hypixel.hytale.assetstore.AssetStore;
import com.hypixel.hytale.assetstore.map.DefaultAssetMap;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Owns mounted-flight config-store lookup, inheritance repair, and active-profile caching.
 */
final class TwMountedFlightConfigRegistry {
    private static final Object CACHE_LOCK = new Object();
    private static final TwAssetInheritanceGate INHERITANCE_GATE = new TwAssetInheritanceGate();

    private static AssetStore<String, TwMountedFlightConfig, DefaultAssetMap<String, TwMountedFlightConfig>> assetStore;
    private static volatile boolean cacheDirty = true;
    private static volatile TwMountedFlightConfig activeConfig;

    private TwMountedFlightConfigRegistry() {
    }

    @Nullable
    static AssetStore<String, TwMountedFlightConfig, DefaultAssetMap<String, TwMountedFlightConfig>> getAssetStore() {
        if (assetStore == null) {
            assetStore = AssetRegistry.getAssetStore(TwMountedFlightConfig.class);
        }
        return assetStore;
    }

    @Nullable
    static DefaultAssetMap<String, TwMountedFlightConfig> getAssetMap() {
        AssetStore<String, TwMountedFlightConfig, DefaultAssetMap<String, TwMountedFlightConfig>> store = getAssetStore();
        if (store == null) return null;
        DefaultAssetMap<String, TwMountedFlightConfig> assetMap =
                (DefaultAssetMap<String, TwMountedFlightConfig>) store.getAssetMap();
        ensureInheritanceFallbackApplied(assetMap);
        return assetMap;
    }

    static void clearCache() {
        cacheDirty = true;
        INHERITANCE_GATE.markDirty();
    }

    @Nonnull
    static TwMountedFlightConfig resolveActive() {
        DefaultAssetMap<String, TwMountedFlightConfig> assetMap = getAssetMap();
        if (assetMap == null || assetMap.getAssetMap() == null) return TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig cached = activeConfig;
        if (cacheDirty || cached == null) {
            synchronized (CACHE_LOCK) {
                if (cacheDirty || activeConfig == null) {
                    activeConfig = selectBest(assetMap.getAssetMap().values());
                    cacheDirty = false;
                }
                cached = activeConfig;
            }
        }
        return cached == null ? TwMountedFlightConfig.defaultConfig() : cached;
    }

    @Nonnull
    static TwMountedFlightConfig resolve(@Nullable String configId) {
        if (configId == null || configId.isBlank()) return resolveActive();
        DefaultAssetMap<String, TwMountedFlightConfig> assetMap = getAssetMap();
        if (assetMap == null || assetMap.getAssetMap() == null) return TwMountedFlightConfig.defaultConfig();
        TwMountedFlightConfig direct = assetMap.getAssetMap().get(configId);
        if (direct != null && direct.isEnabled()) return direct;
        for (TwMountedFlightConfig candidate : assetMap.getAssetMap().values()) {
            if (candidate != null && candidate.isEnabled()
                    && candidate.getId() != null && candidate.getId().equalsIgnoreCase(configId.trim())) {
                return candidate;
            }
        }
        return resolveActive();
    }

    @Nullable
    private static TwMountedFlightConfig selectBest(@Nullable Iterable<TwMountedFlightConfig> candidates) {
        TwMountedFlightConfig best = null;
        if (candidates == null) return null;
        for (TwMountedFlightConfig candidate : candidates) {
            if (candidate == null || !candidate.isEnabled()) continue;
            if (best == null || candidate.getPriority() > best.getPriority()
                    || (candidate.getPriority() == best.getPriority()
                    && safe(candidate.getId()).compareToIgnoreCase(safe(best.getId())) < 0)) {
                best = candidate;
            }
        }
        return best;
    }

    private static void ensureInheritanceFallbackApplied(@Nullable DefaultAssetMap<String, TwMountedFlightConfig> assetMap) {
        INHERITANCE_GATE.repairIfDirty(assetMap);
    }

    private static String safe(@Nullable String value) {
        return value == null ? "" : value;
    }
}
