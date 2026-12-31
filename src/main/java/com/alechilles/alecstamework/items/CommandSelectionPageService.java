package com.alechilles.alecstamework.items;

import static com.alechilles.alecstamework.items.CommandSelectionCallbackGuards.*;

import com.alechilles.alecstamework.api.access.AccessAction;
import com.alechilles.alecstamework.api.commandui.CommandUiActionHandle;
import com.alechilles.alecstamework.api.commandui.CommandUiActionResult;
import com.alechilles.alecstamework.api.commandui.CommandUiCommandOption;
import com.alechilles.alecstamework.api.commandui.CommandUiContribution;
import com.alechilles.alecstamework.api.commandui.CommandUiContributorId;
import com.alechilles.alecstamework.api.commandui.CommandUiContributorRequirement;
import com.alechilles.alecstamework.api.commandui.CommandUiOpenContext;
import com.alechilles.alecstamework.api.commandui.CommandUiPanelState;
import com.alechilles.alecstamework.api.commandui.CommandUiRendererId;
import com.alechilles.alecstamework.api.commandui.CommandUiSnapshot;
import com.alechilles.alecstamework.api.commandui.CommandUiUpdate;
import com.alechilles.alecstamework.api.internal.CommandUiRegistry;
import com.alechilles.alecstamework.config.TameworkMetadataKeys;
import com.alechilles.alecstamework.config.assets.TwCommandItemConfig;
import com.alechilles.alecstamework.metrics.TameworkTelemetryContext;
import com.alechilles.alecstamework.metrics.TameworkTelemetryEvents;
import com.alechilles.alecstamework.localization.LocalizedText;
import com.alechilles.alecstamework.ui.CommandPanelFeaturePresentation;
import com.alechilles.alecstamework.ui.LinkedNpcPanelFeatureAction;
import com.alechilles.alecstamework.ui.LinkedPanelRefreshSignalSource;
import com.alechilles.alecstamework.ui.LinkedNpcPanelPageState;
import com.alechilles.alecstamework.ui.TameworkCommandSelectionPage;
import com.alechilles.alecstamework.ui.CommandActiveHighlightBinding;
import com.alechilles.alecstamework.ui.CommandUiHostPage;
import com.alechilles.alecstamework.ui.StandardCommandUiController;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.CustomUIPage;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Builds and opens the command selection page from focused panel services and bound actions.
 */
final class CommandSelectionPageService {
    private static final Logger LOGGER = Logger.getLogger(CommandSelectionPageService.class.getName());
    private final CommandToolInventoryService toolInventoryService;
    private final CommandGroupAssignPageService groupAssignPageService;
    private final CommandResolutionService resolutionService;
    private final CommandPanelActionService panelActionService;
    private final CommandTalentPageService talentPageService;
    private final CommandUiManagedPanelActions managedPanelActions;
    private final CommandUiManagedTalentActions managedTalentActions;
    private final CommandPanelFeatureActionService featureActions;
    private final BondedCompanionPanelActionRouter bondedActions;
    private final CommandUiActionBindingService actionBindingService;
    private final BondedCompanionTalentPageService bondedTalentPages;
    private final FlightToggleAction flightToggleActions;
    private final LinkedFlightToggleAction linkedFlightToggleActions;
    private final EventPlayerResolver flightTogglePlayers;
    private ShoulderRideAction shoulderRideActions;
    private LinkedShoulderRideAction linkedShoulderRideActions;
    @javax.annotation.Nullable private final BondedCompanionPanelRefreshSignalSource bondedRefreshSignals;
    @Nullable private volatile CommandUiPageCoordinator commandUiCoordinator;
    private final CommandUiHostPage.WorldDispatcher commandUiWorldDispatcher =
            CommandUiCurrentWorldDispatcher.production();

    CommandSelectionPageService(CommandToolInventoryService toolInventoryService,
                                CommandGroupAssignPageService groupAssignPageService,
                                CommandResolutionService resolutionService,
                                CommandPanelActionService panelActionService,
                                CommandTalentPageService talentPageService) {
        this(
                toolInventoryService,
                groupAssignPageService,
                resolutionService,
                panelActionService,
                talentPageService,
                null,
                null,
                null,
                null
        );
    }

    CommandSelectionPageService(
            CommandToolInventoryService toolInventoryService,
            CommandGroupAssignPageService groupAssignPageService,
            CommandResolutionService resolutionService,
            CommandPanelActionService panelActionService,
            CommandTalentPageService talentPageService,
            CommandPanelFeaturePresentationSource featurePresentations,
            CommandPanelFeatureActionService featureActions
    ) {
        this(toolInventoryService, groupAssignPageService, resolutionService,
                panelActionService, talentPageService, featurePresentations,
                featureActions, null, null);
    }

    CommandSelectionPageService(
            CommandToolInventoryService toolInventoryService,
            CommandGroupAssignPageService groupAssignPageService,
            CommandResolutionService resolutionService,
            CommandPanelActionService panelActionService,
            CommandTalentPageService talentPageService,
            CommandPanelFeaturePresentationSource featurePresentations,
            CommandPanelFeatureActionService featureActions,
            BondedCompanionPanelActionRouter bondedActions
    ) {
        this(toolInventoryService, groupAssignPageService, resolutionService,
                panelActionService, talentPageService, featurePresentations,
                featureActions, bondedActions, null);
    }

    CommandSelectionPageService(
            CommandToolInventoryService toolInventoryService,
            CommandGroupAssignPageService groupAssignPageService,
            CommandResolutionService resolutionService,
            CommandPanelActionService panelActionService,
            CommandTalentPageService talentPageService,
            CommandPanelFeaturePresentationSource featurePresentations,
            CommandPanelFeatureActionService featureActions,
            BondedCompanionPanelActionRouter bondedActions,
            BondedCompanionTalentPageService bondedTalentPages
    ) {
        this(toolInventoryService, groupAssignPageService, resolutionService,
                panelActionService, talentPageService, featurePresentations,
                featureActions, bondedActions, bondedTalentPages, null);
    }

    CommandSelectionPageService(
            CommandToolInventoryService toolInventoryService,
            CommandGroupAssignPageService groupAssignPageService,
            CommandResolutionService resolutionService,
            CommandPanelActionService panelActionService,
            CommandTalentPageService talentPageService,
            CommandPanelFeaturePresentationSource featurePresentations,
            CommandPanelFeatureActionService featureActions,
            BondedCompanionPanelActionRouter bondedActions,
            BondedCompanionTalentPageService bondedTalentPages,
            FlightToggleAction flightToggleActions
    ) {
        this(toolInventoryService, groupAssignPageService, resolutionService,
                panelActionService, talentPageService, featurePresentations,
                featureActions, bondedActions, bondedTalentPages,
                flightToggleActions,
                BondedCompanionPanelActionRouter::resolvePlayerFromEvent, null);
    }

    CommandSelectionPageService(
            CommandToolInventoryService toolInventoryService,
            CommandGroupAssignPageService groupAssignPageService,
            CommandResolutionService resolutionService,
            CommandPanelActionService panelActionService,
            CommandTalentPageService talentPageService,
            CommandPanelFeaturePresentationSource featurePresentations,
            CommandPanelFeatureActionService featureActions,
            BondedCompanionPanelActionRouter bondedActions,
            BondedCompanionTalentPageService bondedTalentPages,
            FlightToggleAction flightToggleActions,
            EventPlayerResolver flightTogglePlayers
    ) {
        this(toolInventoryService, groupAssignPageService, resolutionService,
                panelActionService, talentPageService, featurePresentations,
                featureActions, bondedActions, bondedTalentPages,
                flightToggleActions, flightTogglePlayers, null);
    }

    CommandSelectionPageService(
            CommandToolInventoryService toolInventoryService,
            CommandGroupAssignPageService groupAssignPageService,
            CommandResolutionService resolutionService,
            CommandPanelActionService panelActionService,
            CommandTalentPageService talentPageService,
            CommandPanelFeaturePresentationSource featurePresentations,
            CommandPanelFeatureActionService featureActions,
            BondedCompanionPanelActionRouter bondedActions,
            BondedCompanionTalentPageService bondedTalentPages,
            FlightToggleAction flightToggleActions,
            EventPlayerResolver flightTogglePlayers,
            @javax.annotation.Nullable BondedCompanionPanelRefreshSignalSource bondedRefreshSignals
    ) {
        this(toolInventoryService, groupAssignPageService, resolutionService,
                panelActionService, talentPageService, featurePresentations,
                featureActions, bondedActions, bondedTalentPages,
                flightToggleActions, flightTogglePlayers, bondedRefreshSignals,
                null);
    }

    CommandSelectionPageService(
            CommandToolInventoryService toolInventoryService,
            CommandGroupAssignPageService groupAssignPageService,
            CommandResolutionService resolutionService,
            CommandPanelActionService panelActionService,
            CommandTalentPageService talentPageService,
            CommandPanelFeaturePresentationSource featurePresentations,
            CommandPanelFeatureActionService featureActions,
            BondedCompanionPanelActionRouter bondedActions,
            BondedCompanionTalentPageService bondedTalentPages,
            FlightToggleAction flightToggleActions,
            EventPlayerResolver flightTogglePlayers,
            @javax.annotation.Nullable BondedCompanionPanelRefreshSignalSource bondedRefreshSignals,
            LinkedFlightToggleAction linkedFlightToggleActions
    ) {
        this.toolInventoryService = toolInventoryService;
        this.groupAssignPageService = groupAssignPageService;
        this.resolutionService = resolutionService;
        this.panelActionService = panelActionService;
        this.talentPageService = talentPageService;
        this.managedPanelActions = new CommandUiManagedPanelActions(
                toolInventoryService, panelActionService, groupAssignPageService);
        this.managedTalentActions = new CommandUiManagedTalentActions(
                talentPageService, bondedTalentPages);
        this.featureActions = featureActions;
        this.bondedActions = bondedActions;
        this.actionBindingService = new CommandUiActionBindingService(
                bondedActions);
        this.bondedTalentPages = bondedTalentPages;
        this.flightToggleActions = flightToggleActions;
        this.linkedFlightToggleActions = linkedFlightToggleActions;
        this.flightTogglePlayers = flightTogglePlayers;
        this.bondedRefreshSignals = bondedRefreshSignals;
    }

    /** Enables the shared host with Tamework's live provider registry. */
    void configureCommandUi(@Nullable CommandUiRegistry registry) {
        commandUiCoordinator = registry == null
                ? null : new CommandUiPageCoordinator(registry, this);
    }

