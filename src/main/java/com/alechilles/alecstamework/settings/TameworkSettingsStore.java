package com.alechilles.alecstamework.settings;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.access.SharedAccessService;
import com.alechilles.alecstamework.api.access.AccessLevel;
import com.alechilles.alecstamework.config.assets.TwNeedsConfig;
import com.alechilles.alecstamework.npc.progression.AnimalProgressionClock;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.google.gson.annotations.SerializedName;
import com.hypixel.hytale.logger.HytaleLogger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * JSON-backed curated universe settings used by /tw settings.
 */
public final class TameworkSettingsStore {
    public static final String SETTINGS_DIRECTORY_NAME = "Settings";
    public static final String GLOBAL_SETTINGS_FILE_NAME = "tamework-settings.json";

    private static final int CURRENT_VERSION = 2;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static final Object SETTINGS_CACHE_LOCK = new Object();
    private static final Object PATH_CACHE_LOCK = new Object();

    @Nullable
    private static volatile CachedSettings cachedDiskSettings;
    /** Runtime reads avoid filesystem metadata until invalidation or publication. */
    @Nullable
    private static volatile CachedSettings cachedRuntimeSettings;
    @Nullable
    private static volatile CachedResolvedPaths cachedResolvedPaths;

    private TameworkSettingsStore() {
    }

    @Nonnull
    public static Path resolveSettingsDirectory(@Nonnull Tamework plugin) {
        Objects.requireNonNull(plugin, "plugin");
        return resolveCachedPaths(plugin).settingsDirectory();
    }

    @Nonnull
    public static Path resolveGlobalSettingsFile(@Nonnull Tamework plugin) {
        return resolveCachedPaths(plugin).globalSettingsFile();
    }

    @Nonnull
    public static Path resolveGlobalSettingsFile(@Nonnull Path tameworkUniverseRoot) {
        return tameworkUniverseRoot
                .resolve(SETTINGS_DIRECTORY_NAME)
                .resolve(GLOBAL_SETTINGS_FILE_NAME)
                .normalize();
    }

    @Nonnull
    public static ResolvedTameworkSettings loadRuntimeGlobalSettings() {
        final Tamework plugin;
        try {
            plugin = Tamework.getInstance();
        } catch (Throwable ignored) {
            return defaultGlobalSettings();
        }
        if (plugin == null) {
            return defaultGlobalSettings();
        }
        Path globalSettingsFile = resolveGlobalSettingsFile(plugin);
        CachedSettings cached = cachedRuntimeSettings;
        if (cached != null && cached.path().equals(globalSettingsFile)) {
            return cached.settings();
        }
        return loadRuntimeSettingsCache(plugin, globalSettingsFile).settings();
    }

    @Nullable
    public static GlobalOverrides loadRuntimeGlobalOverrides() {
        final Tamework plugin;
        try {
            plugin = Tamework.getInstance();
        } catch (Throwable ignored) {
            return null;
        }
        if (plugin == null) {
            return null;
        }
        Path globalSettingsFile = resolveGlobalSettingsFile(plugin);
        CachedSettings cached = cachedRuntimeSettings;
        if (cached != null && cached.path().equals(globalSettingsFile)) {
            return cached.overrides();
        }
        return loadRuntimeSettingsCache(plugin, globalSettingsFile).overrides();
    }

    /** Reads the runtime settings after a start or an invalidation, and puts them into effect. */
    @Nonnull
    private static CachedSettings loadRuntimeSettingsCache(@Nonnull Tamework plugin, @Nonnull Path globalSettingsFile) {
        CachedSettings loaded;
        synchronized (SETTINGS_CACHE_LOCK) {
            CachedSettings cached = cachedRuntimeSettings;
            if (cached != null && cached.path().equals(globalSettingsFile)) {
                return cached;
            }
            ensureGlobalTemplateExists(globalSettingsFile, plugin.getLogger());
            loaded = loadGlobalSettingsCache(globalSettingsFile, plugin.getLogger());
            cachedRuntimeSettings = loaded;
        }
        applySharingSettings(loaded.settings());
        return loaded;
    }

    /**
     * Gives the sharing settings to the access service, which keeps its own copy for access
     * checks. This is the one place that does so: it runs each time the runtime settings are
     * replaced, which covers the first read after a start, a save, a reload and a change of the
     * network settings. It runs outside the cache lock because the service tells its listeners on
     * the calling thread when a value changed.
     */
    private static void applySharingSettings(@Nonnull ResolvedTameworkSettings settings) {
        SharedAccessService.get().configure(settings.sharingEnabled(), settings.sharingHighestAccessLevel());
    }

    public static void invalidateRuntimeGlobalOverridesCache() {
        synchronized (SETTINGS_CACHE_LOCK) {
            cachedDiskSettings = null;
            cachedRuntimeSettings = null;
        }
        synchronized (PATH_CACHE_LOCK) {
            cachedResolvedPaths = null;
        }
    }

    @Nullable
    public static GlobalOverrides loadGlobalOverrides(@Nonnull Path globalSettingsFile, @Nullable HytaleLogger logger) {
        ensureGlobalTemplateExists(globalSettingsFile, logger);
        return loadGlobalSettingsCache(globalSettingsFile, logger).overrides();
    }

    @Nonnull
    public static ResolvedTameworkSettings loadGlobalSettings(@Nonnull Path globalSettingsFile,
                                                              @Nullable HytaleLogger logger) {
        ensureGlobalTemplateExists(globalSettingsFile, logger);
        return loadGlobalSettingsCache(globalSettingsFile, logger).settings();
    }

    public static boolean saveGlobalSettings(@Nonnull Path globalSettingsFile,
                                             @Nonnull GlobalSettingsSnapshot snapshot,
                                             @Nullable HytaleLogger logger) {
        Objects.requireNonNull(globalSettingsFile, "globalSettingsFile");
        Objects.requireNonNull(snapshot, "snapshot");

        GlobalSettingsDocument document = createDocument(snapshot);

        if (!writeDocument(globalSettingsFile, document, logger)) {
            return false;
        }
        publishSettingsCache(globalSettingsFile, document);
        AnimalProgressionClock.get().onPolicyChanged(TwNeedsConfig.TickPolicySettings.of(
                TwNeedsConfig.TickPolicyMode.fromConfigValue(snapshot.needsTickPolicyMode()),
                Math.max(0.0, snapshot.needsOwnerOfflineGraceHours()),
                Math.max(0.0, snapshot.needsOwnerOfflineDecayMultiplier())
        ));
        return true;
    }

    @Nonnull
    private static GlobalSettingsDocument createDocument(@Nonnull GlobalSettingsSnapshot snapshot) {
        GlobalSettingsDocument document = new GlobalSettingsDocument();
        document.version = CURRENT_VERSION;

        document.population = new PopulationSection();
        document.population.limitPerPlayerOwnedTotal = Math.max(0, snapshot.populationLimitPerPlayerOwnedTotal());
        document.population.limitPerPlayerDeployedTotal =
                Math.max(0, snapshot.populationLimitPerPlayerDeployedTotal());
        document.population.perPlayerLimitScope = normalizeScope(snapshot.populationPerPlayerLimitScope());

        document.simpleClaims = new SimpleClaimsSection();
        document.simpleClaims.simpleClaimsEnabled = snapshot.simpleClaimsEnabled();
        document.simpleClaims.limitPerClaimChunk = Math.max(0, snapshot.simpleClaimsLimitPerClaimChunk());
        document.simpleClaims.limitPerClaimTotal = Math.max(0, snapshot.simpleClaimsLimitPerClaimTotal());
        document.simpleClaims.breedingRequiresClaim = snapshot.simpleClaimsBreedingRequiresClaim();
        document.simpleClaims.protectTamedFromNonMembers = snapshot.simpleClaimsProtectTamedFromNonMembers();
        document.simpleClaims.provider = ClaimModChoice.fromConfigValue(snapshot.claimMod()).toConfigValue();

        document.ownership = new OwnershipSection();
        document.ownership.damageProtection = new OwnershipDamageProtectionSection();
        document.ownership.damageProtection.blockOwnerDamage = snapshot.blockOwnerDamage();
        document.ownership.damageProtection.blockAllPlayerDamageIfOwned = snapshot.blockAllPlayerDamageIfOwned();
        document.ownership.damageProtection.blockNonOwnerPlayerDamage = snapshot.blockNonOwnerPlayerDamage();
        document.ownership.damageProtection.invulnerableIfOwned = snapshot.invulnerableIfOwned();
        document.ownership.capture = new OwnershipCaptureSection();
        document.ownership.capture.captureRequiresOwner = snapshot.captureRequiresOwner();
        document.ownership.capture.spawnRequiresOwner = snapshot.spawnRequiresOwner();
        // The retired captureClearsOwner and SpawnSetsOwner values are not written back.
        document.ownership.capture.captureItemOwnership =
                CaptureItemOwnershipMode.fromConfigValue(snapshot.captureItemOwnership()).toConfigValue();
        document.ownership.interactionRequiresOwner = snapshot.interactionRequiresOwner();
        document.ownership.linkingRequiresOwner = snapshot.linkingRequiresOwner();
        document.ownership.sharing = new OwnershipSharingSection();
        document.ownership.sharing.enabled = snapshot.sharingEnabled();
        document.ownership.sharing.highestLevel =
                TameworkSettingsResolver.resolveSharingHighestLevel(snapshot.sharingHighestLevel()).name();

        document.needs = new NeedsSection();
        document.needs.enabled = snapshot.needsEnabled();
        document.needs.resourceMode = NeedsResourceMode.fromConfigValue(snapshot.needsResourceMode()).toConfigValue();
        document.needs.damage = new NeedsDamageSection();
        document.needs.damage.enabled = snapshot.needsDamageEnabled();
        document.needs.damage.model = trimToNull(snapshot.needsDamageModel());
        document.needs.damage.dualNeedRule = trimToNull(snapshot.needsDamageDualNeedRule());
        document.needs.damage.starvationDamagePerMinute = Math.max(0.0, snapshot.needsStarvationDamagePerMinute());
        document.needs.damage.dehydrationDamagePerMinute = Math.max(0.0, snapshot.needsDehydrationDamagePerMinute());
        document.needs.damage.lethal = snapshot.needsDamageLethal();

        document.happiness = new HappinessSection();
        document.happiness.enabled = snapshot.happinessEnabled();

        document.breeding = new BreedingSection();
        document.breeding.passiveBreedingEnabled = snapshot.passiveBreedingEnabled();
        document.breeding.requiresHappiness = snapshot.breedingRequiresHappiness();
        document.breeding.genderEnabled = snapshot.breedingGenderEnabled();

        document.traits = new TraitsSection();
        document.traits.enabled = snapshot.traitsEnabled();

        document.progression = new ProgressionSection();
        document.progression.levelingEnabled = snapshot.levelingEnabled();
        document.progression.talentsEnabled = snapshot.talentsEnabled();
        document.progression.animal = new AnimalProgressionSection();
        document.progression.animal.mode = trimToNull(snapshot.needsTickPolicyMode());
        document.progression.animal.ownerOfflineGraceHours = Math.max(0.0, snapshot.needsOwnerOfflineGraceHours());
        document.progression.animal.ownerOfflineMultiplier = Math.max(0.0, snapshot.needsOwnerOfflineDecayMultiplier());
        document.progression.animal.agingMode = trimToNull(snapshot.animalAgingMode());
        document.progression.animal.oldAgeDeathEnabled = snapshot.animalOldAgeDeathEnabled();

        document.revive = new ReviveSection();
        document.revive.enabled = snapshot.reviveSystemEnabled();

        document.travel = new TravelSection();
        document.travel.recallTeleportingEnabled = snapshot.recallTeleportingEnabled();

        document.commandPanel = new CommandPanelSection();
        document.commandPanel.cardsPerPage = clampCommandPanelCardsPerPage(snapshot.commandPanelCardsPerPage());

        document.mountedFlight = new MountedFlightSection();
        document.mountedFlight.unlimitedVigour = snapshot.mountedFlightUnlimitedVigour();

        document.telemetry = new TelemetrySection();
        document.telemetry.enabled = snapshot.telemetryEnabled();
        document.telemetry.breadcrumbsEnabled = snapshot.telemetryBreadcrumbsEnabled();
        return document;
    }

