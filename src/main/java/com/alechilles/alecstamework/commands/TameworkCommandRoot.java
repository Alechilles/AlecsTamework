package com.alechilles.alecstamework.commands;

import com.alechilles.alecstamework.companion.flow.ReleaseFlow;
import com.alechilles.alecstamework.companion.flow.CompanionReservations;
import com.alechilles.alecstamework.companion.item.CaptureItemFlows;
import com.alechilles.alecstamework.companion.runtime.CompanionQueries;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractCommandCollection;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Root /tw command dispatcher.
 */
public final class TameworkCommandRoot extends AbstractCommandCollection {
    public static final String ROOT_PERMISSION = "tamework.command.tw";

    public TameworkCommandRoot() {
        this(new SpawnBeaconVisualizationService(), null, null);
    }

    /** {@code releaseFlow} and {@code companions} back clear-owned; null when the companion index is not ready. */
    public TameworkCommandRoot(
            @Nonnull SpawnBeaconVisualizationService spawnBeaconVisualizationService,
            @Nullable ReleaseFlow releaseFlow,
            @Nullable CompanionQueries companions
    ) {
        super("tw", "server.tamework.commands.commandRoot.description");
        requirePermission(ROOT_PERMISSION);
        setPermissionGroups(TameworkConfigPermission.adminPermissionGroups());
        addSubCommand(new TameworkDebugCommand(spawnBeaconVisualizationService, releaseFlow, companions));
        addSubCommand(new TameworkNpcCommand());
        addSubCommand(new TameworkApiCommandCollection());
        addSubCommand(new TameworkConfigCommandGroup());
        addSubCommand(new TameworkSettingsCommand());
        addSubCommand(new TameworkModSettingCommandGroup());
        addSubCommand(new TameworkNewsCommand());
        addSubCommand(new TameworkCardCommand());
        addSubCommand(new TameworkShareCommandGroup());
        addSubCommand(new TameworkRuntimeCommand());
    }

    /**
     * Adds {@code /tw companions forget|restore|unreserve} (spec 8.14). Called once before registration;
     * the arguments are null when the companion index is not ready.
     */
    public void addCompanionCommands(@Nullable CaptureItemFlows flows, @Nullable CompanionQueries companions,
                                     @Nullable CompanionReservations reservations) {
        addSubCommand(new TameworkCompanionsCommandGroup(flows, companions, reservations));
    }

    /**
     * Adds {@code /tw persistence start-fresh} (spec 12.3). Called once before registration;
     * {@code startFresh} is null unless old saves block the world.
     */
    public void addPersistenceCommands(
            @Nullable java.util.function.Supplier<com.alechilles.alecstamework.companion.runtime.CompanionPersistenceModule.FreshStart> startFresh) {
        addSubCommand(new TameworkPersistenceCommandGroup(startFresh));
    }

    /**
     * Adds {@code /tw bonded grant}. Called once before registration; {@code api} gives null
     * while bonded persistence is not running.
     */
    public void addBondedCommands(
            @Nonnull java.util.function.Supplier<com.alechilles.alecstamework.companion.bonded.IndexBondedCompanionApi> api,
            @Nonnull java.util.function.Supplier<com.alechilles.alecstamework.config.bonded.BondedCompanionRosterRegistry.Snapshot> rosters) {
        addSubCommand(new TameworkBondedCommandGroup(api, rosters));
    }
}