    /** Exercises registry resolution, composition, handle dispatch, and flow ownership. */
    CommandItemFeatureHandler.CommandUiSelfTestResult runCommandUiSelfTest(
            PlayerRef playerRef,
            CommandUiOpenContext context,
            CommandUiContributorId contributorId
    ) {
        CommandUiPageCoordinator coordinator = commandUiCoordinator;
        if (coordinator == null || playerRef == null || context == null
                || contributorId == null) {
            return new CommandItemFeatureHandler.CommandUiSelfTestResult(
                    false, false, false,
                    CommandUiActionResult.failed(
                            "command UI runtime is unavailable"));
        }
        CommandUiPageCoordinator.Created created = null;
        try {
            CommandUiSnapshot base = new CommandUiSnapshot(
                    UUID.randomUUID(), 1L, 1L,
                    context.rendererId() == null
                            ? null : context.rendererId().value(),
                    List.of(), List.of(), new CommandUiPanelState("self-test"));
            created = coordinator.create(
                    playerRef, context, base,
                    () -> new com.alechilles.alecstamework.api.commandui
                            .CommandUiPageController<
                            com.alechilles.alecstamework.ui
                                    .CommandSelectionEventData>() {
                        @Override
                        public com.hypixel.hytale.codec.builder.BuilderCodec<
                                com.alechilles.alecstamework.ui
                                        .CommandSelectionEventData> eventCodec() {
                            return com.alechilles.alecstamework.ui
                                    .CommandSelectionEventData.CODEC;
                        }
                    },
                    List.of(new CommandUiContributorRequirement(
                            contributorId, true)),
                    List.of(), List.of(), (snapshot, handles) -> snapshot,
                    (ignoredPlayer, operation) -> {
                        operation.run(null, null);
                        return true;
                    }, ignoredWorld -> { });
            CommandUiContribution contribution = created.session().snapshot()
                    .contribution(contributorId);
            boolean ready = contribution != null
                    && contribution.pageValue("ready") != null;
            com.alechilles.alecstamework.api.commandui.CommandUiActionView action =
                    contribution == null ? null
                            : contribution.pageActions().values().stream()
                            .findFirst().orElse(null);
            boolean bound = action != null && action.handle() != null;
            CommandUiActionResult result = bound
                    ? created.session().invoke(action.handle())
                    .toCompletableFuture().join()
                    : CommandUiActionResult.failed(
                            "command UI contributor action was not bound");
            return new CommandItemFeatureHandler.CommandUiSelfTestResult(
                    created.custom(), ready, bound, result);
        } catch (RuntimeException | LinkageError failure) {
            return new CommandItemFeatureHandler.CommandUiSelfTestResult(
                    false, false, false,
                    CommandUiActionResult.failed(
                            "command UI runtime probe failed"));
        } finally {
            if (created != null) {
                created.session().close(
                        com.alechilles.alecstamework.api.commandui
                                .CommandUiCloseReason.DISMISSED);
            }
        }
    }

    /**
     * Opens a page whose generic callbacks are checked against the physical
     * tool again when the player presses them.
     */
    boolean open(Player player,
                 Store<EntityStore> store,
                 TwCommandItemConfig config,
                 ItemStack working,
                 String toolId,
                 Actions actions,
                 BooleanSupplier genericCallbackAuthority,
                 BondedLifecycleAuthority bondedLifecycleAuthority) {
        return open(player, store, config, working, toolId, actions,
                genericCallbackAuthority, bondedLifecycleAuthority, false);
    }

    private boolean open(Player player,
                 Store<EntityStore> store,
                 TwCommandItemConfig config,
                 ItemStack working,
                 String toolId,
                 Actions actions,
                 BooleanSupplier genericCallbackAuthority,
                 BondedLifecycleAuthority bondedLifecycleAuthority,
                 boolean forceStandard) {
        if (!canOpen(player, store, config, toolId, actions)) {
            LOGGER.warning("[tw-command-menu] selection page prerequisites failed: config="
                    + (config == null ? "null" : config.getId())
                    + " commands=" + commandCount(config)
                    + " toolId=" + toolId);
            return false;
        }
        Ref<EntityStore> playerRef = player.getReference();
        PlayerRef uiPlayerRef = player.getPlayerRef();
        if (playerRef == null || !playerRef.isValid()
                || uiPlayerRef == null || !uiPlayerRef.isValid()) {
            LOGGER.warning("[tw-command-menu] selection page player references are invalid: toolId="
                    + toolId);
            return false;
        }
        BooleanSupplier genericAuthority = genericCallbackAuthority != null
                ? genericCallbackAuthority : () -> false;
        BondedLifecycleAuthority bondedAuthority = bondedLifecycleAuthority != null
                ? bondedLifecycleAuthority : ignored -> false;
        if (config.getRosterStorage() == TwCommandItemConfig.RosterStorage.ItemMetadata
                && genericAuthority.getAsBoolean()) {
            toolInventoryService.mutateToolStack(player, toolId, stack -> {
                var views = CommandCompanionViews.read(player);
                if (views == null) return stack;
                ItemStack selected = CommandCompanionViewService.restore(stack, views);
                return CommandCompanionViewItemDisplay.apply(player, selected, views);
            });
        }
        CommandUiPageCoordinator coordinator = commandUiCoordinator;
        if (coordinator == null) {
            TameworkCommandSelectionPage page = createPage(
                    player, store, uiPlayerRef, config, working, toolId, actions,
                    genericAuthority, bondedAuthority);
            return openPage(player, playerRef, store, page);
        }
        return openHostedPage(coordinator, player, store, playerRef, uiPlayerRef,
                config, working, toolId, actions, genericAuthority,
                bondedAuthority, forceStandard);
    }

    private boolean openHostedPage(
            CommandUiPageCoordinator coordinator,
            Player player,
            Store<EntityStore> store,
            Ref<EntityStore> playerRef,
            PlayerRef uiPlayerRef,
            TwCommandItemConfig config,
            ItemStack working,
            String toolId,
            Actions actions,
            BooleanSupplier genericAuthority,
            BondedLifecycleAuthority bondedAuthority,
            boolean forceStandard
    ) {
        UUID sessionId = UUID.randomUUID();
        String selected = working == null ? null : working.getFromMetadataOrNull(
                TameworkMetadataKeys.COMMAND_SELECTED_ID, Codec.STRING);
        CommandUiRendererId configuredRenderer = forceStandard ? null
                : CommandUiRendererId.tryParse(config.getUiRendererId()).orElse(null);
        String rosterMode = config.usesBondedCompanionRoster()
                ? "bonded" : "generic";
        CommandUiOpenContext openContext = new CommandUiOpenContext(
                uiPlayerRef.getUuid(), uiPlayerRef.getLanguage(), toolId,
                config.getId(), configuredRenderer, rosterMode);
        PageContext pageContext = pageContext(
                player, uiPlayerRef, config, working, toolId, actions,
                genericAuthority, bondedAuthority);
        // Public contributors and external renderers consume a complete roster snapshot.
        // Their existing API has no page-window contract.
        pageContext.pagination().setEnabled(configuredRenderer == null && config.getUiContributors().isEmpty());
        InitialUiState initial = initialSnapshot(
                sessionId, configuredRenderer, player, config, working,
                toolId, selected, rosterMode, pageContext.snapshot());
        CommandUiSnapshot snapshot = initial.snapshot();
        CommandUiActionCatalog actionCatalog = commandActions(
                pageContext, snapshot);
        AtomicReference<CommandUiPageCoordinator.Created> createdRef =
                new AtomicReference<>();
        Runnable refreshRequest = () -> refreshHosted(
                createdRef.get(), uiPlayerRef.getUuid(), config, toolId, actions,
                genericAuthority, bondedAuthority, pageContext.pagination());
        CommandUiPageCoordinator.Created created = coordinator.create(
                uiPlayerRef, openContext, snapshot,
                () -> {
                    pageContext.pagination().setEnabled(config.getUiContributors().isEmpty());
                    return new StandardCommandUiController(createSelectionPage(
                            pageContext, buildNpcCallbacks(pageContext),
                            buildFeatureCallbacks(pageContext),
                            buildPanelCallbacks(pageContext)));
                },
                forceStandard ? List.of() : config.getUiContributors(), actionCatalog.genericBindings(),
                actionCatalog.bondedBindings(),
                actionCatalog::attach,
                refreshRequest,
                commandUiWorldDispatcher,
                currentWorld -> openStandardFallback(
                        currentWorld, config, toolId, actions,
                        genericAuthority, bondedAuthority));
        createdRef.set(created);
        if (!created.host().takePageOwnership()) {
            if (!created.host().claimFallbackForOpener()) {
                return true;
            }
            return open(player, store, config, working, toolId, actions,
                    genericAuthority, bondedAuthority, true);
        }
        try {
            created.host().own(pageContext.refreshSignals().subscribe(
                    ignored -> created.session().requestRefresh()));
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.log(Level.WARNING,
                    "[tw-command-menu] refresh subscription failed", failure);
        }
        if (created.custom() || created.composition() != null) {
            CommandUiAutomaticRefresh automaticRefresh =
                    new CommandUiAutomaticRefresh(created.session());
            if (created.host().own(automaticRefresh)) automaticRefresh.start();
        }
        boolean opened = openPage(player, playerRef, store, created.host());
        boolean pageOwned = created.host().finishPageOpening(opened);
        if (!opened) {
            created.host().closeSession(
                    com.alechilles.alecstamework.api.commandui
                            .CommandUiCloseReason.FAILURE);
        }
        if (pageOwned) {
            created.pageOpened();
        }
        if (!pageOwned && created.host().claimFallbackForOpener()) {
            return open(player, store, config, working, toolId, actions,
                    genericAuthority, bondedAuthority, true);
        }
        return opened;
    }

    private void refreshHosted(
            @Nullable CommandUiPageCoordinator.Created created,
            UUID ownerUuid,
            TwCommandItemConfig config,
            String toolId,
            Actions actions,
            BooleanSupplier genericAuthority,
            BondedLifecycleAuthority bondedAuthority,
            LinkedNpcPanelPageState pagination
    ) {
        if (created == null || !created.host().isOpen()
                || !created.session().isOpen()) return;
        try {
            PlayerRef currentRef = ownerUuid == null || Universe.get() == null
                    ? null : Universe.get().getPlayer(ownerUuid);
            Ref<EntityStore> entityRef = currentRef == null ? null
                    : currentRef.getReference();
            Store<EntityStore> store = entityRef == null ? null
                    : entityRef.getStore();
            Player player = entityRef == null || !entityRef.isValid()
                    || store == null ? null
                    : store.getComponent(entityRef, Player.getComponentType());
            ItemStack working = player == null ? null
                    : toolInventoryService.findUniqueToolStack(player, toolId);
            if (player == null || currentRef == null || working == null
                    || working.isEmpty()) {
                created.host().closeSession(
                        com.alechilles.alecstamework.api.commandui
                                .CommandUiCloseReason.AUTHORITY_LOST);
                return;
            }
            CommandUiSnapshot previous = created.session().snapshot();
            String selected = working.getFromMetadataOrNull(
                    TameworkMetadataKeys.COMMAND_SELECTED_ID, Codec.STRING);
            PageContext context = pageContext(player, currentRef, config, working,
                    toolId, actions, genericAuthority, bondedAuthority, pagination);
            CommandUiSnapshot fresh = initialSnapshot(
                    previous.sessionId(), previous.rendererId(), player, config,
                    working, toolId, selected, previous.rosterMode(),
                    context.snapshot()).snapshot()
                    .withPresentationRevision(previous.presentationRevision() + 1L);
            if (created.composition() != null) {
                fresh = created.composition().rebase(fresh);
            }
            CommandUiActionCatalog catalog = commandActions(context, fresh);
            CommandUiSnapshot next;
            if (created.session().consumeActionRebindRequired()
                    || !catalog.matchesActions(previous)) {
                fresh = fresh.withActionGeneration(
                        previous.actionGeneration() + 1L);
                created.session().publishInternal(fresh,
                        com.alechilles.alecstamework.api.commandui
                                .CommandUiChangeSet.empty());
                List<CommandUiActionHandle> handles = issueHandles(
                        created.session(), catalog);
                next = catalog.attach(fresh, handles);
            } else {
                next = CommandUiActionCatalog.retainActions(fresh, previous);
            }
            if (created.composition() != null) {
                next = next.withContributions(
                        created.composition().snapshot().contributions());
                next = created.reconcileContributorActions(next, previous);
            }
            var changes = CommandUiSnapshotDiffer.diff(previous, next);
            created.session().publishInternal(next, changes);
            CommandUiSnapshot published = created.session().snapshot();
            created.host().applyUpdate(new CommandUiUpdate(
                    published, previous,
                    CommandUiSnapshotDiffer.diff(previous, published)));
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.log(Level.WARNING,
                    "[tw-command-menu] hosted refresh failed", failure);
        }
    }

