package com.alechilles.alecstamework.npc.progression;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.access.SharedAccessService;
import com.alechilles.alecstamework.api.AnimalAgeStage;
import com.alechilles.alecstamework.api.access.AccessLevel;
import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.alechilles.alecstamework.damage.SimpleClaimsDamageHytaleFixture.HytaleModuleScope;
import com.alechilles.alecstamework.npc.components.TameworkLifeStageComponent;
import com.alechilles.alecstamework.settings.TameworkRuntimeSettings;
import com.alechilles.alecstamework.settings.TameworkSettingsStore;
import com.hypixel.hytale.assetstore.AssetStore;
import com.hypixel.hytale.assetstore.AssetUpdateQuery;
import com.hypixel.hytale.assetstore.map.DefaultAssetMap;
import com.hypixel.hytale.codec.ExtraInfo;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Resource;
import com.hypixel.hytale.component.ResourceType;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.TestEntityComponentStore;
import com.hypixel.hytale.event.IEventBus;
import com.hypixel.hytale.server.core.modules.time.TimeModule;
import com.hypixel.hytale.server.core.modules.time.WorldTimeResource;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sun.misc.Unsafe;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The age stage the slaughter rule and the husbandry outcome context read for one grown animal. */
class AnimalProgressionAgeStageTest {
    private static final String ROLE = "Tamework_Cow";
    private static final long MINUTE_MS = 60_000L;

    @TempDir
    Path tempDir;

    @Test
    void anAnimalPastItsOldAgeDeathIsSeniorNotJuvenile() throws Exception {
        // Prime ends at 70 minutes and senior at 130, so 200 minutes is past old-age death.
        try (Fixture f = new Fixture(tempDir, "FULL", true, 200 * MINUTE_MS)) {
            assertEquals(AnimalAgeStage.SENIOR, f.ageStage());
        }
    }

    @Test
    void aGrownAnimalInItsPrimeWindowIsPrime() throws Exception {
        try (Fixture f = new Fixture(tempDir, "FULL", true, 30 * MINUTE_MS)) {
            assertEquals(AnimalAgeStage.PRIME, f.ageStage());
        }
    }

    @Test
    void withServerAgingOffAPrimeAgeAnimalIsAdult() throws Exception {
        try (Fixture f = new Fixture(tempDir, "OFF", false, 30 * MINUTE_MS)) {
            assertEquals(AnimalAgeStage.ADULT, f.ageStage());
        }
    }

    /**
     * One grown animal with a saved age, a role-matched aging config and server aging settings from a
     * settings file. Its progression clock has not started, so settling its age adds no elapsed time and
     * the saved age is the age read. A failed setup restores every global it changed before rethrowing.
     */
    private static final class Fixture implements AutoCloseable {
        private final Object previousBreedingAssets;
        private final Object previousDiskSettings;
        private final Object previousRuntimeSettings;
        private final Object previousResolvedPaths;
        private final Object previousCurrentSettings;
        private final boolean previousSharingEnabled;
        private final AccessLevel previousSharingLevel;
        private final Object previousTimeModule;
        private boolean timeModuleInstalled;
        private HytaleModuleScope scope;
        private TestEntityComponentStore store;
        private Ref<EntityStore> ref;