    public static boolean importLegacyTelemetrySettingsIfMissing(@Nonnull Path globalSettingsFile,
                                                                 @Nonnull java.util.List<Path> legacySettingsCandidates,
                                                                 @Nullable HytaleLogger logger) {
        Objects.requireNonNull(globalSettingsFile, "globalSettingsFile");
        Objects.requireNonNull(legacySettingsCandidates, "legacySettingsCandidates");
        GlobalSettingsDocument existing = readDocument(globalSettingsFile, logger);
        if (hasTelemetrySettings(existing)) {
            return true;
        }
        TelemetrySection imported = null;
        Path importedFrom = null;
        for (Path candidate : legacySettingsCandidates) {
            Path source = candidate.toAbsolutePath().normalize();
            if (!Files.isRegularFile(source)) {
                continue;
            }
            imported = readLegacyTelemetrySettings(source, logger);
            if (imported != null) {
                importedFrom = source;
                break;
            }
        }
        if (imported == null) {
            return true;
        }
        GlobalSettingsDocument document = existing == null ? createDefaultGlobalSettingsDocument() : existing;
        document.telemetry = imported;
        if (!writeDocument(globalSettingsFile, document, logger)) {
            return false;
        }
        publishSettingsCache(globalSettingsFile, document);
        if (logger != null && importedFrom != null) {
            logger.at(Level.INFO).log("Imported legacy Tamework telemetry settings from " + importedFrom + ".");
        }
        return true;
    }

    @Nonnull
    public static Path resolveTameworkUniverseRoot(@Nonnull Tamework plugin) {
        Objects.requireNonNull(plugin, "plugin");
        return resolveCachedPaths(plugin).tameworkUniverseRoot();
    }

    @Nonnull
    private static CachedResolvedPaths resolveCachedPaths(@Nonnull Tamework plugin) {
        CachedResolvedPaths cached = cachedResolvedPaths;
        if (cached != null && cached.plugin() == plugin) {
            return cached;
        }
        synchronized (PATH_CACHE_LOCK) {
            cached = cachedResolvedPaths;
            if (cached != null && cached.plugin() == plugin) {
                return cached;
            }
            CachedResolvedPaths resolved = buildResolvedPaths(plugin);
            cachedResolvedPaths = resolved;
            return resolved;
        }
    }

    @Nonnull
    private static CachedResolvedPaths buildResolvedPaths(@Nonnull Tamework plugin) {
        Path runtimeDataDirectory = plugin.getRuntimeDataDirectory();
        Path resolvedDataDirectory = runtimeDataDirectory;
        if (resolvedDataDirectory == null) {
            resolvedDataDirectory = new TameworkDataPathService(plugin.getLogger())
                    .resolveAndMigrateDataDirectory(plugin.getDataDirectory());
        }
        Path normalized = resolvedDataDirectory.toAbsolutePath().normalize();
        Path parent = normalized.getParent();
        Path tameworkUniverseRoot = parent == null ? normalized : parent;
        Path settingsDirectory = tameworkUniverseRoot.resolve(SETTINGS_DIRECTORY_NAME).normalize();
        Path globalSettingsFile = settingsDirectory.resolve(GLOBAL_SETTINGS_FILE_NAME).normalize();
        return new CachedResolvedPaths(plugin, tameworkUniverseRoot, settingsDirectory, globalSettingsFile);
    }

    @Nonnull
    private static CachedSettings loadGlobalSettingsCache(
            @Nonnull Path globalSettingsFile, @Nullable HytaleLogger logger
    ) {
        long modifiedMillis = lastModifiedMillis(globalSettingsFile);
        CachedSettings cached = cachedDiskSettings;
        if (cached != null
                && cached.path().equals(globalSettingsFile)
                && cached.lastModifiedMillis() == modifiedMillis) {
            return cached;
        }

        synchronized (SETTINGS_CACHE_LOCK) {
            cached = cachedDiskSettings;
            if (cached != null
                    && cached.path().equals(globalSettingsFile)
                    && cached.lastModifiedMillis() == modifiedMillis) {
                return cached;
            }
            GlobalSettingsDocument loaded = readDocument(globalSettingsFile, logger);
            CachedSettings updated = cachedSettings(
                    globalSettingsFile, modifiedMillis, loaded
            );
            cachedDiskSettings = updated;
            return updated;
        }
    }

    private static void publishSettingsCache(@Nonnull Path globalSettingsFile,
                                             @Nonnull GlobalSettingsDocument document) {
        CachedSettings cached;
        synchronized (SETTINGS_CACHE_LOCK) {
            cached = cachedSettings(
                    globalSettingsFile,
                    lastModifiedMillis(globalSettingsFile),
                    document
            );
            cachedDiskSettings = cached;
            cachedRuntimeSettings = cached;
        }
        applySharingSettings(cached.settings());
    }

    @Nonnull
    private static CachedSettings cachedSettings(
            @Nonnull Path globalSettingsFile,
            long modifiedMillis,
            @Nullable GlobalSettingsDocument document
    ) {
        GlobalOverrides overrides = document == null ? null : toOverrides(document);
        ResolvedTameworkSettings settings = document == null
                ? defaultGlobalSettings()
                : TameworkSettingsResolver.resolve(overrides);
        return new CachedSettings(
                globalSettingsFile, modifiedMillis, document, overrides, settings
        );
    }

    private static void ensureGlobalTemplateExists(@Nonnull Path globalSettingsFile, @Nullable HytaleLogger logger) {
        // With network settings a missing file means "no overrides"; a template of defaults would override them all.
        if (Files.isRegularFile(globalSettingsFile) || NetworkSettingsLayer.active()) {
            return;
        }
        writeDocument(globalSettingsFile, createDefaultGlobalSettingsDocument(), logger);
    }

    @Nonnull
    private static GlobalSettingsDocument createDefaultGlobalSettingsDocument() {
        GlobalSettingsDocument document = new GlobalSettingsDocument();
        document.version = CURRENT_VERSION;

        document.population = new PopulationSection();
        document.population.limitPerPlayerOwnedTotal = 0;
        document.population.limitPerPlayerDeployedTotal = 0;
        document.population.perPlayerLimitScope = "PerWorld";

        document.simpleClaims = new SimpleClaimsSection();
        document.simpleClaims.simpleClaimsEnabled = false;
        document.simpleClaims.limitPerClaimChunk = 0;
        document.simpleClaims.limitPerClaimTotal = 0;
        document.simpleClaims.breedingRequiresClaim = false;
        document.simpleClaims.protectTamedFromNonMembers = false;
        document.simpleClaims.provider = ClaimModChoice.AUTOMATIC.toConfigValue();

        document.ownership = new OwnershipSection();
        document.ownership.damageProtection = new OwnershipDamageProtectionSection();
        document.ownership.damageProtection.blockOwnerDamage = false;
        document.ownership.damageProtection.blockAllPlayerDamageIfOwned = false;
        document.ownership.damageProtection.blockNonOwnerPlayerDamage = false;
        document.ownership.damageProtection.invulnerableIfOwned = false;
        document.ownership.capture = new OwnershipCaptureSection();
        document.ownership.capture.captureRequiresOwner = true;
        document.ownership.capture.spawnRequiresOwner = true;
        document.ownership.capture.captureItemOwnership = CaptureItemOwnershipMode.FOLLOWS_ITEM.toConfigValue();
        document.ownership.interactionRequiresOwner = true;
        document.ownership.linkingRequiresOwner = true;
        document.ownership.sharing = new OwnershipSharingSection();
        document.ownership.sharing.enabled = true;
        document.ownership.sharing.highestLevel = AccessLevel.MANAGER.name();

        document.needs = new NeedsSection();
        document.needs.enabled = true;
        document.needs.resourceMode = "AutoFast";
        document.needs.damage = new NeedsDamageSection();
        document.needs.damage.enabled = true;
        document.needs.damage.model = "MIN_ONLY_PERCENT";
        document.needs.damage.dualNeedRule = "USE_HIGHER_ONLY";
        document.needs.damage.starvationDamagePerMinute = 2.0;
        document.needs.damage.dehydrationDamagePerMinute = 3.0;
        document.needs.damage.lethal = true;

        document.happiness = new HappinessSection();
        document.happiness.enabled = true;

        document.breeding = new BreedingSection();
        document.breeding.passiveBreedingEnabled = true;
        document.breeding.requiresHappiness = true;
        document.breeding.genderEnabled = true;

        document.traits = new TraitsSection();
        document.traits.enabled = true;

        document.progression = new ProgressionSection();
        document.progression.levelingEnabled = true;
        document.progression.talentsEnabled = true;
        document.progression.animal = new AnimalProgressionSection();
        document.progression.animal.mode = "OWNER_ONLINE_GRACE_THEN_DECAY";
        document.progression.animal.ownerOfflineGraceHours = 72.0;
        document.progression.animal.ownerOfflineMultiplier = 1.0;
        document.progression.animal.agingMode = "FREEZE_AT_PRIME";
        document.progression.animal.oldAgeDeathEnabled = false;

        document.revive = new ReviveSection();
        document.revive.enabled = true;

        document.travel = new TravelSection();
        document.travel.recallTeleportingEnabled = true;

        document.commandPanel = new CommandPanelSection();
        document.commandPanel.cardsPerPage = 50;

        document.mountedFlight = new MountedFlightSection();
        document.mountedFlight.unlimitedVigour = false;

        document.telemetry = new TelemetrySection();
        document.telemetry.enabled = true;
        document.telemetry.breadcrumbsEnabled = true;
        return document;
    }

    @Nonnull
    public static ResolvedTameworkSettings defaultGlobalSettings() {
        return TameworkSettingsResolver.defaultSettings();
    }

    @Nonnull
    public static GlobalOverrides defaultGlobalOverrides() {
        return toOverrides(createDefaultGlobalSettingsDocument());
    }

    /**
     * The full document this store would save for {@code raw}: every setting with its resolved value,
     * legacy fields moved to their current place. A null or blank {@code raw} gives the built-in defaults.
     *
     * @throws JsonSyntaxException when {@code raw} is not a settings document
     */
    @Nonnull
    public static String normalize(@Nullable String raw) {
        GlobalSettingsDocument parsed = raw == null || raw.isBlank() ? null : GSON.fromJson(raw, GlobalSettingsDocument.class);
        if (parsed == null) {
            return GSON.toJson(createDefaultGlobalSettingsDocument());
        }
        migrateToCurrentVersion(parsed);
        moveLegacyOwnedLimitToDeployed(parsed);
        return GSON.toJson(createDocument(TameworkSettingsResolver.resolve(toOverrides(parsed)).toSnapshot()));
    }

    /** The settings {@code raw} resolves to; a null or blank {@code raw} gives the built-in defaults. */
    @Nonnull
    public static ResolvedTameworkSettings parse(@Nullable String raw) {
        GlobalSettingsDocument parsed = raw == null || raw.isBlank() ? null : GSON.fromJson(raw, GlobalSettingsDocument.class);
        return parsed == null ? defaultGlobalSettings() : TameworkSettingsResolver.resolve(toOverrides(parsed));
    }

    @Nullable
    private static GlobalSettingsDocument readDocument(@Nonnull Path globalSettingsFile, @Nullable HytaleLogger logger) {
        try {
            String raw = NetworkSettingsLayer.effective(NetworkSettingsLayer.SECTION_MAIN,
                    Files.isRegularFile(globalSettingsFile)
                            ? Files.readString(globalSettingsFile, StandardCharsets.UTF_8) : null);
            if (raw == null || raw.isBlank()) {
                return null;
            }
            GlobalSettingsDocument parsed = GSON.fromJson(raw, GlobalSettingsDocument.class);
            if (parsed == null) {
                return null;
            }
            if (migrateToCurrentVersion(parsed) && !writeDocument(globalSettingsFile, parsed, logger)) {
                return null;
            }
            if (moveLegacyOwnedLimitToDeployed(parsed)) {
                // Saved so the file shows both limits. A failed save is logged and the move is
                // made again on the next read, with the same result.
                writeDocument(globalSettingsFile, parsed, logger);
                if (logger != null) {
                    logger.at(Level.INFO).log("Tamework settings: limitPerPlayerOwnedTotal ("
                            + parsed.population.limitPerPlayerDeployedTotal
                            + ") is now limitPerPlayerDeployedTotal, the limit on companions out in the"
                            + " world. The owned limit is now unlimited (0).");
                }
            }
            return parsed;
        } catch (JsonSyntaxException syntaxException) {
            if (logger != null) {
                logger.at(Level.WARNING).withCause(syntaxException).log(
                        "Invalid Tamework settings JSON; ignoring file " + globalSettingsFile + "."
                );
            }
            return null;
        } catch (Exception ex) {
            if (logger != null) {
                logger.at(Level.WARNING).withCause(ex).log(
                        "Unable to read Tamework settings file " + globalSettingsFile + "."
                );
            }
            return null;
        }
    }