    private List<CommandUiActionHandle> issueHandles(
            CommandUiSessionImpl session,
            CommandUiActionCatalog catalog
    ) {
        java.util.ArrayList<CommandUiActionHandle> handles =
                new java.util.ArrayList<>();
        for (GenericUiActionBinding binding : catalog.genericBindings()) {
            handles.add(bindGenericUiAction(session, binding));
        }
        for (BondedUiActionBinding binding : catalog.bondedBindings()) {
            CommandUiActionHandle handle = bindBondedUiAction(session, binding);
            if (handle != null) handles.add(handle);
        }
        return List.copyOf(handles);
    }

    private InitialUiState initialSnapshot(
            UUID sessionId,
            @Nullable CommandUiRendererId rendererId,
            Player player,
            TwCommandItemConfig config,
            @Nullable ItemStack working,
            String toolId,
            @Nullable String selected,
            String rosterMode,
            CommandPanelSnapshotState panelSnapshot
    ) {
        panelSnapshot.refreshSnapshot();
        String mode = config.usesBondedCompanionRoster()
                ? TameworkCommandSelectionPage.PANEL_MODE_LINKED
                : toolInventoryService.resolvePanelModeValueForTool(
                        player, toolId, config);
        CommandUiPanelState panelState = new CommandUiPanelState(
                mode,
                !config.usesBondedCompanionRoster()
                        && toolInventoryService.resolvePanelAutoLinkEnabledForTool(
                                player, toolId),
                !config.usesBondedCompanionRoster()
                        && toolInventoryService.resolvePanelActiveHighlightEnabledForTool(
                                player, toolId),
                Math.max(0.0, config.getRadius()),
                toolInventoryService.resolvePanelRadiusLabelForTool(
                        player, toolId, config),
                toolInventoryService.resolvePanelSortValueForTool(player, toolId),
                toolInventoryService.resolvePanelFilterModeValueForTool(player, toolId),
                toolInventoryService.resolvePanelFilterInputForTool(player, toolId),
                localized(player, panelSnapshot.emptyStateKey()),
                Map.of(), Map.of());
        List<CommandUiCommandOption> commandOptions =
                CommandUiSnapshotAssembler.commandOptions(
                        config, selected, Map.of(),
                        player.getPlayerRef() == null ? null
                                : player.getPlayerRef().getLanguage());
        CommandUiSnapshot snapshot = CommandUiSnapshotAssembler.assemble(
                sessionId, 1L, 1L,
                rendererId == null ? null : rendererId.value(),
                toolId, working == null ? null : working.getItemId(),
                config.getId(), rosterMode,
                Set.of("commands", "companions", "panel", "partial-updates"),
                selected, commandOptions, panelSnapshot, panelState,
                Map.of(), Map.of(), System.currentTimeMillis(), Map.of(), null)
                .withEmptyStateText(localized(
                        player, panelSnapshot.emptyStateKey()));
        return new InitialUiState(withAssignments(snapshot, CommandCompanionGroups.view(player, working)), panelSnapshot);
    }

    private CommandUiSnapshot withAssignments(
            CommandUiSnapshot base,
            @Nullable ItemStack working
    ) {
        CommandHotswapAssignmentStore assignments =
                new CommandHotswapAssignmentStore();
        Map<String, String> assigned = new java.util.LinkedHashMap<>();
        Map<String, List<CommandUiCommandOption>> choices =
                new java.util.LinkedHashMap<>();
        for (CommandHotswapAssignmentStore.Slot slot
                : CommandHotswapAssignmentStore.Slot.values()) {
            String slotName = slot.name();
            String selected = assignments.read(working, slot);
            if (selected != null) assigned.put(slotName, selected);
            choices.put(slotName, base.commandOptions().stream()
                    .map(option -> new CommandUiCommandOption(
                            option.commandId(), option.label(),
                            option.localizationSource(), option.iconAssetId(),
                            option.radialVisible(),
                            option.commandId().equals(selected), null))
                    .toList());
        }
        Map<String, String> groups = CommandUiSnapshotAssembler.groups(working);
        return new CommandUiSnapshot(
                base.sessionId(), base.presentationRevision(),
                base.actionGeneration(), base.rendererId(), base.toolId(),
                base.itemId(), base.configId(), base.rosterMode(),
                base.enabledCapabilities(), base.selectedCommand(),
                base.commandOptions(), base.companionRows(), base.panelState(),
                base.globalActions(), base.commandActions(), assigned, choices,
                groups, base.serverTimeMillis(), base.deadlines(),
                base.emptyStateKey(), base.disabledReason(),
                base.contributions());
    }

    private CommandUiActionCatalog commandActions(
            PageContext context,
            CommandUiSnapshot snapshot
    ) {
        CommandUiActionCatalog catalog = new CommandUiActionCatalog();
        TwCommandItemConfig config = context.config();
        Actions actions = context.actions();
        if (config == null || config.getCommandList() == null) return catalog;
        for (TwCommandItemConfig.CommandEntry command : config.getCommandList()) {
            if (command == null || command.getId() == null
                    || command.getId().isBlank()) continue;
            String commandId = command.getId().trim();
            String label = LocalizedText.resolveConfigValue(
                    context.uiPlayerRef().getLanguage(),
                    command.getDisplayName(), commandId);
            catalog.addCommand(commandId, label,
                    new GenericUiActionBinding(
                            new CommandUiAction("SELECT_COMMAND", null,
                                    commandId, false),
                            context.toolAuthority(),
                            () -> CommandUiActionResults.apply(
                                    actions.selectCommand(), commandId),
                            false));
        }
        addHotswapActions(catalog, context, snapshot);
        addPanelActions(catalog, context, snapshot);
        addCompanionActions(catalog, context, snapshot,
                buildNpcCallbacks(context), buildFeatureCallbacks(context));
        return catalog;
    }

    @Nullable
    private static String localized(@Nullable Player player,
                                    @Nullable String key) {
        return key == null || key.isBlank() ? null
                : LocalizedText.resolve(player, key);
    }