        Fixture(Path tempDir, String agingMode, boolean oldAgeDeath, double ageProgressMs) throws Exception {
            previousBreedingAssets = field(TwBreedingConfig.class, "ASSET_STORE").get(null);
            previousDiskSettings = field(TameworkSettingsStore.class, "cachedDiskSettings").get(null);
            previousRuntimeSettings = field(TameworkSettingsStore.class, "cachedRuntimeSettings").get(null);
            previousResolvedPaths = field(TameworkSettingsStore.class, "cachedResolvedPaths").get(null);
            previousCurrentSettings = field(TameworkRuntimeSettings.class, "cachedCurrent").get(null);
            // Loading runtime settings hands the sharing settings to this service.
            previousSharingEnabled = SharedAccessService.get().isEnabled();
            previousSharingLevel = SharedAccessService.get().maxLevel();
            previousTimeModule = field(TimeModule.class, "instance").get(null);
            try {
                scope = HytaleModuleScope.install();
                Tamework plugin = Tamework.getInstance();
                ComponentType<EntityStore, TameworkLifeStageComponent> lifeStageType = new ComponentType<>();
                field(Tamework.class, "lifeStageComponentType").set(plugin, lifeStageType);

                // The settings file sits in <universe>/Tamework/Settings, beside the data directory.
                Path universeRoot = tempDir.resolve("Tamework");
                field(Tamework.class, "runtimeDataDirectory").set(plugin, universeRoot.resolve("data"));
                Path settingsFile = TameworkSettingsStore.resolveGlobalSettingsFile(universeRoot);
                Files.createDirectories(settingsFile.getParent());
                Files.writeString(settingsFile, "{\"version\":2,\"progression\":{\"animal\":{\"agingMode\":\""
                        + agingMode + "\",\"oldAgeDeathEnabled\":" + oldAgeDeath + "}}}");
                TameworkSettingsStore.invalidateRuntimeGlobalOverridesCache();

                TwBreedingConfig config = TwBreedingConfig.CODEC.decode(BsonDocument.parse("""
                        {"RoleIds":["%s"],"Aging":{"Enabled":true,"AdultToPrimeMinutes":10,
                         "PrimeMinutes":60,"SeniorMinutes":60,"NonPrimeYieldMultiplier":0.5}}
                        """.formatted(ROLE)), new ExtraInfo());
                field(TwBreedingConfig.class, "id").set(config, "test-aging");
                field(TwBreedingConfig.class, "ASSET_STORE").set(null,
                        new TestAssets(new DefaultAssetMap<>(Map.of("test-aging", config))));
                TwBreedingConfig.clearRoleCache();

                TameworkLifeStageComponent lifeStage = new TameworkLifeStageComponent();
                lifeStage.setStage(CompanionLifeStageService.STAGE_ADULT);
                lifeStage.setAgingInitialized(true);
                lifeStage.setAgeProgressMs(ageProgressMs);
                store = new TestEntityComponentStore(new EntityStore(null));
                ref = store.createReference();
                store.put(ref, lifeStageType, lifeStage);
                installWorldTime();
            } catch (Throwable failure) {
                try {
                    close();
                } catch (Throwable cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        }

        AnimalAgeStage ageStage() {
            return AnimalProgressionService.ageStage(ref, store, ROLE);
        }

        /** Settling an age reads the world's game time, which comes from the time module's resource. */
        @SuppressWarnings("unchecked")
        private void installWorldTime() throws Exception {
            TimeModule timeModule = (TimeModule) unsafe().allocateInstance(TimeModule.class);
            // The store has its own registry, so this registration ends with the store.
            ResourceType<EntityStore, WorldTimeResource> worldTimeType =
                    store.getRegistry().registerResource(WorldTimeResource.class, WorldTimeResource::new);
            field(TimeModule.class, "worldTimeResourceType").set(timeModule, worldTimeType);
            WorldTimeResource worldTime = new WorldTimeResource();
            worldTime.setGameTime0(Instant.ofEpochMilli(200_000L));
            Resource<EntityStore>[] resources = new Resource[worldTimeType.getIndex() + 1];
            resources[worldTimeType.getIndex()] = worldTime;
            field(Store.class, "resources").set(store, resources);
            timeModuleInstalled = true;
            field(TimeModule.class, "instance").set(null, timeModule);
        }

        @Override
        public void close() throws Exception {
            try {
                if (store != null) {
                    store.close();
                }
            } finally {
                if (timeModuleInstalled) {
                    field(TimeModule.class, "instance").set(null, previousTimeModule);
                }
                field(TwBreedingConfig.class, "ASSET_STORE").set(null, previousBreedingAssets);
                TwBreedingConfig.clearRoleCache();
                field(TameworkSettingsStore.class, "cachedDiskSettings").set(null, previousDiskSettings);
                field(TameworkSettingsStore.class, "cachedRuntimeSettings").set(null, previousRuntimeSettings);
                field(TameworkSettingsStore.class, "cachedResolvedPaths").set(null, previousResolvedPaths);
                field(TameworkRuntimeSettings.class, "cachedCurrent").set(null, previousCurrentSettings);
                SharedAccessService.get().configure(previousSharingEnabled, previousSharingLevel);
                // Restores the real plugin instance, which drops the fake one holding the test fields.
                if (scope != null) {
                    scope.close();
                }
            }
        }
    }

    private static final class TestAssets extends AssetStore<String, TwBreedingConfig,
            DefaultAssetMap<String, TwBreedingConfig>> {
        TestAssets(DefaultAssetMap<String, TwBreedingConfig> map) { super(new Builder(map)); }
        protected IEventBus getEventBus() { return null; }
        public void addFileMonitor(String pack, Path path) { }
        public void removeFileMonitor(Path path) { }
        protected void handleRemoveOrUpdate(Set<String> removed, Map<String, TwBreedingConfig> changed,
                                            AssetUpdateQuery query) { }
        private static final class Builder extends AssetStore.Builder<String, TwBreedingConfig,
                DefaultAssetMap<String, TwBreedingConfig>, Builder> {
            private final DefaultAssetMap<String, TwBreedingConfig> map;
            Builder(DefaultAssetMap<String, TwBreedingConfig> map) {
                super(String.class, TwBreedingConfig.class, map);
                this.map = map;
                setPath("Tamework/Breeding");
                setCodec(TwBreedingConfig.CODEC);
                setKeyFunction(TwBreedingConfig::getId);
            }
            public AssetStore<String, TwBreedingConfig, DefaultAssetMap<String, TwBreedingConfig>> build() {
                return new TestAssets(map);
            }
        }
    }

    private static Unsafe unsafe() throws Exception {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (Unsafe) field.get(null);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