    private static boolean writeDocument(@Nonnull Path globalSettingsFile,
                                         @Nonnull GlobalSettingsDocument document,
                                         @Nullable HytaleLogger logger) {
        try {
            Path parent = globalSettingsFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String serialized = NetworkSettingsLayer.localForm(NetworkSettingsLayer.SECTION_MAIN, GSON.toJson(document))
                    + System.lineSeparator();
            Path tmp = globalSettingsFile.resolveSibling(globalSettingsFile.getFileName() + ".tmp");
            Files.writeString(tmp, serialized, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, globalSettingsFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {
                Files.move(tmp, globalSettingsFile, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception ex) {
            if (logger != null) {
                logger.at(Level.WARNING).withCause(ex).log(
                        "Unable to save Tamework settings file " + globalSettingsFile + "."
                );
            }
            return false;
        }
    }

    private static long lastModifiedMillis(@Nonnull Path path) {
        try {
            if (!Files.isRegularFile(path)) {
                return -1L;
            }
            return Files.getLastModifiedTime(path).toMillis();
        } catch (Exception ignored) {
            return -1L;
        }
    }

    @Nullable
    private static String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isBlank() ? null : trimmed;
    }

    @Nonnull
    private static String normalizeScope(@Nullable String scope) {
        if (scope == null || scope.isBlank()) {
            return "PerWorld";
        }
        String normalized = scope.trim();
        if ("global".equalsIgnoreCase(normalized)) {
            return "Global";
        }
        return "PerWorld";
    }

    @Nonnull
    private static GlobalOverrides toOverrides(@Nonnull GlobalSettingsDocument document) {
        PopulationSection population = document.population;
        SimpleClaimsSection simpleClaims = document.simpleClaims;
        OwnershipSection ownership = document.ownership;
        OwnershipDamageProtectionSection ownershipDamageProtection =
                ownership != null ? ownership.damageProtection : null;
        OwnershipCaptureSection ownershipCapture = ownership != null ? ownership.capture : null;
        OwnershipSharingSection ownershipSharing = ownership != null ? ownership.sharing : null;
        NeedsSection needs = document.needs;
        NeedsTickPolicySection needsTickPolicy = needs != null ? needs.tickPolicy : null;
        NeedsDamageSection needsDamage = needs != null ? needs.damage : null;
        HappinessSection happiness = document.happiness;
        BreedingSection breeding = document.breeding;
        TraitsSection traits = document.traits;
        ProgressionSection progression = document.progression;
        AnimalProgressionSection animalProgression = progression != null ? progression.animal : null;
        ReviveSection revive = document.revive;
        TravelSection travel = document.travel;
        CommandPanelSection commandPanel = document.commandPanel;
        TelemetrySection telemetry = document.telemetry;
        MountedFlightSection mountedFlight = document.mountedFlight;

        return new GlobalOverrides(
                population != null ? population.limitPerPlayerOwnedTotal : null,
                population != null ? trimToNull(population.perPlayerLimitScope) : null,
                simpleClaims != null ? simpleClaims.simpleClaimsEnabled : null,
                simpleClaims != null ? simpleClaims.limitPerClaimChunk : null,
                simpleClaims != null ? simpleClaims.limitPerClaimTotal : null,
                simpleClaims != null ? simpleClaims.breedingRequiresClaim : null,
                simpleClaims != null ? simpleClaims.protectTamedFromNonMembers : null,
                ownershipDamageProtection != null
                        ? ownershipDamageProtection.blockOwnerDamage
                        : null,
                ownershipDamageProtection != null
                        ? ownershipDamageProtection.blockAllPlayerDamageIfOwned
                        : null,
                ownershipDamageProtection != null
                        ? ownershipDamageProtection.invulnerableIfOwned
                        : null,
                ownershipCapture != null
                        ? ownershipCapture.captureClearsOwner
                        : null,
                ownershipCapture != null
                        ? ownershipCapture.spawnSetsOwner
                        : null,
                ownershipCapture != null
                        ? ownershipCapture.captureRequiresOwner
                        : null,
                ownershipCapture != null
                        ? ownershipCapture.spawnRequiresOwner
                        : null,
                ownership != null
                        ? ownership.interactionRequiresOwner
                        : null,
                ownership != null
                        ? ownership.linkingRequiresOwner
                        : null,
                needs != null ? needs.enabled : null,
                needs != null ? trimToNull(needs.resourceMode) : null,
                animalProgression != null ? trimToNull(animalProgression.mode)
                        : needsTickPolicy != null ? trimToNull(needsTickPolicy.mode) : null,
                animalProgression != null ? animalProgression.ownerOfflineGraceHours
                        : needsTickPolicy != null ? needsTickPolicy.ownerOfflineGraceHours : null,
                animalProgression != null ? animalProgression.ownerOfflineMultiplier
                        : needsTickPolicy != null ? needsTickPolicy.ownerOfflineDecayMultiplier : null,
                needsDamage != null ? needsDamage.enabled : null,
                needsDamage != null ? trimToNull(needsDamage.model) : null,
                needsDamage != null ? trimToNull(needsDamage.dualNeedRule) : null,
                needsDamage != null ? needsDamage.starvationDamagePerMinute : null,
                needsDamage != null ? needsDamage.dehydrationDamagePerMinute : null,
                needsDamage != null ? needsDamage.lethal : null,
                happiness != null ? happiness.enabled : null,
                breeding != null ? breeding.passiveBreedingEnabled : null,
                breeding != null ? breeding.requiresHappiness : null,
                breeding != null ? breeding.genderEnabled : null,
                traits != null ? traits.enabled : null,
                progression != null ? progression.levelingEnabled : null,
                progression != null ? progression.talentsEnabled : null,
                revive != null ? revive.enabled : null,
                travel != null ? travel.recallTeleportingEnabled : null,
                telemetry != null ? telemetry.enabled : null,
                telemetry != null ? telemetry.breadcrumbsEnabled : null,
                animalProgression != null ? trimToNull(animalProgression.agingMode) : null,
                animalProgression != null ? animalProgression.oldAgeDeathEnabled : null,
                commandPanel != null ? commandPanel.cardsPerPage : null,
                ownershipCapture != null ? trimToNull(ownershipCapture.captureItemOwnership) : null,
                population != null ? population.limitPerPlayerDeployedTotal : null,
                mountedFlight != null ? mountedFlight.unlimitedVigour : null,
                ownershipDamageProtection != null
                        ? ownershipDamageProtection.blockNonOwnerPlayerDamage
                        : null,
                ownershipSharing != null ? ownershipSharing.enabled : null,
                ownershipSharing != null ? trimToNull(ownershipSharing.highestLevel) : null,
                simpleClaims != null ? trimToNull(simpleClaims.provider) : null
        );
    }

    private static boolean hasTelemetrySettings(@Nullable GlobalSettingsDocument document) {
        return document != null
                && document.telemetry != null
                && (document.telemetry.enabled != null || document.telemetry.breadcrumbsEnabled != null);
    }

    @Nullable
    private static TelemetrySection readLegacyTelemetrySettings(@Nonnull Path file, @Nullable HytaleLogger logger) {
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            if (raw.isBlank()) {
                return null;
            }
            TelemetrySection section = raw.trim().startsWith("{")
                    ? parseLegacyTelemetryJson(raw)
                    : parseLegacyTelemetryText(raw);
            return hasTelemetryValues(section) ? section : null;
        } catch (Exception ex) {
            if (logger != null) {
                logger.at(Level.WARNING).withCause(ex).log("Unable to read legacy Tamework telemetry settings file " + file + ".");
            }
            return null;
        }
    }

    @Nullable
    private static TelemetrySection parseLegacyTelemetryJson(@Nonnull String raw) {
        JsonElement parsed = JsonParser.parseString(raw);
        if (parsed == null || !parsed.isJsonObject()) {
            return null;
        }
        JsonObject object = parsed.getAsJsonObject();
        TelemetrySection section = new TelemetrySection();
        section.enabled = optionalBoolean(object, "enabled");
        section.breadcrumbsEnabled = firstBoolean(object, "breadcrumbsEnabled", "breadcrumbs_enabled");
        return section;
    }

    @Nonnull
    private static TelemetrySection parseLegacyTelemetryText(@Nonnull String raw) {
        TelemetrySection section = new TelemetrySection();
        for (String line : raw.split("\\R")) {
            int separator = line.indexOf('=');
            if (separator < 0) {
                continue;
            }
            String key = line.substring(0, separator).trim();
            Boolean value = parseBoolean(line.substring(separator + 1));
            if (value == null) {
                continue;
            }
            if ("enabled".equalsIgnoreCase(key)) {
                section.enabled = value;
            } else if ("breadcrumbs_enabled".equalsIgnoreCase(key) || "breadcrumbsEnabled".equalsIgnoreCase(key)) {
                section.breadcrumbsEnabled = value;
            }
        }
        return section;
    }

    @Nullable
    private static Boolean firstBoolean(@Nonnull JsonObject object, @Nonnull String... keys) {
        for (String key : keys) {
            Boolean value = optionalBoolean(object, key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    @Nullable
    private static Boolean optionalBoolean(@Nonnull JsonObject object, @Nonnull String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive()) {
            return null;
        }
        try {
            return value.getAsBoolean();
        } catch (Exception ignored) {
            return null;
        }
    }

    @Nullable
    private static Boolean parseBoolean(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String normalized = raw.trim();
        if ("true".equalsIgnoreCase(normalized)) {
            return true;
        }
        if ("false".equalsIgnoreCase(normalized)) {
            return false;
        }
        if ("1".equals(normalized) || "on".equalsIgnoreCase(normalized) || "yes".equalsIgnoreCase(normalized)) {
            return true;
        }
        if ("0".equals(normalized) || "off".equalsIgnoreCase(normalized) || "no".equalsIgnoreCase(normalized)) {
            return false;
        }
        return null;
    }

    private static boolean hasTelemetryValues(@Nullable TelemetrySection section) {
        return section != null && (section.enabled != null || section.breadcrumbsEnabled != null);
    }

    /**
     * Fully-specified curated /tw settings snapshot used for persistence.
     */
    public record GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                         @Nonnull String populationPerPlayerLimitScope,
                                         boolean simpleClaimsEnabled,
                                         int simpleClaimsLimitPerClaimChunk,
                                         int simpleClaimsLimitPerClaimTotal,
                                         boolean simpleClaimsBreedingRequiresClaim,
                                         boolean simpleClaimsProtectTamedFromNonMembers,
                                         boolean blockOwnerDamage,
                                         boolean blockAllPlayerDamageIfOwned,
                                         boolean invulnerableIfOwned,
                                         @Nonnull String captureItemOwnership,
                                          boolean captureRequiresOwner,
                                          boolean spawnRequiresOwner,
                                          boolean interactionRequiresOwner,
                                          boolean linkingRequiresOwner,
                                          boolean needsEnabled,
                                          @Nonnull String needsResourceMode,
                                          @Nonnull String needsTickPolicyMode,
                                          double needsOwnerOfflineGraceHours,
                                          double needsOwnerOfflineDecayMultiplier,
                                          boolean needsDamageEnabled,
                                          @Nonnull String needsDamageModel,
                                          @Nonnull String needsDamageDualNeedRule,
                                          double needsStarvationDamagePerMinute,
                                          double needsDehydrationDamagePerMinute,
                                          boolean needsDamageLethal,
                                          boolean happinessEnabled,
                                          boolean passiveBreedingEnabled,
                                          boolean breedingRequiresHappiness,
                                          boolean breedingGenderEnabled,
                                          boolean traitsEnabled,
                                          boolean levelingEnabled,
                                          boolean talentsEnabled,
                                          boolean reviveSystemEnabled,
                                          boolean recallTeleportingEnabled,
                                          boolean telemetryEnabled,
                                          boolean telemetryBreadcrumbsEnabled,
                                          @Nonnull String animalAgingMode,
                                          boolean animalOldAgeDeathEnabled,
                                          int commandPanelCardsPerPage,
                                         int populationLimitPerPlayerDeployedTotal,
                                         boolean mountedFlightUnlimitedVigour,
                                         boolean blockNonOwnerPlayerDamage,
                                         boolean sharingEnabled,
                                         @Nonnull String sharingHighestLevel,
                                         @Nonnull String claimMod) {

        /** Compatibility constructor for callers compiled before the claim mod choice: the claim mod is chosen automatically. */
        public GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                      @Nonnull String populationPerPlayerLimitScope,
                                      boolean simpleClaimsEnabled,
                                      int simpleClaimsLimitPerClaimChunk,
                                      int simpleClaimsLimitPerClaimTotal,
                                      boolean simpleClaimsBreedingRequiresClaim,
                                      boolean simpleClaimsProtectTamedFromNonMembers,
                                      boolean blockOwnerDamage,
                                      boolean blockAllPlayerDamageIfOwned,
                                      boolean invulnerableIfOwned,
                                      @Nonnull String captureItemOwnership,
                                      boolean captureRequiresOwner,
                                      boolean spawnRequiresOwner,
                                      boolean interactionRequiresOwner,
                                      boolean linkingRequiresOwner,
                                      boolean needsEnabled,
                                      @Nonnull String needsResourceMode,
                                      @Nonnull String needsTickPolicyMode,
                                      double needsOwnerOfflineGraceHours,
                                      double needsOwnerOfflineDecayMultiplier,
                                      boolean needsDamageEnabled,
                                      @Nonnull String needsDamageModel,
                                      @Nonnull String needsDamageDualNeedRule,
                                      double needsStarvationDamagePerMinute,
                                      double needsDehydrationDamagePerMinute,
                                      boolean needsDamageLethal,
                                      boolean happinessEnabled,
                                      boolean passiveBreedingEnabled,
                                      boolean breedingRequiresHappiness,
                                      boolean breedingGenderEnabled,
                                      boolean traitsEnabled,
                                      boolean levelingEnabled,
                                      boolean talentsEnabled,
                                      boolean reviveSystemEnabled,
                                      boolean recallTeleportingEnabled,
                                      boolean telemetryEnabled,
                                      boolean telemetryBreadcrumbsEnabled,
                                      @Nonnull String animalAgingMode,
                                      boolean animalOldAgeDeathEnabled,
                                      int commandPanelCardsPerPage,
                                      int populationLimitPerPlayerDeployedTotal,
                                      boolean mountedFlightUnlimitedVigour,
                                      boolean blockNonOwnerPlayerDamage,
                                      boolean sharingEnabled,
                                      @Nonnull String sharingHighestLevel) {
            this(
                populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope,
                simpleClaimsEnabled, simpleClaimsLimitPerClaimChunk,
                simpleClaimsLimitPerClaimTotal, simpleClaimsBreedingRequiresClaim,
                simpleClaimsProtectTamedFromNonMembers, blockOwnerDamage,
                blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureItemOwnership,
                captureRequiresOwner, spawnRequiresOwner, interactionRequiresOwner,
                linkingRequiresOwner, needsEnabled, needsResourceMode, needsTickPolicyMode,
                needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier, needsDamageEnabled,
                needsDamageModel, needsDamageDualNeedRule, needsStarvationDamagePerMinute,
                needsDehydrationDamagePerMinute, needsDamageLethal, happinessEnabled,
                passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled,
                traitsEnabled, levelingEnabled, talentsEnabled, reviveSystemEnabled,
                recallTeleportingEnabled, telemetryEnabled, telemetryBreadcrumbsEnabled,
                animalAgingMode, animalOldAgeDeathEnabled, commandPanelCardsPerPage,
                populationLimitPerPlayerDeployedTotal, mountedFlightUnlimitedVigour,
                blockNonOwnerPlayerDamage, sharingEnabled, sharingHighestLevel,
                ClaimModChoice.AUTOMATIC.toConfigValue());
        }

        /** Compatibility constructor for callers compiled before the sharing settings: sharing is on, up to Manager. */
        public GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                      @Nonnull String populationPerPlayerLimitScope,
                                      boolean simpleClaimsEnabled,
                                      int simpleClaimsLimitPerClaimChunk,
                                      int simpleClaimsLimitPerClaimTotal,
                                      boolean simpleClaimsBreedingRequiresClaim,
                                      boolean simpleClaimsProtectTamedFromNonMembers,
                                      boolean blockOwnerDamage,
                                      boolean blockAllPlayerDamageIfOwned,
                                      boolean invulnerableIfOwned,
                                      @Nonnull String captureItemOwnership,
                                      boolean captureRequiresOwner,
                                      boolean spawnRequiresOwner,
                                      boolean interactionRequiresOwner,
                                      boolean linkingRequiresOwner,
                                      boolean needsEnabled,
                                      @Nonnull String needsResourceMode,
                                      @Nonnull String needsTickPolicyMode,
                                      double needsOwnerOfflineGraceHours,
                                      double needsOwnerOfflineDecayMultiplier,
                                      boolean needsDamageEnabled,
                                      @Nonnull String needsDamageModel,
                                      @Nonnull String needsDamageDualNeedRule,
                                      double needsStarvationDamagePerMinute,
                                      double needsDehydrationDamagePerMinute,
                                      boolean needsDamageLethal,
                                      boolean happinessEnabled,
                                      boolean passiveBreedingEnabled,
                                      boolean breedingRequiresHappiness,
                                      boolean breedingGenderEnabled,
                                      boolean traitsEnabled,
                                      boolean levelingEnabled,
                                      boolean talentsEnabled,
                                      boolean reviveSystemEnabled,
                                      boolean recallTeleportingEnabled,
                                      boolean telemetryEnabled,
                                      boolean telemetryBreadcrumbsEnabled,
                                      @Nonnull String animalAgingMode,
                                      boolean animalOldAgeDeathEnabled,
                                      int commandPanelCardsPerPage,
                                      int populationLimitPerPlayerDeployedTotal,
                                      boolean mountedFlightUnlimitedVigour,
                                      boolean blockNonOwnerPlayerDamage) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope,
                    simpleClaimsEnabled, simpleClaimsLimitPerClaimChunk,
                    simpleClaimsLimitPerClaimTotal, simpleClaimsBreedingRequiresClaim,
                    simpleClaimsProtectTamedFromNonMembers, blockOwnerDamage,
                    blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureItemOwnership,
                    captureRequiresOwner, spawnRequiresOwner, interactionRequiresOwner,
                    linkingRequiresOwner, needsEnabled, needsResourceMode, needsTickPolicyMode,
                    needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier,
                    needsDamageEnabled, needsDamageModel, needsDamageDualNeedRule,
                    needsStarvationDamagePerMinute, needsDehydrationDamagePerMinute,
                    needsDamageLethal, happinessEnabled, passiveBreedingEnabled,
                    breedingRequiresHappiness, breedingGenderEnabled, traitsEnabled,
                    levelingEnabled, talentsEnabled, reviveSystemEnabled, recallTeleportingEnabled,
                    telemetryEnabled, telemetryBreadcrumbsEnabled, animalAgingMode,
                    animalOldAgeDeathEnabled, commandPanelCardsPerPage,
                    populationLimitPerPlayerDeployedTotal, mountedFlightUnlimitedVigour,
                    blockNonOwnerPlayerDamage, true, AccessLevel.MANAGER.name());
        }

        /** Compatibility constructor for callers compiled before the non-owner player damage setting: non-owners can still deal damage. */
        public GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                      @Nonnull String populationPerPlayerLimitScope,
                                      boolean simpleClaimsEnabled,
                                      int simpleClaimsLimitPerClaimChunk,
                                      int simpleClaimsLimitPerClaimTotal,
                                      boolean simpleClaimsBreedingRequiresClaim,
                                      boolean simpleClaimsProtectTamedFromNonMembers,
                                      boolean blockOwnerDamage,
                                      boolean blockAllPlayerDamageIfOwned,
                                      boolean invulnerableIfOwned,
                                      @Nonnull String captureItemOwnership,
                                      boolean captureRequiresOwner,
                                      boolean spawnRequiresOwner,
                                      boolean interactionRequiresOwner,
                                      boolean linkingRequiresOwner,
                                      boolean needsEnabled,
                                      @Nonnull String needsResourceMode,
                                      @Nonnull String needsTickPolicyMode,
                                      double needsOwnerOfflineGraceHours,
                                      double needsOwnerOfflineDecayMultiplier,
                                      boolean needsDamageEnabled,
                                      @Nonnull String needsDamageModel,
                                      @Nonnull String needsDamageDualNeedRule,
                                      double needsStarvationDamagePerMinute,
                                      double needsDehydrationDamagePerMinute,
                                      boolean needsDamageLethal,
                                      boolean happinessEnabled,
                                      boolean passiveBreedingEnabled,
                                      boolean breedingRequiresHappiness,
                                      boolean breedingGenderEnabled,
                                      boolean traitsEnabled,
                                      boolean levelingEnabled,
                                      boolean talentsEnabled,
                                      boolean reviveSystemEnabled,
                                      boolean recallTeleportingEnabled,
                                      boolean telemetryEnabled,
                                      boolean telemetryBreadcrumbsEnabled,
                                      @Nonnull String animalAgingMode,
                                      boolean animalOldAgeDeathEnabled,
                                      int commandPanelCardsPerPage,
                                      int populationLimitPerPlayerDeployedTotal,
                                      boolean mountedFlightUnlimitedVigour) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope,
                    simpleClaimsEnabled, simpleClaimsLimitPerClaimChunk,
                    simpleClaimsLimitPerClaimTotal, simpleClaimsBreedingRequiresClaim,
                    simpleClaimsProtectTamedFromNonMembers, blockOwnerDamage,
                    blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureItemOwnership,
                    captureRequiresOwner, spawnRequiresOwner, interactionRequiresOwner,
                    linkingRequiresOwner, needsEnabled, needsResourceMode, needsTickPolicyMode,
                    needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier,
                    needsDamageEnabled, needsDamageModel, needsDamageDualNeedRule,
                    needsStarvationDamagePerMinute, needsDehydrationDamagePerMinute,
                    needsDamageLethal, happinessEnabled, passiveBreedingEnabled,
                    breedingRequiresHappiness, breedingGenderEnabled, traitsEnabled,
                    levelingEnabled, talentsEnabled, reviveSystemEnabled, recallTeleportingEnabled,
                    telemetryEnabled, telemetryBreadcrumbsEnabled, animalAgingMode,
                    animalOldAgeDeathEnabled, commandPanelCardsPerPage,
                    populationLimitPerPlayerDeployedTotal, mountedFlightUnlimitedVigour, false);
        }

        /** Compatibility constructor for callers compiled before the unlimited flight Vigour setting: Vigour stays limited. */
        public GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                      @Nonnull String populationPerPlayerLimitScope,
                                      boolean simpleClaimsEnabled,
                                      int simpleClaimsLimitPerClaimChunk,
                                      int simpleClaimsLimitPerClaimTotal,
                                      boolean simpleClaimsBreedingRequiresClaim,
                                      boolean simpleClaimsProtectTamedFromNonMembers,
                                      boolean blockOwnerDamage,
                                      boolean blockAllPlayerDamageIfOwned,
                                      boolean invulnerableIfOwned,
                                      @Nonnull String captureItemOwnership,
                                      boolean captureRequiresOwner,
                                      boolean spawnRequiresOwner,
                                      boolean interactionRequiresOwner,
                                      boolean linkingRequiresOwner,
                                      boolean needsEnabled,
                                      @Nonnull String needsResourceMode,
                                      @Nonnull String needsTickPolicyMode,
                                      double needsOwnerOfflineGraceHours,
                                      double needsOwnerOfflineDecayMultiplier,
                                      boolean needsDamageEnabled,
                                      @Nonnull String needsDamageModel,
                                      @Nonnull String needsDamageDualNeedRule,
                                      double needsStarvationDamagePerMinute,
                                      double needsDehydrationDamagePerMinute,
                                      boolean needsDamageLethal,
                                      boolean happinessEnabled,
                                      boolean passiveBreedingEnabled,
                                      boolean breedingRequiresHappiness,
                                      boolean breedingGenderEnabled,
                                      boolean traitsEnabled,
                                      boolean levelingEnabled,
                                      boolean talentsEnabled,
                                      boolean reviveSystemEnabled,
                                      boolean recallTeleportingEnabled,
                                      boolean telemetryEnabled,
                                      boolean telemetryBreadcrumbsEnabled,
                                      @Nonnull String animalAgingMode,
                                      boolean animalOldAgeDeathEnabled,
                                      int commandPanelCardsPerPage,
                                      int populationLimitPerPlayerDeployedTotal) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope,
                    simpleClaimsEnabled, simpleClaimsLimitPerClaimChunk,
                    simpleClaimsLimitPerClaimTotal, simpleClaimsBreedingRequiresClaim,
                    simpleClaimsProtectTamedFromNonMembers, blockOwnerDamage,
                    blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureItemOwnership,
                    captureRequiresOwner, spawnRequiresOwner, interactionRequiresOwner,
                    linkingRequiresOwner, needsEnabled, needsResourceMode, needsTickPolicyMode,
                    needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier,
                    needsDamageEnabled, needsDamageModel, needsDamageDualNeedRule,
                    needsStarvationDamagePerMinute, needsDehydrationDamagePerMinute,
                    needsDamageLethal, happinessEnabled, passiveBreedingEnabled,
                    breedingRequiresHappiness, breedingGenderEnabled, traitsEnabled,
                    levelingEnabled, talentsEnabled, reviveSystemEnabled, recallTeleportingEnabled,
                    telemetryEnabled, telemetryBreadcrumbsEnabled, animalAgingMode,
                    animalOldAgeDeathEnabled, commandPanelCardsPerPage,
                    populationLimitPerPlayerDeployedTotal, false);
        }

        /** Compatibility constructor for callers compiled before the per-player deployed limit: no deployed limit. */
        public GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                      @Nonnull String populationPerPlayerLimitScope,
                                      boolean simpleClaimsEnabled,
                                      int simpleClaimsLimitPerClaimChunk,
                                      int simpleClaimsLimitPerClaimTotal,
                                      boolean simpleClaimsBreedingRequiresClaim,
                                      boolean simpleClaimsProtectTamedFromNonMembers,
                                      boolean blockOwnerDamage,
                                      boolean blockAllPlayerDamageIfOwned,
                                      boolean invulnerableIfOwned,
                                      @Nonnull String captureItemOwnership,
                                      boolean captureRequiresOwner,
                                      boolean spawnRequiresOwner,
                                      boolean interactionRequiresOwner,
                                      boolean linkingRequiresOwner,
                                      boolean needsEnabled,
                                      @Nonnull String needsResourceMode,
                                      @Nonnull String needsTickPolicyMode,
                                      double needsOwnerOfflineGraceHours,
                                      double needsOwnerOfflineDecayMultiplier,
                                      boolean needsDamageEnabled,
                                      @Nonnull String needsDamageModel,
                                      @Nonnull String needsDamageDualNeedRule,
                                      double needsStarvationDamagePerMinute,
                                      double needsDehydrationDamagePerMinute,
                                      boolean needsDamageLethal,
                                      boolean happinessEnabled,
                                      boolean passiveBreedingEnabled,
                                      boolean breedingRequiresHappiness,
                                      boolean breedingGenderEnabled,
                                      boolean traitsEnabled,
                                      boolean levelingEnabled,
                                      boolean talentsEnabled,
                                      boolean reviveSystemEnabled,
                                      boolean recallTeleportingEnabled,
                                      boolean telemetryEnabled,
                                      boolean telemetryBreadcrumbsEnabled,
                                      @Nonnull String animalAgingMode,
                                      boolean animalOldAgeDeathEnabled,
                                      int commandPanelCardsPerPage) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope, simpleClaimsEnabled,
                    simpleClaimsLimitPerClaimChunk, simpleClaimsLimitPerClaimTotal,
                    simpleClaimsBreedingRequiresClaim, simpleClaimsProtectTamedFromNonMembers,
                    blockOwnerDamage, blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureItemOwnership,
                    captureRequiresOwner, spawnRequiresOwner, interactionRequiresOwner, linkingRequiresOwner,
                    needsEnabled, needsResourceMode, needsTickPolicyMode, needsOwnerOfflineGraceHours,
                    needsOwnerOfflineDecayMultiplier, needsDamageEnabled, needsDamageModel,
                    needsDamageDualNeedRule, needsStarvationDamagePerMinute, needsDehydrationDamagePerMinute,
                    needsDamageLethal, happinessEnabled, passiveBreedingEnabled, breedingRequiresHappiness,
                    breedingGenderEnabled, traitsEnabled, levelingEnabled, talentsEnabled,
                    reviveSystemEnabled, recallTeleportingEnabled, telemetryEnabled,
                    telemetryBreadcrumbsEnabled, animalAgingMode, animalOldAgeDeathEnabled,
                    commandPanelCardsPerPage, 0);
        }
        /** Compatibility constructor for callers compiled before the capture item ownership mode. */
        public GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                      @Nonnull String populationPerPlayerLimitScope,
                                      boolean simpleClaimsEnabled,
                                      int simpleClaimsLimitPerClaimChunk,
                                      int simpleClaimsLimitPerClaimTotal,
                                      boolean simpleClaimsBreedingRequiresClaim,
                                      boolean simpleClaimsProtectTamedFromNonMembers,
                                      boolean blockOwnerDamage,
                                      boolean blockAllPlayerDamageIfOwned,
                                      boolean invulnerableIfOwned,
                                      boolean captureClearsOwner,
                                      boolean spawnSetsOwner,
                                      boolean captureRequiresOwner,
                                      boolean spawnRequiresOwner,
                                      boolean interactionRequiresOwner,
                                      boolean linkingRequiresOwner,
                                      boolean needsEnabled,
                                      @Nonnull String needsResourceMode,
                                      @Nonnull String needsTickPolicyMode,
                                      double needsOwnerOfflineGraceHours,
                                      double needsOwnerOfflineDecayMultiplier,
                                      boolean needsDamageEnabled,
                                      @Nonnull String needsDamageModel,
                                      @Nonnull String needsDamageDualNeedRule,
                                      double needsStarvationDamagePerMinute,
                                      double needsDehydrationDamagePerMinute,
                                      boolean needsDamageLethal,
                                      boolean happinessEnabled,
                                      boolean passiveBreedingEnabled,
                                      boolean breedingRequiresHappiness,
                                      boolean breedingGenderEnabled,
                                      boolean traitsEnabled,
                                      boolean levelingEnabled,
                                      boolean talentsEnabled,
                                      boolean reviveSystemEnabled,
                                      boolean recallTeleportingEnabled,
                                      boolean telemetryEnabled,
                                      boolean telemetryBreadcrumbsEnabled,
                                      @Nonnull String animalAgingMode,
                                      boolean animalOldAgeDeathEnabled,
                                      int commandPanelCardsPerPage) {
            this(populationLimitPerPlayerOwnedTotal,
                    populationPerPlayerLimitScope,
                    simpleClaimsEnabled,
                    simpleClaimsLimitPerClaimChunk,
                    simpleClaimsLimitPerClaimTotal,
                    simpleClaimsBreedingRequiresClaim,
                    simpleClaimsProtectTamedFromNonMembers,
                    blockOwnerDamage,
                    blockAllPlayerDamageIfOwned,
                    invulnerableIfOwned,
                    CaptureItemOwnershipMode.fromLegacy(captureClearsOwner, spawnSetsOwner).toConfigValue(),
                    captureRequiresOwner,
                    spawnRequiresOwner,
                    interactionRequiresOwner,
                    linkingRequiresOwner,
                    needsEnabled,
                    needsResourceMode,
                    needsTickPolicyMode,
                    needsOwnerOfflineGraceHours,
                    needsOwnerOfflineDecayMultiplier,
                    needsDamageEnabled,
                    needsDamageModel,
                    needsDamageDualNeedRule,
                    needsStarvationDamagePerMinute,
                    needsDehydrationDamagePerMinute,
                    needsDamageLethal,
                    happinessEnabled,
                    passiveBreedingEnabled,
                    breedingRequiresHappiness,
                    breedingGenderEnabled,
                    traitsEnabled,
                    levelingEnabled,
                    talentsEnabled,
                    reviveSystemEnabled,
                    recallTeleportingEnabled,
                    telemetryEnabled,
                    telemetryBreadcrumbsEnabled,
                    animalAgingMode,
                    animalOldAgeDeathEnabled,
                    commandPanelCardsPerPage);
        }

        /** Compatibility constructor for callers compiled before command-panel pagination settings. */
        public GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                      @Nonnull String populationPerPlayerLimitScope,
                                      boolean simpleClaimsEnabled,
                                      int simpleClaimsLimitPerClaimChunk,
                                      int simpleClaimsLimitPerClaimTotal,
                                      boolean simpleClaimsBreedingRequiresClaim,
                                      boolean simpleClaimsProtectTamedFromNonMembers,
                                      boolean blockOwnerDamage,
                                      boolean blockAllPlayerDamageIfOwned,
                                      boolean invulnerableIfOwned,
                                      boolean captureClearsOwner,
                                      boolean spawnSetsOwner,
                                      boolean captureRequiresOwner,
                                      boolean spawnRequiresOwner,
                                      boolean interactionRequiresOwner,
                                      boolean linkingRequiresOwner,
                                      boolean needsEnabled,
                                      @Nonnull String needsResourceMode,
                                      @Nonnull String needsTickPolicyMode,
                                      double needsOwnerOfflineGraceHours,
                                      double needsOwnerOfflineDecayMultiplier,
                                      boolean needsDamageEnabled,
                                      @Nonnull String needsDamageModel,
                                      @Nonnull String needsDamageDualNeedRule,
                                      double needsStarvationDamagePerMinute,
                                      double needsDehydrationDamagePerMinute,
                                      boolean needsDamageLethal,
                                      boolean happinessEnabled,
                                      boolean passiveBreedingEnabled,
                                      boolean breedingRequiresHappiness,
                                      boolean breedingGenderEnabled,
                                      boolean traitsEnabled,
                                      boolean levelingEnabled,
                                      boolean talentsEnabled,
                                      boolean reviveSystemEnabled,
                                      boolean recallTeleportingEnabled,
                                      boolean telemetryEnabled,
                                      boolean telemetryBreadcrumbsEnabled,
                                      @Nonnull String animalAgingMode,
                                      boolean animalOldAgeDeathEnabled) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope, simpleClaimsEnabled,
                    simpleClaimsLimitPerClaimChunk, simpleClaimsLimitPerClaimTotal,
                    simpleClaimsBreedingRequiresClaim, simpleClaimsProtectTamedFromNonMembers,
                    blockOwnerDamage, blockAllPlayerDamageIfOwned, invulnerableIfOwned,
                    CaptureItemOwnershipMode.fromLegacy(captureClearsOwner, spawnSetsOwner).toConfigValue(),
                    captureRequiresOwner, spawnRequiresOwner,
                    interactionRequiresOwner, linkingRequiresOwner, needsEnabled, needsResourceMode,
                    needsTickPolicyMode, needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier,
                    needsDamageEnabled, needsDamageModel, needsDamageDualNeedRule,
                    needsStarvationDamagePerMinute, needsDehydrationDamagePerMinute, needsDamageLethal,
                    happinessEnabled, passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled,
                    traitsEnabled, levelingEnabled, talentsEnabled, reviveSystemEnabled,
                    recallTeleportingEnabled, telemetryEnabled, telemetryBreadcrumbsEnabled,
                    animalAgingMode, animalOldAgeDeathEnabled, 50);
        }

        /** Compatibility constructor for callers that do not yet select lifecycle settings. */
        public GlobalSettingsSnapshot(int populationLimitPerPlayerOwnedTotal,
                                      @Nonnull String populationPerPlayerLimitScope,
                                      boolean simpleClaimsEnabled,
                                      int simpleClaimsLimitPerClaimChunk,
                                      int simpleClaimsLimitPerClaimTotal,
                                      boolean simpleClaimsBreedingRequiresClaim,
                                      boolean simpleClaimsProtectTamedFromNonMembers,
                                      boolean blockOwnerDamage,
                                      boolean blockAllPlayerDamageIfOwned,
                                      boolean invulnerableIfOwned,
                                      boolean captureClearsOwner,
                                      boolean spawnSetsOwner,
                                      boolean captureRequiresOwner,
                                      boolean spawnRequiresOwner,
                                      boolean interactionRequiresOwner,
                                      boolean linkingRequiresOwner,
                                      boolean needsEnabled,
                                      @Nonnull String needsResourceMode,
                                      @Nonnull String needsTickPolicyMode,
                                      double needsOwnerOfflineGraceHours,
                                      double needsOwnerOfflineDecayMultiplier,
                                      boolean needsDamageEnabled,
                                      @Nonnull String needsDamageModel,
                                      @Nonnull String needsDamageDualNeedRule,
                                      double needsStarvationDamagePerMinute,
                                      double needsDehydrationDamagePerMinute,
                                      boolean needsDamageLethal,
                                      boolean happinessEnabled,
                                      boolean passiveBreedingEnabled,
                                      boolean breedingRequiresHappiness,
                                      boolean breedingGenderEnabled,
                                      boolean traitsEnabled,
                                      boolean levelingEnabled,
                                      boolean talentsEnabled,
                                      boolean reviveSystemEnabled,
                                      boolean recallTeleportingEnabled,
                                      boolean telemetryEnabled,
                                      boolean telemetryBreadcrumbsEnabled) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope, simpleClaimsEnabled,
                    simpleClaimsLimitPerClaimChunk, simpleClaimsLimitPerClaimTotal,
                    simpleClaimsBreedingRequiresClaim, simpleClaimsProtectTamedFromNonMembers,
                    blockOwnerDamage, blockAllPlayerDamageIfOwned, invulnerableIfOwned,
                    captureClearsOwner, spawnSetsOwner,
                    captureRequiresOwner, spawnRequiresOwner,
                    interactionRequiresOwner, linkingRequiresOwner, needsEnabled, needsResourceMode,
                    needsTickPolicyMode, needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier,
                    needsDamageEnabled, needsDamageModel, needsDamageDualNeedRule,
                    needsStarvationDamagePerMinute, needsDehydrationDamagePerMinute, needsDamageLethal,
                    happinessEnabled, passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled,
                    traitsEnabled, levelingEnabled, talentsEnabled, reviveSystemEnabled,
                    recallTeleportingEnabled, telemetryEnabled, telemetryBreadcrumbsEnabled,
                    "FREEZE_AT_PRIME", false);
        }

        /**
         * Retired with the capture item ownership mode: a capture never clears the owner.
         *
         * @deprecated use {@link #captureItemOwnership()}
         */
        @Deprecated
        public boolean captureClearsOwner() {
            return false;
        }

        /**
         * Retired with the capture item ownership mode. True when a release by a player who is
         * not the owner makes that player the owner (every mode except {@code OWNER_ONLY}).
         *
         * @deprecated use {@link #captureItemOwnership()}
         */
        @Deprecated
        public boolean spawnSetsOwner() {
            return CaptureItemOwnershipMode.fromConfigValue(captureItemOwnership)
                    != CaptureItemOwnershipMode.OWNER_ONLY;
        }
    }

    /**
     * Optional override values loaded from the JSON settings document. {@code captureClearsOwner}
     * and {@code spawnSetsOwner} are retired: they are read only so a file without
     * {@code captureItemOwnership} maps to a {@link CaptureItemOwnershipMode}.
     */
    public record GlobalOverrides(@Nullable Integer populationLimitPerPlayerOwnedTotal,
                                  @Nullable String populationPerPlayerLimitScope,
                                  @Nullable Boolean simpleClaimsEnabled,
                                  @Nullable Integer simpleClaimsLimitPerClaimChunk,
                                  @Nullable Integer simpleClaimsLimitPerClaimTotal,
                                  @Nullable Boolean simpleClaimsBreedingRequiresClaim,
                                  @Nullable Boolean simpleClaimsProtectTamedFromNonMembers,
                                  @Nullable Boolean blockOwnerDamage,
                                  @Nullable Boolean blockAllPlayerDamageIfOwned,
                                  @Nullable Boolean invulnerableIfOwned,
                                  @Nullable Boolean captureClearsOwner,
                                  @Nullable Boolean spawnSetsOwner,
                                   @Nullable Boolean captureRequiresOwner,
                                   @Nullable Boolean spawnRequiresOwner,
                                   @Nullable Boolean interactionRequiresOwner,
                                   @Nullable Boolean linkingRequiresOwner,
                                   @Nullable Boolean needsEnabled,
                                   @Nullable String needsResourceMode,
                                   @Nullable String needsTickPolicyMode,
                                   @Nullable Double needsOwnerOfflineGraceHours,
                                   @Nullable Double needsOwnerOfflineDecayMultiplier,
                                   @Nullable Boolean needsDamageEnabled,
                                   @Nullable String needsDamageModel,
                                   @Nullable String needsDamageDualNeedRule,
                                   @Nullable Double needsStarvationDamagePerMinute,
                                   @Nullable Double needsDehydrationDamagePerMinute,
                                   @Nullable Boolean needsDamageLethal,
                                   @Nullable Boolean happinessEnabled,
                                   @Nullable Boolean passiveBreedingEnabled,
                                   @Nullable Boolean breedingRequiresHappiness,
                                   @Nullable Boolean breedingGenderEnabled,
                                   @Nullable Boolean traitsEnabled,
                                   @Nullable Boolean levelingEnabled,
                                   @Nullable Boolean talentsEnabled,
                                   @Nullable Boolean reviveSystemEnabled,
                                   @Nullable Boolean recallTeleportingEnabled,
                                   @Nullable Boolean telemetryEnabled,
                                   @Nullable Boolean telemetryBreadcrumbsEnabled,
                                   @Nullable String animalAgingMode,
                                   @Nullable Boolean animalOldAgeDeathEnabled,
                                   @Nullable Integer commandPanelCardsPerPage,
                                   @Nullable String captureItemOwnership,
                                  @Nullable Integer populationLimitPerPlayerDeployedTotal,
                                  @Nullable Boolean mountedFlightUnlimitedVigour,
                                  @Nullable Boolean blockNonOwnerPlayerDamage,
                                  @Nullable Boolean sharingEnabled,
                                  @Nullable String sharingHighestLevel,
                                  @Nullable String claimMod) {

        /** Compatibility constructor for callers compiled before the claim mod choice. */
        public GlobalOverrides(@Nullable Integer populationLimitPerPlayerOwnedTotal,
                               @Nullable String populationPerPlayerLimitScope,
                               @Nullable Boolean simpleClaimsEnabled,
                               @Nullable Integer simpleClaimsLimitPerClaimChunk,
                               @Nullable Integer simpleClaimsLimitPerClaimTotal,
                               @Nullable Boolean simpleClaimsBreedingRequiresClaim,
                               @Nullable Boolean simpleClaimsProtectTamedFromNonMembers,
                               @Nullable Boolean blockOwnerDamage,
                               @Nullable Boolean blockAllPlayerDamageIfOwned,
                               @Nullable Boolean invulnerableIfOwned,
                               @Nullable Boolean captureClearsOwner,
                               @Nullable Boolean spawnSetsOwner,
                               @Nullable Boolean captureRequiresOwner,
                               @Nullable Boolean spawnRequiresOwner,
                               @Nullable Boolean interactionRequiresOwner,
                               @Nullable Boolean linkingRequiresOwner,
                               @Nullable Boolean needsEnabled,
                               @Nullable String needsResourceMode,
                               @Nullable String needsTickPolicyMode,
                               @Nullable Double needsOwnerOfflineGraceHours,
                               @Nullable Double needsOwnerOfflineDecayMultiplier,
                               @Nullable Boolean needsDamageEnabled,
                               @Nullable String needsDamageModel,
                               @Nullable String needsDamageDualNeedRule,
                               @Nullable Double needsStarvationDamagePerMinute,
                               @Nullable Double needsDehydrationDamagePerMinute,
                               @Nullable Boolean needsDamageLethal,
                               @Nullable Boolean happinessEnabled,
                               @Nullable Boolean passiveBreedingEnabled,
                               @Nullable Boolean breedingRequiresHappiness,
                               @Nullable Boolean breedingGenderEnabled,
                               @Nullable Boolean traitsEnabled,
                               @Nullable Boolean levelingEnabled,
                               @Nullable Boolean talentsEnabled,
                               @Nullable Boolean reviveSystemEnabled,
                               @Nullable Boolean recallTeleportingEnabled,
                               @Nullable Boolean telemetryEnabled,
                               @Nullable Boolean telemetryBreadcrumbsEnabled,
                               @Nullable String animalAgingMode,
                               @Nullable Boolean animalOldAgeDeathEnabled,
                               @Nullable Integer commandPanelCardsPerPage,
                               @Nullable String captureItemOwnership,
                               @Nullable Integer populationLimitPerPlayerDeployedTotal,
                               @Nullable Boolean mountedFlightUnlimitedVigour,
                               @Nullable Boolean blockNonOwnerPlayerDamage,
                               @Nullable Boolean sharingEnabled,
                               @Nullable String sharingHighestLevel) {
            this(
                populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope,
                simpleClaimsEnabled, simpleClaimsLimitPerClaimChunk,
                simpleClaimsLimitPerClaimTotal, simpleClaimsBreedingRequiresClaim,
                simpleClaimsProtectTamedFromNonMembers, blockOwnerDamage,
                blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureClearsOwner,
                spawnSetsOwner, captureRequiresOwner, spawnRequiresOwner, interactionRequiresOwner,
                linkingRequiresOwner, needsEnabled, needsResourceMode, needsTickPolicyMode,
                needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier, needsDamageEnabled,
                needsDamageModel, needsDamageDualNeedRule, needsStarvationDamagePerMinute,
                needsDehydrationDamagePerMinute, needsDamageLethal, happinessEnabled,
                passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled,
                traitsEnabled, levelingEnabled, talentsEnabled, reviveSystemEnabled,
                recallTeleportingEnabled, telemetryEnabled, telemetryBreadcrumbsEnabled,
                animalAgingMode, animalOldAgeDeathEnabled, commandPanelCardsPerPage,
                captureItemOwnership, populationLimitPerPlayerDeployedTotal,
                mountedFlightUnlimitedVigour, blockNonOwnerPlayerDamage, sharingEnabled,
                sharingHighestLevel, null);
        }

        /** Compatibility constructor for callers compiled before the sharing settings. */
        public GlobalOverrides(@Nullable Integer populationLimitPerPlayerOwnedTotal,
                               @Nullable String populationPerPlayerLimitScope,
                               @Nullable Boolean simpleClaimsEnabled,
                               @Nullable Integer simpleClaimsLimitPerClaimChunk,
                               @Nullable Integer simpleClaimsLimitPerClaimTotal,
                               @Nullable Boolean simpleClaimsBreedingRequiresClaim,
                               @Nullable Boolean simpleClaimsProtectTamedFromNonMembers,
                               @Nullable Boolean blockOwnerDamage,
                               @Nullable Boolean blockAllPlayerDamageIfOwned,
                               @Nullable Boolean invulnerableIfOwned,
                               @Nullable Boolean captureClearsOwner,
                               @Nullable Boolean spawnSetsOwner,
                               @Nullable Boolean captureRequiresOwner,
                               @Nullable Boolean spawnRequiresOwner,
                               @Nullable Boolean interactionRequiresOwner,
                               @Nullable Boolean linkingRequiresOwner,
                               @Nullable Boolean needsEnabled,
                               @Nullable String needsResourceMode,
                               @Nullable String needsTickPolicyMode,
                               @Nullable Double needsOwnerOfflineGraceHours,
                               @Nullable Double needsOwnerOfflineDecayMultiplier,
                               @Nullable Boolean needsDamageEnabled,
                               @Nullable String needsDamageModel,
                               @Nullable String needsDamageDualNeedRule,
                               @Nullable Double needsStarvationDamagePerMinute,
                               @Nullable Double needsDehydrationDamagePerMinute,
                               @Nullable Boolean needsDamageLethal,
                               @Nullable Boolean happinessEnabled,
                               @Nullable Boolean passiveBreedingEnabled,
                               @Nullable Boolean breedingRequiresHappiness,
                               @Nullable Boolean breedingGenderEnabled,
                               @Nullable Boolean traitsEnabled,
                               @Nullable Boolean levelingEnabled,
                               @Nullable Boolean talentsEnabled,
                               @Nullable Boolean reviveSystemEnabled,
                               @Nullable Boolean recallTeleportingEnabled,
                               @Nullable Boolean telemetryEnabled,
                               @Nullable Boolean telemetryBreadcrumbsEnabled,
                               @Nullable String animalAgingMode,
                               @Nullable Boolean animalOldAgeDeathEnabled,
                               @Nullable Integer commandPanelCardsPerPage,
                               @Nullable String captureItemOwnership,
                               @Nullable Integer populationLimitPerPlayerDeployedTotal,
                               @Nullable Boolean mountedFlightUnlimitedVigour,
                               @Nullable Boolean blockNonOwnerPlayerDamage) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope,
                    simpleClaimsEnabled, simpleClaimsLimitPerClaimChunk,
                    simpleClaimsLimitPerClaimTotal, simpleClaimsBreedingRequiresClaim,
                    simpleClaimsProtectTamedFromNonMembers, blockOwnerDamage,
                    blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureClearsOwner,
                    spawnSetsOwner, captureRequiresOwner, spawnRequiresOwner,
                    interactionRequiresOwner, linkingRequiresOwner, needsEnabled,
                    needsResourceMode, needsTickPolicyMode, needsOwnerOfflineGraceHours,
                    needsOwnerOfflineDecayMultiplier, needsDamageEnabled, needsDamageModel,
                    needsDamageDualNeedRule, needsStarvationDamagePerMinute,
                    needsDehydrationDamagePerMinute, needsDamageLethal, happinessEnabled,
                    passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled,
                    traitsEnabled, levelingEnabled, talentsEnabled, reviveSystemEnabled,
                    recallTeleportingEnabled, telemetryEnabled, telemetryBreadcrumbsEnabled,
                    animalAgingMode, animalOldAgeDeathEnabled, commandPanelCardsPerPage,
                    captureItemOwnership, populationLimitPerPlayerDeployedTotal,
                    mountedFlightUnlimitedVigour, blockNonOwnerPlayerDamage, null, null);
        }

        /** Compatibility constructor for callers compiled before the non-owner player damage setting. */
        public GlobalOverrides(@Nullable Integer populationLimitPerPlayerOwnedTotal,
                               @Nullable String populationPerPlayerLimitScope,
                               @Nullable Boolean simpleClaimsEnabled,
                               @Nullable Integer simpleClaimsLimitPerClaimChunk,
                               @Nullable Integer simpleClaimsLimitPerClaimTotal,
                               @Nullable Boolean simpleClaimsBreedingRequiresClaim,
                               @Nullable Boolean simpleClaimsProtectTamedFromNonMembers,
                               @Nullable Boolean blockOwnerDamage,
                               @Nullable Boolean blockAllPlayerDamageIfOwned,
                               @Nullable Boolean invulnerableIfOwned,
                               @Nullable Boolean captureClearsOwner,
                               @Nullable Boolean spawnSetsOwner,
                               @Nullable Boolean captureRequiresOwner,
                               @Nullable Boolean spawnRequiresOwner,
                               @Nullable Boolean interactionRequiresOwner,
                               @Nullable Boolean linkingRequiresOwner,
                               @Nullable Boolean needsEnabled,
                               @Nullable String needsResourceMode,
                               @Nullable String needsTickPolicyMode,
                               @Nullable Double needsOwnerOfflineGraceHours,
                               @Nullable Double needsOwnerOfflineDecayMultiplier,
                               @Nullable Boolean needsDamageEnabled,
                               @Nullable String needsDamageModel,
                               @Nullable String needsDamageDualNeedRule,
                               @Nullable Double needsStarvationDamagePerMinute,
                               @Nullable Double needsDehydrationDamagePerMinute,
                               @Nullable Boolean needsDamageLethal,
                               @Nullable Boolean happinessEnabled,
                               @Nullable Boolean passiveBreedingEnabled,
                               @Nullable Boolean breedingRequiresHappiness,
                               @Nullable Boolean breedingGenderEnabled,
                               @Nullable Boolean traitsEnabled,
                               @Nullable Boolean levelingEnabled,
                               @Nullable Boolean talentsEnabled,
                               @Nullable Boolean reviveSystemEnabled,
                               @Nullable Boolean recallTeleportingEnabled,
                               @Nullable Boolean telemetryEnabled,
                               @Nullable Boolean telemetryBreadcrumbsEnabled,
                               @Nullable String animalAgingMode,
                               @Nullable Boolean animalOldAgeDeathEnabled,
                               @Nullable Integer commandPanelCardsPerPage,
                               @Nullable String captureItemOwnership,
                               @Nullable Integer populationLimitPerPlayerDeployedTotal,
                               @Nullable Boolean mountedFlightUnlimitedVigour) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope,
                    simpleClaimsEnabled, simpleClaimsLimitPerClaimChunk,
                    simpleClaimsLimitPerClaimTotal, simpleClaimsBreedingRequiresClaim,
                    simpleClaimsProtectTamedFromNonMembers, blockOwnerDamage,
                    blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureClearsOwner,
                    spawnSetsOwner, captureRequiresOwner, spawnRequiresOwner,
                    interactionRequiresOwner, linkingRequiresOwner, needsEnabled,
                    needsResourceMode, needsTickPolicyMode, needsOwnerOfflineGraceHours,
                    needsOwnerOfflineDecayMultiplier, needsDamageEnabled, needsDamageModel,
                    needsDamageDualNeedRule, needsStarvationDamagePerMinute,
                    needsDehydrationDamagePerMinute, needsDamageLethal, happinessEnabled,
                    passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled,
                    traitsEnabled, levelingEnabled, talentsEnabled, reviveSystemEnabled,
                    recallTeleportingEnabled, telemetryEnabled, telemetryBreadcrumbsEnabled,
                    animalAgingMode, animalOldAgeDeathEnabled, commandPanelCardsPerPage,
                    captureItemOwnership, populationLimitPerPlayerDeployedTotal,
                    mountedFlightUnlimitedVigour, null);
        }

        /** Compatibility constructor for callers compiled before the unlimited flight Vigour setting. */
        public GlobalOverrides(@Nullable Integer populationLimitPerPlayerOwnedTotal,
                               @Nullable String populationPerPlayerLimitScope,
                               @Nullable Boolean simpleClaimsEnabled,
                               @Nullable Integer simpleClaimsLimitPerClaimChunk,
                               @Nullable Integer simpleClaimsLimitPerClaimTotal,
                               @Nullable Boolean simpleClaimsBreedingRequiresClaim,
                               @Nullable Boolean simpleClaimsProtectTamedFromNonMembers,
                               @Nullable Boolean blockOwnerDamage,
                               @Nullable Boolean blockAllPlayerDamageIfOwned,
                               @Nullable Boolean invulnerableIfOwned,
                               @Nullable Boolean captureClearsOwner,
                               @Nullable Boolean spawnSetsOwner,
                               @Nullable Boolean captureRequiresOwner,
                               @Nullable Boolean spawnRequiresOwner,
                               @Nullable Boolean interactionRequiresOwner,
                               @Nullable Boolean linkingRequiresOwner,
                               @Nullable Boolean needsEnabled,
                               @Nullable String needsResourceMode,
                               @Nullable String needsTickPolicyMode,
                               @Nullable Double needsOwnerOfflineGraceHours,
                               @Nullable Double needsOwnerOfflineDecayMultiplier,
                               @Nullable Boolean needsDamageEnabled,
                               @Nullable String needsDamageModel,
                               @Nullable String needsDamageDualNeedRule,
                               @Nullable Double needsStarvationDamagePerMinute,
                               @Nullable Double needsDehydrationDamagePerMinute,
                               @Nullable Boolean needsDamageLethal,
                               @Nullable Boolean happinessEnabled,
                               @Nullable Boolean passiveBreedingEnabled,
                               @Nullable Boolean breedingRequiresHappiness,
                               @Nullable Boolean breedingGenderEnabled,
                               @Nullable Boolean traitsEnabled,
                               @Nullable Boolean levelingEnabled,
                               @Nullable Boolean talentsEnabled,
                               @Nullable Boolean reviveSystemEnabled,
                               @Nullable Boolean recallTeleportingEnabled,
                               @Nullable Boolean telemetryEnabled,
                               @Nullable Boolean telemetryBreadcrumbsEnabled,
                               @Nullable String animalAgingMode,
                               @Nullable Boolean animalOldAgeDeathEnabled,
                               @Nullable Integer commandPanelCardsPerPage,
                               @Nullable String captureItemOwnership,
                               @Nullable Integer populationLimitPerPlayerDeployedTotal) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope,
                    simpleClaimsEnabled, simpleClaimsLimitPerClaimChunk,
                    simpleClaimsLimitPerClaimTotal, simpleClaimsBreedingRequiresClaim,
                    simpleClaimsProtectTamedFromNonMembers, blockOwnerDamage,
                    blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureClearsOwner,
                    spawnSetsOwner, captureRequiresOwner, spawnRequiresOwner,
                    interactionRequiresOwner, linkingRequiresOwner, needsEnabled, needsResourceMode,
                    needsTickPolicyMode, needsOwnerOfflineGraceHours,
                    needsOwnerOfflineDecayMultiplier, needsDamageEnabled, needsDamageModel,
                    needsDamageDualNeedRule, needsStarvationDamagePerMinute,
                    needsDehydrationDamagePerMinute, needsDamageLethal, happinessEnabled,
                    passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled,
                    traitsEnabled, levelingEnabled, talentsEnabled, reviveSystemEnabled,
                    recallTeleportingEnabled, telemetryEnabled, telemetryBreadcrumbsEnabled,
                    animalAgingMode, animalOldAgeDeathEnabled, commandPanelCardsPerPage,
                    captureItemOwnership, populationLimitPerPlayerDeployedTotal, null);
        }

        /** Compatibility constructor for callers compiled before the per-player deployed limit. */
        public GlobalOverrides(@Nullable Integer populationLimitPerPlayerOwnedTotal,
                               @Nullable String populationPerPlayerLimitScope,
                               @Nullable Boolean simpleClaimsEnabled,
                               @Nullable Integer simpleClaimsLimitPerClaimChunk,
                               @Nullable Integer simpleClaimsLimitPerClaimTotal,
                               @Nullable Boolean simpleClaimsBreedingRequiresClaim,
                               @Nullable Boolean simpleClaimsProtectTamedFromNonMembers,
                               @Nullable Boolean blockOwnerDamage,
                               @Nullable Boolean blockAllPlayerDamageIfOwned,
                               @Nullable Boolean invulnerableIfOwned,
                               @Nullable Boolean captureClearsOwner,
                               @Nullable Boolean spawnSetsOwner,
                               @Nullable Boolean captureRequiresOwner,
                               @Nullable Boolean spawnRequiresOwner,
                               @Nullable Boolean interactionRequiresOwner,
                               @Nullable Boolean linkingRequiresOwner,
                               @Nullable Boolean needsEnabled,
                               @Nullable String needsResourceMode,
                               @Nullable String needsTickPolicyMode,
                               @Nullable Double needsOwnerOfflineGraceHours,
                               @Nullable Double needsOwnerOfflineDecayMultiplier,
                               @Nullable Boolean needsDamageEnabled,
                               @Nullable String needsDamageModel,
                               @Nullable String needsDamageDualNeedRule,
                               @Nullable Double needsStarvationDamagePerMinute,
                               @Nullable Double needsDehydrationDamagePerMinute,
                               @Nullable Boolean needsDamageLethal,
                               @Nullable Boolean happinessEnabled,
                               @Nullable Boolean passiveBreedingEnabled,
                               @Nullable Boolean breedingRequiresHappiness,
                               @Nullable Boolean breedingGenderEnabled,
                               @Nullable Boolean traitsEnabled,
                               @Nullable Boolean levelingEnabled,
                               @Nullable Boolean talentsEnabled,
                               @Nullable Boolean reviveSystemEnabled,
                               @Nullable Boolean recallTeleportingEnabled,
                               @Nullable Boolean telemetryEnabled,
                               @Nullable Boolean telemetryBreadcrumbsEnabled,
                               @Nullable String animalAgingMode,
                               @Nullable Boolean animalOldAgeDeathEnabled,
                               @Nullable Integer commandPanelCardsPerPage,
                               @Nullable String captureItemOwnership) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope, simpleClaimsEnabled,
                    simpleClaimsLimitPerClaimChunk, simpleClaimsLimitPerClaimTotal,
                    simpleClaimsBreedingRequiresClaim, simpleClaimsProtectTamedFromNonMembers,
                    blockOwnerDamage, blockAllPlayerDamageIfOwned, invulnerableIfOwned, captureClearsOwner,
                    spawnSetsOwner, captureRequiresOwner, spawnRequiresOwner, interactionRequiresOwner,
                    linkingRequiresOwner, needsEnabled, needsResourceMode, needsTickPolicyMode,
                    needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier, needsDamageEnabled,
                    needsDamageModel, needsDamageDualNeedRule, needsStarvationDamagePerMinute,
                    needsDehydrationDamagePerMinute, needsDamageLethal, happinessEnabled,
                    passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled, traitsEnabled,
                    levelingEnabled, talentsEnabled, reviveSystemEnabled, recallTeleportingEnabled,
                    telemetryEnabled, telemetryBreadcrumbsEnabled, animalAgingMode, animalOldAgeDeathEnabled,
                    commandPanelCardsPerPage, captureItemOwnership, null);
        }
        /** Compatibility constructor for callers compiled before the capture item ownership mode. */
        public GlobalOverrides(@Nullable Integer populationLimitPerPlayerOwnedTotal,
                               @Nullable String populationPerPlayerLimitScope,
                               @Nullable Boolean simpleClaimsEnabled,
                               @Nullable Integer simpleClaimsLimitPerClaimChunk,
                               @Nullable Integer simpleClaimsLimitPerClaimTotal,
                               @Nullable Boolean simpleClaimsBreedingRequiresClaim,
                               @Nullable Boolean simpleClaimsProtectTamedFromNonMembers,
                               @Nullable Boolean blockOwnerDamage,
                               @Nullable Boolean blockAllPlayerDamageIfOwned,
                               @Nullable Boolean invulnerableIfOwned,
                               @Nullable Boolean captureClearsOwner,
                               @Nullable Boolean spawnSetsOwner,
                               @Nullable Boolean captureRequiresOwner,
                               @Nullable Boolean spawnRequiresOwner,
                               @Nullable Boolean interactionRequiresOwner,
                               @Nullable Boolean linkingRequiresOwner,
                               @Nullable Boolean needsEnabled,
                               @Nullable String needsResourceMode,
                               @Nullable String needsTickPolicyMode,
                               @Nullable Double needsOwnerOfflineGraceHours,
                               @Nullable Double needsOwnerOfflineDecayMultiplier,
                               @Nullable Boolean needsDamageEnabled,
                               @Nullable String needsDamageModel,
                               @Nullable String needsDamageDualNeedRule,
                               @Nullable Double needsStarvationDamagePerMinute,
                               @Nullable Double needsDehydrationDamagePerMinute,
                               @Nullable Boolean needsDamageLethal,
                               @Nullable Boolean happinessEnabled,
                               @Nullable Boolean passiveBreedingEnabled,
                               @Nullable Boolean breedingRequiresHappiness,
                               @Nullable Boolean breedingGenderEnabled,
                               @Nullable Boolean traitsEnabled,
                               @Nullable Boolean levelingEnabled,
                               @Nullable Boolean talentsEnabled,
                               @Nullable Boolean reviveSystemEnabled,
                               @Nullable Boolean recallTeleportingEnabled,
                               @Nullable Boolean telemetryEnabled,
                               @Nullable Boolean telemetryBreadcrumbsEnabled,
                               @Nullable String animalAgingMode,
                               @Nullable Boolean animalOldAgeDeathEnabled,
                               @Nullable Integer commandPanelCardsPerPage) {
            this(populationLimitPerPlayerOwnedTotal,
                    populationPerPlayerLimitScope,
                    simpleClaimsEnabled,
                    simpleClaimsLimitPerClaimChunk,
                    simpleClaimsLimitPerClaimTotal,
                    simpleClaimsBreedingRequiresClaim,
                    simpleClaimsProtectTamedFromNonMembers,
                    blockOwnerDamage,
                    blockAllPlayerDamageIfOwned,
                    invulnerableIfOwned,
                    captureClearsOwner,
                    spawnSetsOwner,
                    captureRequiresOwner,
                    spawnRequiresOwner,
                    interactionRequiresOwner,
                    linkingRequiresOwner,
                    needsEnabled,
                    needsResourceMode,
                    needsTickPolicyMode,
                    needsOwnerOfflineGraceHours,
                    needsOwnerOfflineDecayMultiplier,
                    needsDamageEnabled,
                    needsDamageModel,
                    needsDamageDualNeedRule,
                    needsStarvationDamagePerMinute,
                    needsDehydrationDamagePerMinute,
                    needsDamageLethal,
                    happinessEnabled,
                    passiveBreedingEnabled,
                    breedingRequiresHappiness,
                    breedingGenderEnabled,
                    traitsEnabled,
                    levelingEnabled,
                    talentsEnabled,
                    reviveSystemEnabled,
                    recallTeleportingEnabled,
                    telemetryEnabled,
                    telemetryBreadcrumbsEnabled,
                    animalAgingMode,
                    animalOldAgeDeathEnabled,
                    commandPanelCardsPerPage,
                    null);
        }

        /** Compatibility constructor for callers compiled before command-panel pagination settings. */
        public GlobalOverrides(@Nullable Integer populationLimitPerPlayerOwnedTotal,
                               @Nullable String populationPerPlayerLimitScope,
                               @Nullable Boolean simpleClaimsEnabled,
                               @Nullable Integer simpleClaimsLimitPerClaimChunk,
                               @Nullable Integer simpleClaimsLimitPerClaimTotal,
                               @Nullable Boolean simpleClaimsBreedingRequiresClaim,
                               @Nullable Boolean simpleClaimsProtectTamedFromNonMembers,
                               @Nullable Boolean blockOwnerDamage,
                               @Nullable Boolean blockAllPlayerDamageIfOwned,
                               @Nullable Boolean invulnerableIfOwned,
                               @Nullable Boolean captureClearsOwner,
                               @Nullable Boolean spawnSetsOwner,
                               @Nullable Boolean captureRequiresOwner,
                               @Nullable Boolean spawnRequiresOwner,
                               @Nullable Boolean interactionRequiresOwner,
                               @Nullable Boolean linkingRequiresOwner,
                               @Nullable Boolean needsEnabled,
                               @Nullable String needsResourceMode,
                               @Nullable String needsTickPolicyMode,
                               @Nullable Double needsOwnerOfflineGraceHours,
                               @Nullable Double needsOwnerOfflineDecayMultiplier,
                               @Nullable Boolean needsDamageEnabled,
                               @Nullable String needsDamageModel,
                               @Nullable String needsDamageDualNeedRule,
                               @Nullable Double needsStarvationDamagePerMinute,
                               @Nullable Double needsDehydrationDamagePerMinute,
                               @Nullable Boolean needsDamageLethal,
                               @Nullable Boolean happinessEnabled,
                               @Nullable Boolean passiveBreedingEnabled,
                               @Nullable Boolean breedingRequiresHappiness,
                               @Nullable Boolean breedingGenderEnabled,
                               @Nullable Boolean traitsEnabled,
                               @Nullable Boolean levelingEnabled,
                               @Nullable Boolean talentsEnabled,
                               @Nullable Boolean reviveSystemEnabled,
                               @Nullable Boolean recallTeleportingEnabled,
                               @Nullable Boolean telemetryEnabled,
                               @Nullable Boolean telemetryBreadcrumbsEnabled,
                               @Nullable String animalAgingMode,
                               @Nullable Boolean animalOldAgeDeathEnabled) {
            this(populationLimitPerPlayerOwnedTotal, populationPerPlayerLimitScope, simpleClaimsEnabled,
                    simpleClaimsLimitPerClaimChunk, simpleClaimsLimitPerClaimTotal,
                    simpleClaimsBreedingRequiresClaim, simpleClaimsProtectTamedFromNonMembers,
                    blockOwnerDamage, blockAllPlayerDamageIfOwned, invulnerableIfOwned,
                    captureClearsOwner, spawnSetsOwner, captureRequiresOwner, spawnRequiresOwner,
                    interactionRequiresOwner, linkingRequiresOwner, needsEnabled, needsResourceMode,
                    needsTickPolicyMode, needsOwnerOfflineGraceHours, needsOwnerOfflineDecayMultiplier,
                    needsDamageEnabled, needsDamageModel, needsDamageDualNeedRule,
                    needsStarvationDamagePerMinute, needsDehydrationDamagePerMinute, needsDamageLethal,
                    happinessEnabled, passiveBreedingEnabled, breedingRequiresHappiness, breedingGenderEnabled,
                    traitsEnabled, levelingEnabled, talentsEnabled, reviveSystemEnabled,
                    recallTeleportingEnabled, telemetryEnabled, telemetryBreadcrumbsEnabled,
                    animalAgingMode, animalOldAgeDeathEnabled, null, null);
        }
    }

    private static int clampCommandPanelCardsPerPage(int value) {
        return Math.max(1, Math.min(100, value));
    }

    private record CachedSettings(@Nonnull Path path,
                                  long lastModifiedMillis,
                                  @Nullable GlobalSettingsDocument document,
                                  @Nullable GlobalOverrides overrides,
                                  @Nonnull ResolvedTameworkSettings settings) {
    }

    /**
     * Moves the formerly needs-only offline policy into the shared progression section.
     * Existing values are copied exactly so an upgrade never changes a server's policy.
     */
    private static boolean migrateToCurrentVersion(@Nonnull GlobalSettingsDocument document) {
        int version = document.version == null ? 1 : document.version;
        if (version >= CURRENT_VERSION) {
            return false;
        }
        if (document.progression == null) {
            document.progression = new ProgressionSection();
        }
        if (document.progression.animal == null) {
            document.progression.animal = new AnimalProgressionSection();
        }
        NeedsTickPolicySection legacy = document.needs != null ? document.needs.tickPolicy : null;
        if (legacy != null) {
            document.progression.animal.mode = legacy.mode;
            document.progression.animal.ownerOfflineGraceHours = legacy.ownerOfflineGraceHours;
            document.progression.animal.ownerOfflineMultiplier = legacy.ownerOfflineDecayMultiplier;
            document.needs.tickPolicy = null;
        }
        if (document.progression.animal.agingMode == null) {
            document.progression.animal.agingMode = "FREEZE_AT_PRIME";
        }
        if (document.progression.animal.oldAgeDeathEnabled == null) {
            document.progression.animal.oldAgeDeathEnabled = false;
        }
        document.version = CURRENT_VERSION;
        return true;
    }

    /**
     * Before 5.0 {@code limitPerPlayerOwnedTotal} counted only the loaded companions out in the
     * world, so a file written before the deployed limit existed (it has the owned key and no
     * deployed key) keeps its number as the deployed limit and gets no owned limit. A file with
     * both keys is left alone, so the move happens once.
     *
     * @return true when the value was moved
     */
    private static boolean moveLegacyOwnedLimitToDeployed(@Nonnull GlobalSettingsDocument document) {
        PopulationSection population = document.population;
        if (population == null || population.limitPerPlayerDeployedTotal != null
                || population.limitPerPlayerOwnedTotal == null) {
            return false;
        }
        population.limitPerPlayerDeployedTotal = Math.max(0, population.limitPerPlayerOwnedTotal);
        population.limitPerPlayerOwnedTotal = 0;
        return true;
    }

    private record CachedResolvedPaths(@Nonnull Tamework plugin,
                                       @Nonnull Path tameworkUniverseRoot,
                                       @Nonnull Path settingsDirectory,
                                       @Nonnull Path globalSettingsFile) {
    }

    private static final class GlobalSettingsDocument {
        private Integer version;
        private PopulationSection population;
        private SimpleClaimsSection simpleClaims;
        private OwnershipSection ownership;
        private NeedsSection needs;
        private HappinessSection happiness;
        private BreedingSection breeding;
        private TraitsSection traits;
        private ProgressionSection progression;
        private ReviveSection revive;
        private TravelSection travel;
        private CommandPanelSection commandPanel;
        private MountedFlightSection mountedFlight;
        private TelemetrySection telemetry;
    }

    private static final class PopulationSection {
        /** Every companion that counts as owned. 0 = no limit. */
        private Integer limitPerPlayerOwnedTotal;
        /** Companions out in the world. 0 = no limit. Absent in a file written before 5.0. */
        private Integer limitPerPlayerDeployedTotal;
        private String perPlayerLimitScope;
    }

    private static final class SimpleClaimsSection {
        private Boolean simpleClaimsEnabled;
        private Integer limitPerClaimChunk;
        private Integer limitPerClaimTotal;
        private Boolean breedingRequiresClaim;
        private Boolean protectTamedFromNonMembers;
        /** Automatic, SimpleClaims or QuestLinesClaims. Absent in a file written before the choice = Automatic. */
        private String provider;
    }

    private static final class OwnershipSection {
        private OwnershipDamageProtectionSection damageProtection;
        private OwnershipCaptureSection capture;
        private Boolean interactionRequiresOwner;
        private Boolean linkingRequiresOwner;
        /** Absent in a file written before sharing: sharing is on, up to Manager. */
        private OwnershipSharingSection sharing;
    }

    private static final class OwnershipSharingSection {
        /** False gives only the owner access; saved grants are kept. Absent = true. */
        private Boolean enabled;
        /** The highest level an owner may grant: CARETAKER, HANDLER or MANAGER. Absent = MANAGER. */
        private String highestLevel;
    }

    private static final class OwnershipDamageProtectionSection {
        private Boolean blockOwnerDamage;
        private Boolean blockAllPlayerDamageIfOwned;
        /** True blocks damage from every player except the owner. Absent = false. */
        private Boolean blockNonOwnerPlayerDamage;
        private Boolean invulnerableIfOwned;
    }

    private static final class OwnershipCaptureSection {
        private Boolean captureRequiresOwner;
        private Boolean spawnRequiresOwner;
        /** A {@link CaptureItemOwnershipMode} config value. */
        private String captureItemOwnership;
        /** Retired: read only to map a file without {@code captureItemOwnership}; never written. */
        private Boolean captureClearsOwner;
        /** Retired: read only to map a file without {@code captureItemOwnership}; never written. */
        @SerializedName(value = "SpawnSetsOwner", alternate = {"spawnSetsOwner"})
        private Boolean spawnSetsOwner;
    }

    private static final class NeedsSection {
        private Boolean enabled;
        private String resourceMode;
        private NeedsTickPolicySection tickPolicy;
        private NeedsDamageSection damage;
    }

    private static final class HappinessSection {
        private Boolean enabled;
    }

    private static final class BreedingSection {
        private Boolean passiveBreedingEnabled;
        private Boolean requiresHappiness;
        private Boolean genderEnabled;
    }

    private static final class TraitsSection {
        private Boolean enabled;
    }

    private static final class ProgressionSection {
        private Boolean levelingEnabled;
        private Boolean talentsEnabled;
        private AnimalProgressionSection animal;
    }

    private static final class AnimalProgressionSection {
        private String mode;
        private Double ownerOfflineGraceHours;
        private Double ownerOfflineMultiplier;
        private String agingMode;
        private Boolean oldAgeDeathEnabled;
    }

    private static final class NeedsTickPolicySection {
        private String mode;
        private Double ownerOfflineGraceHours;
        private Double ownerOfflineDecayMultiplier;
    }

    private static final class NeedsDamageSection {
        private Boolean enabled;
        private String model;
        private String dualNeedRule;
        private Double starvationDamagePerMinute;
        private Double dehydrationDamagePerMinute;
        private Boolean lethal;
    }

    private static final class ReviveSection {
        private Boolean enabled;
    }

    private static final class TravelSection {
        private Boolean recallTeleportingEnabled;
    }

    private static final class CommandPanelSection {
        private Integer cardsPerPage;
    }

    private static final class MountedFlightSection {
        /** True makes mounted-flight launches, flaps and boosts cost no Vigour. Absent = false. */
        private Boolean unlimitedVigour;
    }

    private static final class TelemetrySection {
        private Boolean enabled;
        private Boolean breadcrumbsEnabled;
    }
}