    private void addHotswapActions(
            CommandUiActionCatalog catalog,
            PageContext context,
            CommandUiSnapshot snapshot
    ) {
        for (var slotEntry : snapshot.hotswapChoices().entrySet()) {
            CommandHotswapAssignmentStore.Slot slot;
            try {
                slot = CommandHotswapAssignmentStore.Slot.valueOf(slotEntry.getKey());
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            for (CommandUiCommandOption option : slotEntry.getValue()) {
                String commandId = option.commandId();
                catalog.addHotswap(slot.name(), commandId, option.label(),
                        new GenericUiActionBinding(
                                new CommandUiAction("ASSIGN_HOTSWAP", null,
                                        slot.name() + ":" + commandId, false),
                                context.toolAuthority(),
                                () -> CommandUiActionResults.applyHotswap(
                                        toolInventoryService,
                                        () -> resolveCurrentPlayer(
                                                context.ownerUuid()),
                                        context.toolId(), slot, commandId),
                                false));
            }
        }
    }

    private void addPanelActions(
            CommandUiActionCatalog catalog,
            PageContext context,
            CommandUiSnapshot snapshot
    ) {
        PanelCallbacks panel = buildPanelCallbacks(context);
        addPanel(catalog, "MODE_LINKED", actionLabel(context, "showLinked"),
                "LinkedMode", context.preferenceAuthority(),
                () -> panel.setMode().accept("LinkedMode"));
        if (!context.config().usesBondedCompanionRoster()) {
            addPanel(catalog, "MODE_NEARBY", actionLabel(context, "showNearby"),
                    "NearbyMode", context.preferenceAuthority(),
                    () -> panel.setMode().accept("NearbyMode"));
            addPanel(catalog, "MODE_OWNED", actionLabel(context, "showOwned"),
                    "OwnedMode", context.preferenceAuthority(),
                    () -> panel.setMode().accept("OwnedMode"));
            addPanel(catalog, "TOGGLE_AUTO_LINK", actionLabel(context, "toggleAutoLink"),
                    Boolean.toString(!toolInventoryService
                            .resolvePanelAutoLinkEnabledForTool(
                                    resolveCurrentPlayer(context.ownerUuid()),
                                    context.toolId())),
                    context.genericAuthority(), () -> panel.setAutoLinkEnabled()
                            .accept(!toolInventoryService
                                    .resolvePanelAutoLinkEnabledForTool(
                                            resolveCurrentPlayer(context.ownerUuid()),
                                            context.toolId())));
            addPanel(catalog, "TOGGLE_ACTIVE_HIGHLIGHT",
                    actionLabel(context, "toggleActiveHighlight"),
                    Boolean.toString(!toolInventoryService
                            .resolvePanelActiveHighlightEnabledForTool(
                                    resolveCurrentPlayer(context.ownerUuid()),
                                    context.toolId())),
                    context.genericAuthority(), () -> panel
                            .setActiveHighlightEnabled().accept(!toolInventoryService
                                    .resolvePanelActiveHighlightEnabledForTool(
                                            resolveCurrentPlayer(context.ownerUuid()),
                                            context.toolId())));
            catalog.addGlobal("MANAGE_GROUPS", actionLabel(context, "manageGroups"),
                    managedPanelActions.groupFlowBinding(
                            managedPanelContext(context)));
        }
        addPanel(catalog, "RADIUS_DECREASE", actionLabel(context, "decreaseRadius"), "decrease",
                context.toolAuthority(), panel.decreaseRadius());
        addPanel(catalog, "RADIUS_INCREASE", actionLabel(context, "increaseRadius"), "increase",
                context.toolAuthority(), panel.increaseRadius());
        addPanel(catalog, "CLEAR_FILTERS", actionLabel(context, "clearFilters"), "clear",
                context.preferenceAuthority(), panel.clearFilters());
        for (String sort : List.of("Default", "Name", "Species", "Group", "Happiness", "Hunger", "Thirst")) {
            addPanel(catalog, "SORT_" + sort.toUpperCase(java.util.Locale.ROOT),
                    actionLabel(context, "sortBy", sortLabel(context, sort)),
                    "sort:" + sort, context.preferenceAuthority(),
                    () -> panel.setSort().accept(sort));
        }
        for (String filter : List.of("None", "Name", "Species", "Group")) {
            addPanel(catalog,
                    "FILTER_" + filter.toUpperCase(java.util.Locale.ROOT),
                    actionLabel(context, "filterBy", filterLabel(context, filter)),
                    "filter:" + filter, context.preferenceAuthority(),
                    () -> panel.setFilterMode().accept(filter));
        }
        catalog.addPanel("SET_FILTER_TEXT", actionLabel(context, "setFilterText"),
                managedPanelActions.filterTextBinding(
                        managedPanelContext(context)));
        if (context.genericRosterActions()) {
            addPanel(catalog, "GROUP_ALL", actionLabel(context, "useAllGroups"),
                    "group:" + CommandGroupActivationService.ALL_VALUE,
                    context.genericAuthority(), () -> panel
                            .setGroupActivation().accept(
                                    CommandGroupActivationService.ALL_VALUE));
            addPanel(catalog, "GROUP_NONE", actionLabel(context, "useNoGroups"),
                    "group:" + CommandGroupActivationService.NONE_VALUE,
                    context.genericAuthority(), () -> panel
                            .setGroupActivation().accept(
                                    CommandGroupActivationService.NONE_VALUE));
            snapshot.groups().forEach((groupId, label) -> addPanel(
                    catalog, "GROUP_" + groupId, actionLabel(context, "useGroup", label),
                    "group:" + groupId, context.genericAuthority(),
                    () -> panel.setGroupActivation().accept(groupId)));
        }
    }

    private void addPanel(
            CommandUiActionCatalog catalog,
            String key,
            String label,
            String value,
            BooleanSupplier authority,
            Runnable operation
    ) {
        catalog.addPanel(key, label, genericBinding(
                "PANEL_PREFERENCE", value, authority, operation, false));
    }

    private static String actionLabel(@Nonnull PageContext context,
                                      @Nonnull String action,
                                      Object... arguments) {
        String key = switch (action) {
            case "link" -> "tamework.ui.linkedPanel.card.button.link";
            case "unlink", "release", "cull", "locate", "recall", "setHome",
                    "returnHome", "revive" -> "tamework.ui.linkedPanel.action." + action;
            case "abandon" -> "tamework.ui.linkedPanel.card.button.abandon";
            case "summon", "dismiss" -> "tamework.ui.linkedPanel.roster." + action;
            case "noGroup" -> "tamework.ui.linkedPanel.groupAssign.none";
            default -> "tamework.ui.commandMenu.action." + action;
        };
        return arguments.length == 0
                ? LocalizedText.resolve(context.uiPlayerRef(), key)
                : LocalizedText.format(context.uiPlayerRef(), key, arguments);
    }

    private static String sortLabel(@Nonnull PageContext context, @Nonnull String sort) {
        return LocalizedText.resolve(context.uiPlayerRef(), switch (sort) {
            case "Default" -> "tamework.ui.linkedPanel.sort.default";
            case "Name" -> "tamework.ui.linkedPanel.sort.name";
            case "Species" -> "tamework.ui.linkedPanel.sort.species";
            case "Group" -> "tamework.ui.linkedPanel.sort.group";
            case "Happiness" -> "tamework.ui.linkedPanel.sort.happiness";
            case "Hunger" -> "tamework.ui.linkedPanel.sort.hunger";
            case "Thirst" -> "tamework.ui.linkedPanel.sort.thirst";
            default -> sort;
        });
    }

    private static String filterLabel(@Nonnull PageContext context, @Nonnull String filter) {
        return LocalizedText.resolve(context.uiPlayerRef(), switch (filter) {
            case "None" -> "tamework.ui.linkedPanel.filter.none";
            case "Name" -> "tamework.ui.linkedPanel.filter.name";
            case "Species" -> "tamework.ui.linkedPanel.filter.species";
            case "Group" -> "tamework.ui.linkedPanel.filter.group";
            default -> filter;
        });
    }

    private GenericUiActionBinding genericBinding(
            String kind,
            @Nullable String value,
            BooleanSupplier authority,
            Runnable operation,
            boolean confirmation
    ) {
        return new GenericUiActionBinding(
                new CommandUiAction(kind, null, value, confirmation), authority,
                () -> apply(operation), confirmation);
    }

    private CommandUiManagedPanelActions.Context managedPanelContext(
            PageContext context
    ) {
        return new CommandUiManagedPanelActions.Context(
                context.toolId(), context.preferenceAuthority(),
                context.genericAuthority(),
                () -> resolveCurrentPlayer(context.ownerUuid()), context.config());
    }

    static CompletionStage<CommandUiActionResult> apply(Runnable action) {
        return CommandUiActionResults.apply(action);
    }

    private void addCompanionActions(
            CommandUiActionCatalog catalog,
            PageContext context,
            CommandUiSnapshot snapshot,
            NpcCallbacks npc,
            FeatureCallbacks features
    ) {
        for (com.alechilles.alecstamework.ui.LinkedNpcEntry entry
                : context.snapshot().snapshot().entries()) {
            if (entry == null || entry.npcUuid() == null) continue;
            CommandPanelFeaturePresentation feature =
                    context.snapshot().presentation(entry.npcUuid());
            UUID rowId = rowId(snapshot, entry.npcUuid());
            if (rowId == null) continue;
            if (feature != null && feature.bonded() != null) {
                addBondedActions(catalog, context, rowId, entry.npcUuid(),
                        feature, entry.isTalentsActionVisible()
                                && entry.isTalentsActionEnabled(), features);
            } else {
                addGenericActions(catalog, context, snapshot, rowId, entry,
                        feature, npc, features);
            }
        }
    }

    private void addGenericActions(
            CommandUiActionCatalog catalog,
            PageContext context,
            CommandUiSnapshot snapshot,
            UUID rowId,
            com.alechilles.alecstamework.ui.LinkedNpcEntry entry,
            @Nullable CommandPanelFeaturePresentation feature,
            NpcCallbacks npc,
            FeatureCallbacks features
    ) {
        UUID npcId = entry.npcUuid();
        boolean managed = context.config().usesOwnerCommandFamilyRoster()
                || feature != null && feature.managesRosterRow();
        boolean linked = entry.linked() && !managed;
        boolean genericLinkedOrOwned = !managed
                && (linked || entry.ownedActions());
        boolean releasable = !managed && entry.loaded()
                && !entry.dead() && !entry.captured() && !entry.inCoop()
                && !entry.lost();
        // On a row another owner shares with the viewer each action needs its own access level,
        // as on the card. The viewer's own rows pass every check. The handlers check again.
        boolean mayCommand = entry.viewerMay(AccessAction.COMMAND);
        boolean mayMount = entry.viewerMay(AccessAction.MOUNT);
        boolean ownerOnly = entry.viewerMay(AccessAction.OWNER_ONLY);
        if (!entry.ownedActions() && !linked && releasable) addGenericRow(catalog, rowId, "LINK", actionLabel(context, "link"),
                npcId, null, npc.link(), context.genericAuthority(), false);
        if (linked && !entry.ownedActions()) addGenericRow(catalog, rowId, "UNLINK", actionLabel(context, "unlink"),
                npcId, null, npc.unlink(), context.genericAuthority(),
                false);
        if (!managed && ownerOnly && !entry.captured() && !entry.inCoop() && !entry.stored()) {
            addGenericRow(catalog, rowId, "RELEASE", actionLabel(context, "release"), npcId, null,
                    npc.release(), context.genericAuthority(), true);
        }
        if (releasable && entry.viewerMay(AccessAction.CULL)) {
            addGenericRow(catalog, rowId, "CULL", actionLabel(context, "cull"), npcId, null,
                    npc.cull(), context.genericAuthority(), true);
        }
        if (genericLinkedOrOwned && (mayCommand || entry.active())) addGenericRow(catalog, rowId, "TOGGLE_ACTIVE",
                actionLabel(context, entry.active() ? "setInactive" : "setActive"), npcId, null,
                npc.toggleActive(), context.genericAuthority(), false);
        if (genericLinkedOrOwned && entry.viewerMay(AccessAction.BREED)
                && entry.loaded() && entry.breedingAvailable()) {
            addGenericRow(catalog, rowId, "TOGGLE_BREEDING",
                    actionLabel(context, entry.breedingEnabled() ? "disableBreeding" : "enableBreeding"),
                    npcId, null, npc.toggleBreeding(), context.genericAuthority(), false);
        }
        boolean revive = genericLinkedOrOwned && ownerOnly && (entry.dead() || entry.recoverable())
                && entry.deadRespawnRemainingMs() == 0L
                && (feature == null || !feature.managesPaidRevival() || feature.ordinaryPaidRevival());
        if (revive) addGenericRow(catalog, rowId, "RESPAWN", actionLabel(context, "revive"),
                npcId, null, npc.respawn(), context.genericAuthority(), false);
        if (genericLinkedOrOwned && mayCommand && !entry.dead() && !entry.lost() && !entry.stored()) {
            addGenericRow(catalog, rowId, "LOCATE", actionLabel(context, "locate"), npcId, null,
                    npc.locate(), context.genericAuthority(), false);
        }
        if (genericLinkedOrOwned && mayCommand && context.recallTeleportingEnabled() && !entry.dead()
                && !entry.captured() && !entry.inCoop() && !entry.lost() && !entry.stored()) {
            addGenericRow(catalog, rowId, "RECALL", actionLabel(context, "recall"), npcId, null,
                    npc.recall(), context.genericAuthority(), false);
        }
        if (genericLinkedOrOwned && mayCommand && entry.loaded() && !entry.dead() && !entry.captured()
                && !entry.inCoop() && !entry.lost()) {
            addGenericRow(catalog, rowId, "SET_HOME", actionLabel(context, "setHome"), npcId, null,
                    npc.setHome(), context.genericAuthority(), false);
        }
        if (genericLinkedOrOwned && mayCommand && entry.hasHome() && !entry.dead() && !entry.captured()
                && !entry.inCoop() && !entry.lost() && !entry.stored()) {
            addGenericRow(catalog, rowId, "RETURN_HOME", actionLabel(context, "returnHome"),
                    npcId, null, npc.returnHome(), context.genericAuthority(), false);
        }
        if (genericLinkedOrOwned && mayMount && entry.loaded() && entry.flightToggleAvailable()) {
            addFeatureRow(catalog, rowId, "TOGGLE_FLIGHT", actionLabel(context, "toggleFlight"),
                    npcId, features.flightToggle(), context, false);
        }
        if (genericLinkedOrOwned && mayMount && entry.loaded() && entry.shoulderRideAvailable()) {
            addFeatureRow(catalog, rowId, "TOGGLE_SHOULDER_RIDE",
                    actionLabel(context, "toggleShoulderRide"), npcId, shoulderRideCallback(context),
                    context, false);
        }
        // Talent points are the owner's to spend.
        if (ownerOnly) managedTalentActions.addGenericAction(catalog, rowId, entry,
                context.toolId(), context.genericAuthority(),
                () -> resolveCurrentPlayer(context.ownerUuid()));
        if (feature != null && feature.roster() != null) {
            if (feature.roster().summonEnabled()) addFeatureRow(catalog, rowId,
                    "SUMMON", actionLabel(context, "summon"), npcId, features.summon(), context, false);
            if (feature.roster().dismissEnabled()) addFeatureRow(catalog, rowId,
                    "DISMISS", actionLabel(context, "dismiss"), npcId, features.dismiss(), context, false);
            if (feature.revival() != null
                    && feature.revival().status()
                    == com.alechilles.alecstamework.api.PaidCommandRevivalQuote.Status.READY) {
                addFeatureRow(catalog, rowId, "REVIVE", actionLabel(context, "revive"), npcId,
                        features.revive(), context, true);
            }
        }
        if (linked && mayCommand && context.genericRosterActions()) {
            PanelCallbacks panel = buildPanelCallbacks(context);
            addGroupAssignment(catalog, context, rowId, npcId, "", actionLabel(context, "noGroup"),
                    panel.assignGroup());
            snapshot.groups().forEach((groupId, label) ->
                    addGroupAssignment(catalog, context, rowId, npcId, groupId,
                            actionLabel(context, "assignGroup", label), panel.assignGroup()));
        }
    }

    private void addGroupAssignment(
            CommandUiActionCatalog catalog,
            PageContext context,
            UUID rowId,
            UUID target,
            String groupId,
            String label,
            BiConsumer<UUID, String> operation
    ) {
        catalog.addRow(rowId, "ASSIGN_GROUP:" + groupId, label,
                new GenericUiActionBinding(
                        new CommandUiAction("ASSIGN_GROUP", target, groupId, false),
                        context.genericAuthority(),
                        () -> {
                            operation.accept(target, groupId);
                            return CompletableFuture.completedFuture(
                                    CommandUiActionResult.accepted());
                        }, false));
    }

    private void addBondedActions(
            CommandUiActionCatalog catalog,
            PageContext context,
            UUID rowId,
            UUID presentationId,
            CommandPanelFeaturePresentation feature,
            boolean talentsAvailable,
            FeatureCallbacks features
    ) {
        if (feature.bonded() == null) return;
        var bonded = feature.bonded();
        managedTalentActions.addBondedAction(catalog, rowId,
                context.ownerUuid(), bonded, talentsAvailable,
                (owner, roster, profile) -> resolveBondedContext(
                        context, owner, roster, profile));
        if (bondedActions == null) return;
        var status = bonded.status();
        String kind = switch (status.action()) {
            case SUMMON -> "SUMMON";
            case DISMISS -> "DISMISS";
            case REVIVE -> "REVIVE";
            case NONE -> null;
        };
        if (kind != null && status.actionEnabled()) {
            addBondedRow(catalog, context, rowId, feature, kind,
                    switch (kind) {
                        case "SUMMON" -> actionLabel(context, "summon");
                        case "DISMISS" -> actionLabel(context, "dismiss");
                        default -> actionLabel(context, "revive");
                    }, "REVIVE".equals(kind));
        }
        if (!bonded.reserved()) {
            addBondedRow(catalog, context, rowId, feature, "ABANDON",
                    actionLabel(context, "abandon"), true);
        }
        if (BondedCompanionFlightToggleActionService
                .isFlightToggleAvailable(feature.bonded())) {
            addFeatureRow(catalog, rowId, "TOGGLE_FLIGHT", actionLabel(context, "toggleFlight"),
                    presentationId, features.flightToggle(), context, false);
        }
        if (BondedCompanionShoulderRideActionService
                .isAvailable(feature.bonded())) {
            addFeatureRow(catalog, rowId, "TOGGLE_SHOULDER_RIDE",
                    actionLabel(context, "toggleShoulderRide"), presentationId,
                    shoulderRideCallback(context), context, false);
        }
    }

    private void addGenericRow(
            CommandUiActionCatalog catalog,
            UUID rowId,
            String kind,
            String label,
            UUID target,
            @Nullable String value,
            Consumer<UUID> operation,
            BooleanSupplier authority,
            boolean confirmation
    ) {
        catalog.addRow(rowId, kind, label, new GenericUiActionBinding(
                new CommandUiAction(kind, target, value, confirmation),
                authority, () -> CommandUiActionResults.apply(
                        operation, target), confirmation));
    }

    private void addFeatureRow(
            CommandUiActionCatalog catalog,
            UUID rowId,
            String kind,
            String label,
            UUID target,
            LinkedNpcPanelFeatureAction operation,
            PageContext context,
            boolean confirmation
    ) {
        catalog.addRow(rowId, kind, label, new GenericUiActionBinding(
                new CommandUiAction(kind, target, null, confirmation),
                context.config().usesBondedCompanionRoster()
                        ? context.toolAuthority() : context.genericAuthority(),
                () -> CommandUiActionResults.apply(
                        operation, target, context.ownerUuid()), confirmation));
    }

    private void addBondedRow(
            CommandUiActionCatalog catalog,
            PageContext context,
            UUID rowId,
            CommandPanelFeaturePresentation feature,
            String kind,
            String label,
            boolean confirmation
    ) {
        var bonded = feature.bonded();
        catalog.addBondedRow(rowId, kind, label, new BondedUiActionBinding(
                new CommandUiAction(kind, null, null, confirmation),
                context.ownerUuid(), bonded.rosterId(), bonded.profileId(),
                (owner, roster, profile) -> resolveBondedContext(
                        context, owner, roster, profile), confirmation));
    }

    @Nullable
    private BondedCompanionPanelActionRouter.CurrentUiContext resolveBondedContext(
            PageContext opened,
            UUID ownerUuid,
            String rosterId,
            String profileId
    ) {
        try {
            PlayerRef playerRef = Universe.get() == null ? null
                    : Universe.get().getPlayer(ownerUuid);
            Ref<EntityStore> ref = playerRef == null ? null
                    : playerRef.getReference();
            Store<EntityStore> store = ref == null ? null : ref.getStore();
            Player player = ref == null || !ref.isValid() || store == null
                    ? null : store.getComponent(ref, Player.getComponentType());
            if (player == null) return null;
            var snapshot = toolInventoryService.buildLinkedPanelSnapshotForTool(
                    player, opened.toolId(), opened.config());
            CommandPanelFeaturePresentation current = snapshot == null ? null
                    : snapshot.featurePresentations().values().stream()
                    .filter(candidate -> candidate != null
                            && candidate.bonded() != null
                            && rosterId.equals(candidate.bonded().rosterId())
                            && profileId.equals(candidate.bonded().profileId()))
                    .findFirst().orElse(null);
            return new BondedCompanionPanelActionRouter.CurrentUiContext(
                    ref, store, opened.config(), current,
                    opened.bondedLifecycleAuthority());
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    @Nullable
    private static UUID rowId(CommandUiSnapshot snapshot, UUID companionUuid) {
        for (var row : snapshot.companionRows()) {
            if (Objects.equals(companionUuid, row.companionUuid())) {
                return row.rowId();
            }
        }
        return null;
    }

    private void openStandardFallback(
            CommandUiHostPage.CurrentWorld currentWorld,
            TwCommandItemConfig config,
            String toolId,
            Actions actions,
            BooleanSupplier genericAuthority,
            BondedLifecycleAuthority bondedAuthority
    ) {
        Ref<EntityStore> ref = currentWorld.playerRef();
        Store<EntityStore> store = currentWorld.store();
        Player currentPlayer = ref == null || store == null || !ref.isValid()
                ? null : store.getComponent(ref, Player.getComponentType());
        ItemStack currentTool = currentPlayer == null ? null
                : toolInventoryService.findUniqueToolStack(currentPlayer, toolId);
        if (currentPlayer == null || currentTool == null || currentTool.isEmpty()) return;
        open(currentPlayer, store, config, currentTool, toolId, actions,
                genericAuthority, bondedAuthority, true);
    }

    private boolean canOpen(Player player,
                            Store<EntityStore> store,
                            TwCommandItemConfig config,
                            String toolId,
                            Actions actions) {
        if (player == null || store == null || config == null || actions == null
                || toolId == null || toolId.isBlank() || player.getPageManager() == null) {
            return false;
        }
        TwCommandItemConfig.CommandEntry[] commands = config.getCommandList();
        return commands != null && commands.length > 0;
    }

    private TameworkCommandSelectionPage createPage(Player player,
                                                    Store<EntityStore> store,
                                                    PlayerRef uiPlayerRef,
                                                    TwCommandItemConfig config,
                                                    ItemStack working,
                                                    String toolId,
                                                    Actions actions,
                                                    BooleanSupplier genericCallbackAuthority,
                                                    BondedLifecycleAuthority bondedLifecycleAuthority) {
        return buildPage(player, store, uiPlayerRef, config, working, toolId,
                actions, genericCallbackAuthority, bondedLifecycleAuthority);
    }

    /**
     * Builds the bound presentation after {@link #createPage} has kept the
     * page-opening orchestration separate from its callback wiring.
     */
    private TameworkCommandSelectionPage buildPage(Player player,
                                                   Store<EntityStore> store,
                                                   PlayerRef uiPlayerRef,
                                                   TwCommandItemConfig config,
                                                   ItemStack working,
                                                   String toolId,
                                                   Actions actions,
                                                   BooleanSupplier genericCallbackAuthority,
                                                   BondedLifecycleAuthority bondedLifecycleAuthority) {
        PageContext context = pageContext(player, uiPlayerRef, config, working,
                toolId, actions, genericCallbackAuthority,
                bondedLifecycleAuthority);
        return createSelectionPage(context, buildNpcCallbacks(context),
                buildFeatureCallbacks(context), buildPanelCallbacks(context));
    }

    private PageContext pageContext(
            Player player,
            PlayerRef uiPlayerRef,
            TwCommandItemConfig config,
            @Nullable ItemStack working,
            String toolId,
            Actions actions,
            BooleanSupplier genericCallbackAuthority,
            BondedLifecycleAuthority bondedLifecycleAuthority
    ) {
        return pageContext(player, uiPlayerRef, config, working, toolId, actions,
                genericCallbackAuthority, bondedLifecycleAuthority, new LinkedNpcPanelPageState());
    }

    private PageContext pageContext(
            Player player, PlayerRef uiPlayerRef, TwCommandItemConfig config,
            @Nullable ItemStack working, String toolId, Actions actions,
            BooleanSupplier genericCallbackAuthority,
            BondedLifecycleAuthority bondedLifecycleAuthority,
            LinkedNpcPanelPageState pagination
    ) {
        UUID ownerUuid = player.getUuid();
        boolean genericRosterActions = CommandRosterStorageBoundary
                .allowsGenericRosterActions(config);
        CommandPanelSnapshotState panelSnapshot = new CommandPanelSnapshotState(
                () -> {
                    pagination.setPageSize(com.alechilles.alecstamework.settings.TameworkRuntimeSettings
                            .current().commandPanelCardsPerPage());
                    var snapshot = toolInventoryService.buildLinkedPanelSnapshotForTool(
                            resolveCurrentPlayer(ownerUuid), toolId, config,
                            pagination.enabled() ? pagination : null);
                    if (!pagination.enabled() && config.getRosterStorage() == TwCommandItemConfig.RosterStorage.ItemMetadata) {
                        pagination.setRosterEntries(snapshot.selectionEntries());
                    }
                    return snapshot;
                }
        );
        LinkedPanelRefreshSignalSource pageSignals = pageSignals(ownerUuid, config);
        BooleanSupplier toolAuthority = config.usesBondedCompanionRoster()
                ? () -> {
                    Player current = resolveCurrentPlayer(ownerUuid);
                    return current != null
                            && bondedLifecycleAuthority.allows(current);
                }
                : genericCallbackAuthority;
        return new PageContext(uiPlayerRef, config,
                toolId, actions, ownerUuid, genericRosterActions,
                toolAuthority,
                genericRosterActions ? genericCallbackAuthority : () -> false,
                toolAuthority,
                bondedLifecycleAuthority, panelSnapshot, pagination,
                pageSignals,
                working == null ? null : working.getFromMetadataOrNull(
                        TameworkMetadataKeys.COMMAND_SELECTED_ID, Codec.STRING),
                resolveRequireUnlinkConfirm(),
                CommandTravelSettings.isRecallTeleportingEnabled());
    }

    private final CommandPanelOwnerSignals ownerSignals = new CommandPanelOwnerSignals();

    LinkedPanelRefreshSignalSource pageSignals(Player player,
                                                TwCommandItemConfig config) {
        return pageSignals(player == null ? null : player.getUuid(), config);
    }

    LinkedPanelRefreshSignalSource pageSignals(UUID ownerUuid,
                                                TwCommandItemConfig config) {
        return ownerUuid != null && config != null && config.usesBondedCompanionRoster()
                && bondedRefreshSignals != null
                ? bondedRefreshSignals.forRoster(ownerUuid, config.getBondedRosterId())
                : ownerSignals.forOwner(ownerUuid);
    }

    /**
     * Refreshes the open generic and command-family panels of {@code ownerUuid} after a change that
     * finished outside a panel click, such as a completed restore. Safe from any thread.
     */
    void signalOwnerPanels(UUID ownerUuid) {
        ownerSignals.changed(ownerUuid);
    }

    /**
     * Refreshes every open generic and command-family panel, for a change whose viewers are not
     * known by id. Safe from any thread; bonded panels never list shared companions.
     */
    void signalAllPanels() {
        ownerSignals.changedAll();
    }

    private TameworkCommandSelectionPage createSelectionPage(
            PageContext context, NpcCallbacks npcCallbacks,
            FeatureCallbacks featureCallbacks, PanelCallbacks panelCallbacks) {
        TameworkCommandSelectionPage page = new TameworkCommandSelectionPage(
                context.uiPlayerRef(), context.config(), context.selectedId(),
                context.requireUnlinkConfirm(), context.snapshot()::refreshEntries,
                context.snapshot()::refreshEntries, context.snapshot()::featurePresentations,
                context.snapshot()::emptyStateKey,
                context.config().usesBondedCompanionRoster()
                        ? () -> TameworkCommandSelectionPage.PANEL_MODE_LINKED
                        : () -> toolInventoryService.resolvePanelModeValueForTool(
                        resolveCurrentPlayer(context.ownerUuid()),
                        context.toolId(), context.config()),
                context.config().usesBondedCompanionRoster()
                        ? () -> true : context.genericRosterActions()
                        ? () -> toolInventoryService.resolvePanelAutoLinkEnabledForTool(
                                resolveCurrentPlayer(context.ownerUuid()),
                                context.toolId())
                        : () -> false,
                () -> toolInventoryService.resolvePanelRadiusLabelForTool(
                        resolveCurrentPlayer(context.ownerUuid()),
                        context.toolId(), context.config()),
                () -> toolInventoryService.resolvePanelSortValueForTool(
                        resolveCurrentPlayer(context.ownerUuid()), context.toolId()),
                () -> toolInventoryService.resolvePanelFilterModeValueForTool(
                        resolveCurrentPlayer(context.ownerUuid()), context.toolId()),
                () -> toolInventoryService.resolvePanelFilterInputForTool(
                        resolveCurrentPlayer(context.ownerUuid()), context.toolId()),
                context.genericRosterActions()
                        ? () -> groupAssignPageService.resolveGroupActivationDropdownEntries(
                                resolveCurrentPlayer(context.ownerUuid()),
                                context.toolId())
                        : java.util.List::of,
                context.genericRosterActions()
                        ? () -> groupAssignPageService.resolveGroupActivationValue(
                                resolveCurrentPlayer(context.ownerUuid()),
                                context.toolId(), context.config(),
                                () -> context.snapshot().snapshot().selectionEntries())
                        : () -> "",
                context.genericRosterActions()
                        ? () -> groupAssignPageService.resolveGroupDropdownEntries(
                                resolveCurrentPlayer(context.ownerUuid()),
                                context.toolId())
                        : java.util.List::of,
                command -> context.recallTeleportingEnabled()
                        || !resolutionService.isRecallCommand(command),
                context.recallTeleportingEnabled(), npcCallbacks.link(),
                npcCallbacks.unlink(), npcCallbacks.toggleActive(),
                npcCallbacks.toggleBreeding(), npcCallbacks.release(),
                npcCallbacks.cull(), npcCallbacks.respawn(),
                featureCallbacks.summon(), featureCallbacks.dismiss(),
                featureCallbacks.revive(), featureCallbacks.abandon(),
                featureCallbacks.flightToggle(),
                npcCallbacks.locate(),
                npcCallbacks.recall(), npcCallbacks.setHome(),
                npcCallbacks.returnHome(), npcCallbacks.openTalents(),
                panelCallbacks.setMode(), panelCallbacks.setAutoLinkEnabled(),
                panelCallbacks.decreaseRadius(), panelCallbacks.increaseRadius(),
                panelCallbacks.manageGroups(), panelCallbacks.setSort(),
                panelCallbacks.setFilterMode(), panelCallbacks.setFilterText(),
                panelCallbacks.clearFilters(), panelCallbacks.setGroupActivation(),
                panelCallbacks.assignGroup(), npcCallbacks.selectCommand(),
                context.refreshSignals()
        );
        page.configurePagination(context.pagination());
        page.configureReopen(context.actions().reopenMenu());
        if (context.genericRosterActions()) {
            page.configureGroupColors(() -> groupAssignPageService.resolveGroupColors(
                    resolveCurrentPlayer(context.ownerUuid()), context.toolId()));
        }
        page.configureActiveHighlight(new CommandActiveHighlightBinding(
                context.genericRosterActions(),
                context.genericRosterActions()
                        ? () -> toolInventoryService.resolvePanelActiveHighlightEnabledForTool(
                                resolveCurrentPlayer(context.ownerUuid()),
                                context.toolId())
                        : () -> false,
                panelCallbacks.setActiveHighlightEnabled()
        ));
        if (context.genericRosterActions() && !context.config().usesOwnerCommandFamilyRoster()) {
            page.configureCompanions(new com.alechilles.alecstamework.ui.CompanionPanelBinding(
                    () -> CommandCompanionPreferences.state(toolInventoryService.findToolStack(resolveCurrentPlayer(context.ownerUuid()), context.toolId())),
                    state -> { if (context.genericAuthority().getAsBoolean()) toolInventoryService.mutateToolStack(resolveCurrentPlayer(context.ownerUuid()), context.toolId(), stack -> CommandCompanionPreferences.state(stack, state)); },
                    () -> CommandCompanionPreferences.nearby(toolInventoryService.findToolStack(resolveCurrentPlayer(context.ownerUuid()), context.toolId())),
                    nearby -> { if (context.genericAuthority().getAsBoolean()) toolInventoryService.mutateToolStack(resolveCurrentPlayer(context.ownerUuid()), context.toolId(), stack -> CommandCompanionPreferences.nearby(stack, nearby)); },
                    (id, groups) -> { if (context.genericAuthority().getAsBoolean()) groupAssignPageService.applyGroupAssignments(resolveCurrentPlayer(context.ownerUuid()), context.toolId(), context.config(), id, groups); },
                    group -> { if (context.genericAuthority().getAsBoolean()) groupAssignPageService.applyGroupActivation(resolveCurrentPlayer(context.ownerUuid()), context.toolId(), context.config(), group, true); }
            ));
        }
        if (context.genericRosterActions() && !context.config().usesOwnerCommandFamilyRoster()) {
            page.configureViews(CommandCompanionViewService.bind(toolInventoryService, groupAssignPageService,
                    () -> resolveCurrentPlayer(context.ownerUuid()), context.genericAuthority(),
                    context.toolId(), context.config()));
        }
        page.configureShoulderRideCallback(shoulderRideCallback(context));
        if (context.genericRosterActions()) {
            page.configureForgetCallback(guardedUuid(context.genericAuthority(), context.actions().forget()));
        }
        page.configureHotswapAssignments(
                () -> toolInventoryService.findActiveToolStack(
                        resolveCurrentPlayer(context.ownerUuid()), context.toolId()),
                (slot, commandId) -> toolInventoryService.mutateActiveToolStack(
                        resolveCurrentPlayer(context.ownerUuid()), context.toolId(), stack ->
                                new CommandHotswapAssignmentStore().write(stack, slot, commandId))
        );
        return page;
    }

    private NpcCallbacks buildNpcCallbacks(PageContext context) {
        Consumer<UUID> ignoredUuid = ignored -> { };
        Consumer<String> ignoredString = ignored -> { };
        BooleanSupplier authority = context.genericAuthority();
        if (!context.genericRosterActions()) {
            Consumer<UUID> openBondedTalents = context.config()
                    .usesBondedCompanionRoster()
                    ? uuid -> openBondedTalentPage(context, uuid)
                    : ignoredUuid;
            return new NpcCallbacks(ignoredUuid, ignoredUuid, ignoredUuid,
                    ignoredUuid, ignoredUuid, ignoredUuid, ignoredUuid,
                    ignoredUuid, ignoredUuid, ignoredUuid, ignoredUuid,
                    openBondedTalents, context.actions().selectCommand());
        }
        String toolId = context.toolId();
        TwCommandItemConfig config = context.config();
        return new NpcCallbacks(
                guardedUuid(authority, uuid -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applyLink(player, toolId, config, uuid))),
                guardedUuid(authority, context.actions().unlink()),
                guardedUuid(authority, uuid -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applyToggleActive(player, toolId, config, uuid))),
                guardedUuid(authority, uuid -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applyToggleBreeding(player, toolId, config, uuid))),
                guardedUuid(authority, context.actions().release()),
                guardedUuid(authority, context.actions().cull()),
                guardedUuid(authority, context.actions().respawn()),
                guardedUuid(authority, context.actions().locate()),
                guardedUuid(authority, context.actions().recall()),
                guardedUuid(authority, context.actions().setHome()),
                guardedUuid(authority, context.actions().returnHome()),
                guardedUuid(authority, uuid -> withCurrentPlayer(
                        context.ownerUuid(), player -> talentPageService.openTalentPage(
                                player, toolId, uuid,
                                context.actions().reopenMenu()))),
                guardedString(authority, context.actions().selectCommand()));
    }

    private void openBondedTalentPage(PageContext context, UUID presentationUuid) {
        if (bondedTalentPages == null || presentationUuid == null) {
            return;
        }
        CommandPanelFeaturePresentation feature = context.snapshot()
                .presentation(presentationUuid);
        if (feature != null && feature.bonded() != null) {
            withCurrentPlayer(context.ownerUuid(), player ->
                    bondedTalentPages.open(player, feature.bonded(),
                            context.actions().reopenMenu()));
        }
    }

    private FeatureCallbacks buildFeatureCallbacks(PageContext context) {
        return new FeatureCallbacks(
                featureCallback(context, FeatureAction.SUMMON),
                featureCallback(context, FeatureAction.DISMISS),
                featureCallback(context, FeatureAction.REVIVE),
                featureCallback(context, FeatureAction.ABANDON),
                flightToggleCallback(context));
    }

    private LinkedNpcPanelFeatureAction flightToggleCallback(PageContext context) {
        return (uuid, eventRef, eventStore) -> {
            if (context.config().usesBondedCompanionRoster()) {
                CommandPanelFeaturePresentation feature = context.snapshot().presentation(uuid);
                if (feature == null || feature.bonded() == null
                        || !BondedCompanionFlightToggleActionService
                        .isFlightToggleAvailable(feature.bonded())) return;
                routeFlightToggle(context.ownerUuid(), eventRef, eventStore,
                        context.config(), context.toolId(), feature.bonded(),
                        context.bondedLifecycleAuthority());
                return;
            }
            com.alechilles.alecstamework.ui.LinkedNpcEntry entry = context.snapshot()
                    .entry(uuid);
            if (!context.genericRosterActions() || !context.genericAuthority().getAsBoolean()
                    || entry == null || !(entry.linked() || entry.ownedActions()) || !entry.loaded()
                    || !entry.flightToggleAvailable()
                    || linkedFlightToggleActions == null) return;
            linkedFlightToggleActions.toggle(context.ownerUuid(), eventRef, eventStore,
                    context.toolId(), uuid);
        };
    }

    boolean routeFlightToggle(UUID ownerUuid, Ref<EntityStore> eventRef,
                              Store<EntityStore> eventStore,
                              TwCommandItemConfig config, String itemId,
                              com.alechilles.alecstamework.ui.BondedCompanionPanelPresentation row,
                              BondedLifecycleAuthority authority) {
        if (flightToggleActions == null || config == null
                || !config.usesBondedCompanionRoster() || row == null
                || !BondedCompanionFlightToggleActionService.isFlightToggleAvailable(row)) return false;
        Player player = flightTogglePlayers == null ? null
                : flightTogglePlayers.resolve(ownerUuid, eventRef, eventStore);
        if (player == null || authority == null || !authority.allows(player)) return false;
        return flightToggleActions.toggle(ownerUuid, eventRef, eventStore, itemId, row);
    }

    private LinkedNpcPanelFeatureAction featureCallback(
            PageContext context, FeatureAction action) {
        Consumer<UUID> ordinaryRevive = guardedUuid(context.genericAuthority(), context.actions().respawn());
        return (uuid, eventRef, eventStore) -> {
            CommandPanelFeaturePresentation feature = context.snapshot() == null
                    ? null : context.snapshot().presentation(uuid);
            // A confirmed cost dialog of an ordinary companion uses the card's own revive, which
            // checks and charges the same cost.
            if (action == FeatureAction.REVIVE && feature != null && feature.ordinaryPaidRevival()
                    && !context.config().usesBondedCompanionRoster()) {
                ordinaryRevive.accept(uuid);
                return;
            }
            applyFeatureAction(context.ownerUuid(), eventRef, eventStore, context.config(), uuid,
                    action, context.snapshot(), context.bondedLifecycleAuthority());
        };
    }

    private PanelCallbacks buildPanelCallbacks(PageContext context) {
        Consumer<String> ignoredString = ignored -> { };
        Consumer<Boolean> ignoredBoolean = ignored -> { };
        Runnable ignoredAction = () -> { };
        String toolId = context.toolId();
        TwCommandItemConfig config = context.config();
        BooleanSupplier genericAuthority = context.genericAuthority();
        BooleanSupplier toolAuthority = context.toolAuthority();
        BooleanSupplier preferenceAuthority = context.preferenceAuthority();
        return new PanelCallbacks(
                context.config().usesBondedCompanionRoster() ? ignoredString
                        : guardedString(preferenceAuthority, value -> withCurrentPlayer(
                                context.ownerUuid(), player -> panelActionService
                                        .applySetPanelMode(player, toolId, value))),
                context.genericRosterActions() ? guardedBoolean(genericAuthority,
                        enabled -> withCurrentPlayer(context.ownerUuid(), player ->
                                panelActionService.applySetAutoLinkEnabled(
                                        player, toolId, config, enabled))) : ignoredBoolean,
                context.genericRosterActions() ? guardedBoolean(genericAuthority,
                        enabled -> withCurrentPlayer(context.ownerUuid(), player ->
                                panelActionService.applySetActiveHighlightEnabled(
                                        player, toolId, config, enabled))) : ignoredBoolean,
                guardedAction(toolAuthority, () -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applyAdjustPanelRadius(player, toolId, config, false))),
                guardedAction(toolAuthority, () -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applyAdjustPanelRadius(player, toolId, config, true))),
                context.genericRosterActions() ? guardedAction(genericAuthority,
                        context.actions().manageGroups()) : ignoredAction,
                guardedString(preferenceAuthority, value -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applySetSort(player, toolId, value))),
                guardedString(preferenceAuthority, value -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applySetFilterMode(player, toolId, value))),
                guardedString(preferenceAuthority, value -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applySetSelectedFilterText(player, toolId, value))),
                guardedAction(preferenceAuthority, () -> withCurrentPlayer(
                        context.ownerUuid(), player -> panelActionService
                                .applyClearFilters(player, toolId))),
                context.genericRosterActions() ? guardedString(genericAuthority,
                        value -> withCurrentPlayer(context.ownerUuid(), player ->
                                groupAssignPageService.applyGroupActivation(
                                        player, toolId, config, value))) : ignoredString,
                context.genericRosterActions() ? guardedPair(genericAuthority,
                        (uuid, group) -> withCurrentPlayer(context.ownerUuid(), player ->
                                groupAssignPageService.applyGroupAssignment(
                                        player, toolId, config, uuid, group)))
                        : (ignoredUuid, ignoredGroup) -> { });
    }

    private static void withCurrentPlayer(
            UUID ownerUuid,
            Consumer<Player> action
    ) {
        Player player = resolveCurrentPlayer(ownerUuid);
        if (player != null) action.accept(player);
    }

    @Nullable
    private static Player resolveCurrentPlayer(UUID ownerUuid) {
        PlayerRef playerRef = Universe.get() == null ? null
                : Universe.get().getPlayer(ownerUuid);
        Ref<EntityStore> ref = playerRef == null ? null : playerRef.getReference();
        Store<EntityStore> store = ref == null || !ref.isValid()
                ? null : ref.getStore();
        return store == null ? null
                : store.getComponent(ref, Player.getComponentType());
    }

    private void applyFeatureAction(
            UUID ownerUuid,
            Ref<EntityStore> eventPlayerRef,
            Store<EntityStore> store,
            TwCommandItemConfig config,
            UUID presentationUuid,
            FeatureAction action,
            CommandPanelSnapshotState snapshot,
            BondedLifecycleAuthority bondedLifecycleAuthority
    ) {
        CommandPanelFeaturePresentation feature = snapshot == null
                ? null : snapshot.presentation(presentationUuid);
        routeFeatureAction(ownerUuid, eventPlayerRef, store, config,
                presentationUuid,
                feature, action, bondedLifecycleAuthority);
    }

    FeatureRoute routeFeatureAction(
            Player player,
            Store<EntityStore> store,
            TwCommandItemConfig config,
            UUID presentationUuid,
            CommandPanelFeaturePresentation feature,
            FeatureAction action
    ) {
        return routeFeatureAction(player, store, config, presentationUuid,
                feature, action, ignored -> true);
    }

    private FeatureRoute routeFeatureAction(
            UUID ownerUuid,
            Ref<EntityStore> eventPlayerRef,
            Store<EntityStore> store,
            TwCommandItemConfig config,
            UUID presentationUuid,
            CommandPanelFeaturePresentation feature,
            FeatureAction action,
            BondedLifecycleAuthority bondedLifecycleAuthority
    ) {
        if (config != null && config.usesBondedCompanionRoster()) {
            if (bondedActions != null) {
                bondedActions.route(ownerUuid, eventPlayerRef, store, config,
                        feature, switch (action) {
                    case SUMMON -> BondedCompanionPanelActionService.Action.SUMMON;
                    case DISMISS -> BondedCompanionPanelActionService.Action.STORE;
                    case REVIVE -> BondedCompanionPanelActionService.Action.REVIVE;
                    case ABANDON -> BondedCompanionPanelActionService.Action.ABANDON;
                        }, bondedLifecycleAuthority);
            }
            return FeatureRoute.BONDED;
        }
        Player eventPlayer = BondedCompanionPanelActionRouter.resolvePlayerFromEvent(
                ownerUuid, eventPlayerRef, store);
        if (eventPlayer == null) {
            return FeatureRoute.IGNORED;
        }
        return dispatchGenericFeatureAction(
                eventPlayer, config, presentationUuid, action);
    }

    private FeatureRoute routeFeatureAction(
            Player player,
            Store<EntityStore> store,
            TwCommandItemConfig config,
            UUID presentationUuid,
            CommandPanelFeaturePresentation feature,
            FeatureAction action,
            BondedLifecycleAuthority bondedLifecycleAuthority
    ) {
        if (config != null && config.usesBondedCompanionRoster()) {
            if (bondedActions != null) {
                bondedActions.route(player, store, config, feature,
                        switch (action) {
                    case SUMMON -> BondedCompanionPanelActionService.Action.SUMMON;
                    case DISMISS -> BondedCompanionPanelActionService.Action.STORE;
                    case REVIVE -> BondedCompanionPanelActionService.Action.REVIVE;
                    case ABANDON -> BondedCompanionPanelActionService.Action.ABANDON;
                        }, bondedLifecycleAuthority);
            }
            return FeatureRoute.BONDED;
        }
        return dispatchGenericFeatureAction(
                player, config, presentationUuid, action);
    }

    private FeatureRoute dispatchGenericFeatureAction(
            Player player,
            TwCommandItemConfig config,
            UUID presentationUuid,
            FeatureAction action
    ) {
        if (featureActions == null) {
            return FeatureRoute.IGNORED;
        }
        switch (action) {
            case SUMMON -> featureActions.summon(player, config, presentationUuid);
            case DISMISS -> featureActions.dismiss(player, config, presentationUuid);
            case REVIVE -> featureActions.revive(player, config, presentationUuid);
            case ABANDON -> { }
        }
        return FeatureRoute.GENERIC;
    }

    private boolean resolveRequireUnlinkConfirm() {
        com.alechilles.alecstamework.config.assets.TwGlobalConfig globalConfig =
                com.alechilles.alecstamework.config.assets.TwGlobalConfig.resolveActive();
        return globalConfig == null || globalConfig.isCommandLinkedPanelRequireUnlinkConfirm();
    }

    private boolean openPage(Player player,
                             Ref<EntityStore> playerRef,
                             Store<EntityStore> store,
                             CustomUIPage page) {
        try {
            player.getPageManager().openCustomPage(playerRef, store, page);
            return true;
        } catch (Throwable throwable) {
            LOGGER.log(Level.WARNING,
                    "[tw-command-menu] selection page open failed", throwable);
            TameworkTelemetryEvents.recordErrorIfAvailable(
                    "ui_page_open_failed",
                    throwable,
                    TameworkTelemetryContext.uiPage(
                            "TameworkCommandSelectionPage",
                            "command_item",
                            "open",
                            "Failed to open command selection page."
                    ).build()
            );
            return false;
        }
    }

    private static int commandCount(TwCommandItemConfig config) {
        if (config == null || config.getCommandList() == null) {
            return 0;
        }
        return config.getCommandList().length;
    }

    /** Binds one generic action only when its caller supplies a real outcome. */
    CommandUiActionHandle bindGenericUiAction(
            CommandUiSessionImpl session,
            GenericUiActionBinding binding
    ) {
        return actionBindingService.bindGeneric(session, binding);
    }

    /** Binds one bonded action to stable IDs and a current-world resolver. */
    @Nullable
    CommandUiActionHandle bindBondedUiAction(
            CommandUiSessionImpl session,
            BondedUiActionBinding binding
    ) {
        return actionBindingService.bindBonded(session, binding);
    }

    record GenericUiActionBinding(
            CommandUiAction action,
            BooleanSupplier authority,
            java.util.function.Supplier<CompletionStage<CommandUiActionResult>> operation,
            boolean confirmationRequired,
            @Nullable CommandUiActionGateway.RequestActionExecutor requestOperation,
            CommandUiActionGateway.InputPolicy inputPolicy,
            int maximumInputLength,
            @Nullable SessionUiActionExecutor sessionOperation
    ) {
        GenericUiActionBinding(
                CommandUiAction action,
                BooleanSupplier authority,
                java.util.function.Supplier<CompletionStage<CommandUiActionResult>> operation,
                boolean confirmationRequired
        ) {
            this(action, authority, operation, confirmationRequired, null,
                    CommandUiActionGateway.InputPolicy.NONE, 0, null);
        }

        GenericUiActionBinding {
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(authority, "authority");
            Objects.requireNonNull(operation, "operation");
            Objects.requireNonNull(inputPolicy, "inputPolicy");
            if (requestOperation == null
                    && inputPolicy != CommandUiActionGateway.InputPolicy.NONE) {
                throw new IllegalArgumentException(
                        "Text input policy requires a request operation.");
            }
        }
    }

    @FunctionalInterface
    interface SessionUiActionExecutor {
        CompletionStage<CommandUiActionResult> execute(
                CommandUiSessionImpl session);
    }

    record BondedUiActionBinding(
            CommandUiAction action,
            UUID ownerUuid,
            String rosterId,
            String profileId,
            BondedCompanionPanelActionRouter.CurrentUiContextResolver contextResolver,
            boolean confirmationRequired,
            @Nullable SessionUiActionExecutor sessionOperation
    ) {
        BondedUiActionBinding(
                CommandUiAction action,
                UUID ownerUuid,
                String rosterId,
                String profileId,
                BondedCompanionPanelActionRouter.CurrentUiContextResolver contextResolver,
                boolean confirmationRequired
        ) {
            this(action, ownerUuid, rosterId, profileId, contextResolver,
                    confirmationRequired, null);
        }

        BondedUiActionBinding {
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(ownerUuid, "ownerUuid");
            if (rosterId == null || rosterId.isBlank()) {
                throw new IllegalArgumentException("rosterId is required");
            }
            if (profileId == null || profileId.isBlank()) {
                throw new IllegalArgumentException("profileId is required");
            }
            Objects.requireNonNull(contextResolver, "contextResolver");
        }
    }

    record Actions(Consumer<UUID> unlink,
                   Consumer<UUID> release,
                   Consumer<UUID> cull,
                   Consumer<UUID> respawn,
                   Consumer<UUID> locate,
                   Consumer<UUID> recall,
                   Consumer<UUID> setHome,
                   Consumer<UUID> returnHome,
                   Runnable manageGroups,
                   Runnable reopenMenu,
                   Consumer<String> selectCommand,
                   Consumer<UUID> forget) {
        /** Without the panel's Forget (spec 8.14). */
        Actions(Consumer<UUID> unlink, Consumer<UUID> release, Consumer<UUID> cull, Consumer<UUID> respawn,
                Consumer<UUID> locate, Consumer<UUID> recall, Consumer<UUID> setHome, Consumer<UUID> returnHome,
                Runnable manageGroups, Runnable reopenMenu, Consumer<String> selectCommand) {
            this(unlink, release, cull, respawn, locate, recall, setHome, returnHome, manageGroups, reopenMenu,
                    selectCommand, ignored -> { });
        }
    }

    private record PageContext(
            PlayerRef uiPlayerRef,
            TwCommandItemConfig config,
            String toolId,
            Actions actions,
            UUID ownerUuid,
            boolean genericRosterActions,
            BooleanSupplier toolAuthority,
            BooleanSupplier genericAuthority,
            BooleanSupplier preferenceAuthority,
            BondedLifecycleAuthority bondedLifecycleAuthority,
            CommandPanelSnapshotState snapshot,
            LinkedNpcPanelPageState pagination,
            LinkedPanelRefreshSignalSource refreshSignals,
            String selectedId,
            boolean requireUnlinkConfirm,
            boolean recallTeleportingEnabled) {
    }

    private record InitialUiState(
            CommandUiSnapshot snapshot,
            CommandPanelSnapshotState panelSnapshot
    ) {
    }

    private record NpcCallbacks(
            Consumer<UUID> link,
            Consumer<UUID> unlink,
            Consumer<UUID> toggleActive,
            Consumer<UUID> toggleBreeding,
            Consumer<UUID> release,
            Consumer<UUID> cull,
            Consumer<UUID> respawn,
            Consumer<UUID> locate,
            Consumer<UUID> recall,
            Consumer<UUID> setHome,
            Consumer<UUID> returnHome,
            Consumer<UUID> openTalents,
            Consumer<String> selectCommand) {
    }

    private record FeatureCallbacks(
            LinkedNpcPanelFeatureAction summon,
            LinkedNpcPanelFeatureAction dismiss,
            LinkedNpcPanelFeatureAction revive,
            LinkedNpcPanelFeatureAction abandon,
            LinkedNpcPanelFeatureAction flightToggle) {
    }

    private record PanelCallbacks(
            Consumer<String> setMode,
            Consumer<Boolean> setAutoLinkEnabled,
            Consumer<Boolean> setActiveHighlightEnabled,
            Runnable decreaseRadius,
            Runnable increaseRadius,
            Runnable manageGroups,
            Consumer<String> setSort,
            Consumer<String> setFilterMode,
            Consumer<String> setFilterText,
            Runnable clearFilters,
            Consumer<String> setGroupActivation,
            BiConsumer<UUID, String> assignGroup) {
    }

    enum FeatureAction {
        SUMMON,
        DISMISS,
        REVIVE,
        ABANDON
    }

    enum FeatureRoute { BONDED, GENERIC, IGNORED }

    /** Validates bonded tool authority against the player resolved by an event. */
    @FunctionalInterface
    interface BondedLifecycleAuthority {
        boolean allows(Player player);
    }

    @FunctionalInterface
    interface FlightToggleAction {
        boolean toggle(UUID ownerUuid, Ref<EntityStore> eventPlayerRef,
                       Store<EntityStore> eventStore, String itemId,
                       com.alechilles.alecstamework.ui.BondedCompanionPanelPresentation row);
    }

    private LinkedNpcPanelFeatureAction shoulderRideCallback(PageContext context) {
        return (uuid, eventRef, eventStore) -> {
            if (!context.config().usesBondedCompanionRoster()) {
                com.alechilles.alecstamework.ui.LinkedNpcEntry entry =
                        context.snapshot().entry(uuid);
                if (context.genericRosterActions()
                        && context.genericAuthority().getAsBoolean()
                        && linkedShoulderRideActions != null && entry != null
                        && (entry.linked() || entry.ownedActions()) && entry.loaded()
                        && entry.shoulderRideAvailable()) {
                    linkedShoulderRideActions.toggle(context.ownerUuid(), eventRef,
                            eventStore, context.toolId(), uuid);
                }
                return;
            }
            if (shoulderRideActions == null) return;
            CommandPanelFeaturePresentation feature =
                    context.snapshot().presentation(uuid);
            if (feature == null || feature.bonded() == null
                    || !BondedCompanionShoulderRideActionService
                    .isAvailable(feature.bonded())) return;
            Player player = flightTogglePlayers == null ? null
                    : flightTogglePlayers.resolve(context.ownerUuid(), eventRef,
                    eventStore);
            if (player == null || context.bondedLifecycleAuthority() == null
                    || !context.bondedLifecycleAuthority().allows(player)) return;
            shoulderRideActions.toggle(context.ownerUuid(), eventRef, eventStore,
                    feature.bonded());
        };
    }

    void configureShoulderRideAction(
            @javax.annotation.Nullable ShoulderRideAction action) {
        shoulderRideActions = action;
    }

    void configureLinkedShoulderRideAction(
            @javax.annotation.Nullable LinkedShoulderRideAction action) {
        linkedShoulderRideActions = action;
    }

    @FunctionalInterface
    interface LinkedFlightToggleAction {
        boolean toggle(UUID ownerUuid, Ref<EntityStore> eventPlayerRef,
                       Store<EntityStore> eventStore, String itemId,
                       UUID npcUuid);
    }

    @FunctionalInterface
    interface ShoulderRideAction {
        boolean toggle(UUID ownerUuid, Ref<EntityStore> eventPlayerRef,
                       Store<EntityStore> eventStore,
                       com.alechilles.alecstamework.ui.BondedCompanionPanelPresentation row);
    }

    @FunctionalInterface
    interface LinkedShoulderRideAction {
        boolean toggle(UUID ownerUuid, Ref<EntityStore> eventPlayerRef,
                       Store<EntityStore> eventStore, String itemId,
                       UUID npcUuid);
    }

    @FunctionalInterface
    interface EventPlayerResolver {
        Player resolve(UUID ownerUuid, Ref<EntityStore> eventPlayerRef,
                       Store<EntityStore> eventStore);
    }
}
