package com.alechilles.alecstamework.ui;

import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.config.overrides.TwConfigAssetDescriptor;
import com.alechilles.alecstamework.config.overrides.TwConfigFamily;
import com.alechilles.alecstamework.config.overrides.TwConfigJsonUtil;
import com.alechilles.alecstamework.config.overrides.TwConfigOverrideManager;
import com.alechilles.alecstamework.config.overrides.TwConfigSnapshot;
import com.alechilles.alecstamework.localization.LocalizedText;
import com.alechilles.alecstamework.metrics.TameworkTelemetryContext;
import com.alechilles.alecstamework.metrics.TameworkTelemetryEvents;
import com.alechilles.beacon.api.TelemetryEventContext;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.hypixel.hytale.codec.Codec;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.ui.DropdownEntryInfo;
import com.hypixel.hytale.server.core.ui.LocalizableString;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * In-world TwConfig editor page (asset-editor style property grid).
 */
public final class TameworkConfigEditorPage
        extends InteractiveCustomUIPage<TameworkConfigEditorPage.EventPayload> {
    public static final String UI_PATH = "TameworkConfigEditorPage.ui";
    private static final String UI_SECTION_ROW = "TameworkConfigEditorSectionRow.ui";
    private static final String UI_FIELD_ROW = "TameworkConfigEditorFieldRow.ui";
    private static final String UI_ASSET_ROW = "TameworkConfigEditorAssetListRow.ui";

    private static final String K_ACTION = "Action";
    private static final String K_PATH = "Path";
    private static final String K_FIELD_VALUE = "@FieldValueInput";
    private static final String K_FIELD_BOOL = "@FieldValueBool";
    private static final String K_MOD_KEY = "@SelectedModKey";
    private static final String K_FAMILY_KEY = "@SelectedFamilyKey";
    private static final String K_ASSET_KEY = "@SelectedAssetKey";
    private static final String K_ASSET_FILTER = "@AssetFilterInput";
    private static final String K_PROPERTY_FILTER = "@PropertyFilterInput";

    private static final String A_REFRESH = "Refresh";
    private static final String A_APPLY_REQUEST = "ApplyRequest";
    private static final String A_APPLY_CONFIRM = "ApplyConfirm";
    private static final String A_APPLY_CANCEL = "ApplyCancel";
    private static final String A_CLOSE = "Close";
    private static final String A_SELECT_ASSET = "SelectAsset";
    private static final String A_TOGGLE_SECTION = "ToggleSection";
    private static final String A_RESET = "Reset";
    private static final String A_SET_VALUE = "SetValue";
    private static final String PARENT_NONE_VALUE = "__none__";
    private static final String MOD_ALL_KEY = "__all_mods__";
    private static final String MOD_LOCAL_KEY = "__local_overrides__";
    private static final int TOOLTIP_WRAP_COLUMNS = 88;

    private final Tamework plugin;
    private final World world;
    private final TwConfigOverrideManager overrideManager;

    private TwConfigSnapshot snapshot;
    private final LinkedHashMap<String, TwConfigAssetDescriptor> descriptorByKey = new LinkedHashMap<>();
    private final LinkedHashMap<String, ModView> modByKey = new LinkedHashMap<>();
    private final LinkedHashMap<String, ModView> modByDescriptorKey = new LinkedHashMap<>();
    private final LinkedHashMap<String, TwConfigSnapshot.FamilyView> familyByKey = new LinkedHashMap<>();
    private final LinkedHashMap<String, JsonObject> sourceByKey = new LinkedHashMap<>();
    private final LinkedHashMap<String, JsonObject> diskByKey = new LinkedHashMap<>();
    private final LinkedHashMap<String, JsonObject> draftByKey = new LinkedHashMap<>();
    private final LinkedHashMap<String, LinkedHashMap<String, String>> inputByDescriptor = new LinkedHashMap<>();
    private final LinkedHashMap<String, LinkedHashMap<String, String>> validationByDescriptor = new LinkedHashMap<>();
    private final LinkedHashMap<String, LinkedHashMap<String, Boolean>> collapsedSectionsByDescriptor = new LinkedHashMap<>();

    private String selectedModKey;
    private String selectedFamilyKey;
    private String selectedDescriptorKey;
    private String assetFilter = "";
    private String propertyFilter = "";
    private String statusLine = "";
    private String warningLine = "";
    private boolean applyConfirmVisible = false;
    private boolean applyInProgress = false;

    public TameworkConfigEditorPage(@Nonnull PlayerRef playerRef,
                                    @Nonnull Tamework plugin,
                                    @Nonnull World world) {
        super(playerRef, CustomPageLifetime.CanDismiss, EventPayload.CODEC);
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.world = Objects.requireNonNull(world, "world");
        this.overrideManager = Objects.requireNonNull(plugin.getConfigOverrideManager(), "overrideManager");
        reloadSnapshot(false);
    }

    @Override
    public void build(@Nonnull Ref<EntityStore> ref,
                      @Nonnull UICommandBuilder commandBuilder,
                      @Nonnull UIEventBuilder eventBuilder,
                      @Nonnull Store<EntityStore> store) {
        try {
            commandBuilder.append(UI_PATH);
            bindStaticEvents(eventBuilder);
            render(commandBuilder, eventBuilder);
        } catch (Throwable throwable) {
            plugin.getTelemetryEvents().recordError(
                    "ui_page_build_failed",
                    throwable,
                    TameworkTelemetryContext.uiPage(
                            "TameworkConfigEditorPage",
                            "settings_ui",
                            "build",
                            "Failed to build Tamework config editor page."
                    ).build()
            );
            throw throwable;
        }
    }

    @Override
    public void handleDataEvent(@Nonnull Ref<EntityStore> ref,
                                @Nonnull Store<EntityStore> store,
                                @Nonnull EventPayload data) {
        String action = trim(data.action);
        if (!action.isBlank()) {
            switch (action) {
                case A_CLOSE -> close();
                case A_REFRESH -> {
                    reloadSnapshot(true);
                    applyConfirmVisible = false;
                    statusLine = tr("tamework.ui.configEditor.status.refreshed");
                    warningLine = "";
                    refreshUi();
                }
                case A_APPLY_REQUEST -> {
                    onApplyRequest();
                    refreshUi();
                }
                case A_APPLY_CONFIRM -> {
                    onApplyConfirm();
                    refreshUi();
                }
                case A_APPLY_CANCEL -> {
                    applyConfirmVisible = false;
                    refreshUi();
                }
                case A_TOGGLE_SECTION -> {
                    toggleSection(data.path);
                    refreshUi();
                }
                case A_SELECT_ASSET -> {
                    String key = resolveDescriptorKey(trim(data.path));
                    if (key != null && !Objects.equals(key, selectedDescriptorKey)) {
                        selectedDescriptorKey = key;
                        warningLine = "";
                        statusLine = "";
                    }
                    refreshUi();
                }
                case A_RESET -> {
                    resetField(data.path);
                    refreshUi();
                }
                case A_SET_VALUE -> {
                    FieldDef field = fieldForSelectedPath(data.path);
                    String incomingValue = data.value;
                    if (incomingValue == null && data.boolValue != null) {
                        incomingValue = data.boolValue ? "true" : "false";
                    }
                    stageValue(data.path, incomingValue);
                    if (shouldRefreshAfterSetValue(field)) {
                        refreshUi();
                    } else {
                        refreshNotice();
                    }
                }
                default -> {
                }
            }
            return;
        }

        boolean shouldRefresh = false;
        if (data.modKey != null) {
            String key = resolveModKey(trim(data.modKey));
            if (key != null && !Objects.equals(key, selectedModKey)) {
                selectedModKey = key;
                selectedDescriptorKey = null;
                warningLine = "";
                statusLine = "";
                ensureSelectedFamily();
                ensureSelectedDescriptor();
                shouldRefresh = true;
            }
        }
        if (data.familyKey != null) {
            String key = resolveFamilyKey(trim(data.familyKey));
            if (key != null && !Objects.equals(key, selectedFamilyKey)) {
                selectedFamilyKey = key;
                selectedDescriptorKey = null;
                warningLine = "";
                statusLine = "";
                ensureSelectedDescriptor();
                shouldRefresh = true;
            }
        }
        if (data.assetFilter != null && !looksLikeSelectorExpression(data.assetFilter)) {
            String nextAssetFilter = sanitizeFilter(data.assetFilter);
            if (!Objects.equals(nextAssetFilter, assetFilter)) {
                assetFilter = nextAssetFilter;
                ensureSelectedDescriptor();
                shouldRefresh = true;
            }
        }
        if (data.propertyFilter != null && !looksLikeSelectorExpression(data.propertyFilter)) {
            String nextPropertyFilter = sanitizeFilter(data.propertyFilter);
            if (!Objects.equals(nextPropertyFilter, propertyFilter)) {
                propertyFilter = nextPropertyFilter;
                shouldRefresh = true;
            }
        }
        if (data.assetKey != null) {
            String key = resolveDescriptorKey(trim(data.assetKey));
            if (key != null && !Objects.equals(key, selectedDescriptorKey)) {
                selectedDescriptorKey = key;
                warningLine = "";
                statusLine = "";
                shouldRefresh = true;
            }
        }
        if (shouldRefresh) {
            refreshUi();
        }
    }

    private void onApplyRequest() {
        if (applyInProgress) {
            warningLine = tr("tamework.ui.configEditor.warning.applyInProgress");
            statusLine = "";
            return;
        }
        plugin.getTelemetryEvents().recordUsage(
                "config_editor_apply_requested",
                configEditorContext("apply_request", "Apply requested from /tw config.")
                        .detail("changedFileCount", pendingDraftFileCount())
                        .build()
        );
        applyConfirmVisible = false;
        String validationError = firstValidationError();
        if (validationError != null) {
            warningLine = validationError;
            statusLine = "";
            return;
        }
        warningLine = "";
        statusLine = "";
        applyConfirmVisible = true;
    }

    private void onApplyConfirm() {
        if (applyInProgress) {
            warningLine = tr("tamework.ui.configEditor.warning.applyInProgress");
            statusLine = "";
            return;
        }
        applyConfirmVisible = false;
        String validationError = firstValidationError();
        if (validationError != null) {
            warningLine = validationError;
            statusLine = "";
            return;
        }

        TwConfigSnapshot snapshotAtSubmit = snapshot;
        TwConfigAssetDescriptor selectedAtSubmit = selectedDescriptor();
        int changedFileCountAtSubmit = pendingDraftFileCount();
        LinkedHashMap<TwConfigAssetDescriptor, JsonObject> drafted = new LinkedHashMap<>();
        for (TwConfigAssetDescriptor descriptor : descriptorByKey.values()) {
            drafted.put(descriptor, TwConfigJsonUtil.copyObject(draftByKey.get(descriptor.descriptorKey())));
        }

        applyInProgress = true;
        statusLine = tr("tamework.ui.configEditor.status.applying");
        warningLine = "";
        refreshUi();

        CompletableFuture
                .supplyAsync(() -> overrideManager.applyDraft(world, snapshotAtSubmit, drafted, selectedAtSubmit))
                .whenComplete((result, throwable) -> world.execute(() -> {
                    applyInProgress = false;
                    if (throwable != null || result == null) {
                        plugin.getLogger().at(Level.WARNING).withCause(throwable).log("TwConfig async apply failed.");
                        plugin.getTelemetryEvents().recordError(
                                "config_editor_apply_failed",
                                throwable,
                                configEditorContext("apply", "Async /tw config apply failed.")
                                        .detail("changedFileCount", changedFileCountAtSubmit)
                                        .detail("changedFileCountBucket", TameworkTelemetryContext.countBucket(changedFileCountAtSubmit))
                                        .detail("failureType", "async")
                                        .detail("result", "failed")
                                        .build()
                        );
                        statusLine = "";
                        warningLine = tr("tamework.ui.configEditor.warning.applyFailed");
                        refreshUi();
                        return;
                    }
                    if (result.isSuccess()) {
                        plugin.getTelemetryEvents().recordUsage(
                                "config_editor_apply_succeeded",
                                configEditorContext("apply", "Applied overrides from /tw config.")
                                        .detail("changedFileCount", changedFileCountAtSubmit)
                                        .detail("result", "success")
                                        .build()
                        );
                        reloadSnapshot(false);
                        statusLine = result.getMessage();
                        warningLine = "";
                        refreshUi();
                        return;
                    }
                    TwConfigOverrideManager.ReloadResult failedReload = result.getReloadResult();
                    plugin.getTelemetryEvents().recordError(
                            "config_editor_apply_failed",
                            null,
                            configEditorContext("apply", result.getMessage())
                                    .detail("changedFileCount", changedFileCountAtSubmit)
                                    .detail("changedFileCountBucket", TameworkTelemetryContext.countBucket(changedFileCountAtSubmit))
                                    .detail("failureType", result.isStale() ? "stale" : "apply_failed")
                                    .detail("result", result.isStale() ? "stale" : "failed")
                                    .detail("failedFamilies", failedReload.getFailedFamilies().isEmpty()
                                            ? "none"
                                            : TameworkTelemetryContext.bounded(
                                                    String.join("+", failedReload.getFailedFamilies()), 120))
                                    .detail("reloadErrorCount", failedReload.getErrors().size())
                                    .detail("failedKeyCount", failedReload.getFailedKeyCount())
                                    .detail("failedPathCount", failedReload.getFailedPathCount())
                                    .detail("rollbackErrorCount", result.getRollbackReloadResult().getErrors().size())
                                    .build()
                    );
                    statusLine = "";
                    warningLine = result.getMessage();
                    refreshUi();
                }));
    }

    private void reloadSnapshot(boolean clearStatus) {
        snapshot = overrideManager.createSnapshot(world);
        descriptorByKey.clear();
        modByKey.clear();
        modByDescriptorKey.clear();
        familyByKey.clear();
        sourceByKey.clear();
        diskByKey.clear();
        draftByKey.clear();

        for (TwConfigFamily family : TwConfigFamily.values()) {
            if (family == TwConfigFamily.OTHER || !family.isKnownType()) {
                continue;
            }
            TwConfigSnapshot.FamilyView view = snapshot.getFamilies().get(family.getId());
            if (view == null) {
                view = new TwConfigSnapshot.FamilyView(
                        family.getId(),
                        family.getDisplayName(),
                        family.isEditableInV1(),
                        family.isKnownType()
                );
            }
            if (view.knownType()) {
                familyByKey.put(view.key(), view);
            }
        }

        for (TwConfigAssetDescriptor descriptor : snapshot.getDescriptors()) {
            if (descriptor == null || !descriptor.knownType() || descriptor.family() == TwConfigFamily.OTHER) {
                continue;
            }
            if (!familyByKey.containsKey(descriptor.familyKey())) {
                continue;
            }
            String descriptorKey = descriptor.descriptorKey();
            descriptorByKey.put(descriptorKey, descriptor);
            modByDescriptorKey.put(descriptorKey, resolveModView(descriptor));
            JsonObject source = overrideManager.readSourceJson(descriptor);
            JsonObject disk = overrideManager.readOverrideJson(world, descriptor);
            sourceByKey.put(descriptorKey, source);
            diskByKey.put(descriptorKey, disk);
            draftByKey.put(descriptorKey, TwConfigJsonUtil.copyObject(disk));
        }

        rebuildModViews();
        // The drafts were just replaced from disk, so text typed into the old drafts and its errors no longer apply.
        inputByDescriptor.clear();
        validationByDescriptor.clear();
        collapsedSectionsByDescriptor.keySet().retainAll(descriptorByKey.keySet());
        ensureSelectedMod();
        ensureSelectedFamily();
        ensureSelectedDescriptor();
        if (clearStatus) {
            statusLine = "";
            warningLine = "";
        }
    }

    private void rebuildModViews() {
        LinkedHashMap<String, ModView> discovered = new LinkedHashMap<>();
        boolean hasLocalOnly = false;
        for (TwConfigAssetDescriptor descriptor : descriptorByKey.values()) {
            if (descriptor.localOnly()) {
                hasLocalOnly = true;
                continue;
            }
            ModView view = modForDescriptor(descriptor);
            discovered.putIfAbsent(view.key(), view);
        }

        ArrayList<ModView> ordered = new ArrayList<>(discovered.values());
        ordered.sort(Comparator.comparing(ModView::label, String.CASE_INSENSITIVE_ORDER));
        modByKey.clear();
        modByKey.put(MOD_ALL_KEY, new ModView(MOD_ALL_KEY, tr("tamework.ui.configEditor.mod.all")));
        for (ModView mod : ordered) {
            modByKey.put(mod.key(), mod);
        }
        if (hasLocalOnly) {
            modByKey.put(MOD_LOCAL_KEY, new ModView(MOD_LOCAL_KEY, tr("tamework.ui.configEditor.mod.local")));
        }
    }

    private void ensureSelectedDescriptor() {
        if (descriptorByKey.isEmpty()
                || selectedFamilyKey == null
                || selectedFamilyKey.isBlank()
                || selectedModKey == null
                || selectedModKey.isBlank()) {
            selectedDescriptorKey = null;
            return;
        }
        if (selectedDescriptorKey != null && descriptorByKey.containsKey(selectedDescriptorKey)) {
            TwConfigAssetDescriptor selected = descriptorByKey.get(selectedDescriptorKey);
            if (selected != null
                    && selected.familyKey().equalsIgnoreCase(selectedFamilyKey)
                    && modMatchesSelection(selected)) {
                return;
            }
        }
        List<TwConfigAssetDescriptor> filtered = filteredDescriptors();
        if (!filtered.isEmpty()) {
            selectedDescriptorKey = filtered.get(0).descriptorKey();
            return;
        }
        selectedDescriptorKey = null;
    }

    private void bindStaticEvents(@Nonnull UIEventBuilder eventBuilder) {
        eventBuilder.addEventBinding(CustomUIEventBindingType.Activating, "#TwConfigRefreshButton", EventData.of(K_ACTION, A_REFRESH), false);
        eventBuilder.addEventBinding(CustomUIEventBindingType.Activating, "#TwConfigApplyButton", EventData.of(K_ACTION, A_APPLY_REQUEST), false);
        eventBuilder.addEventBinding(CustomUIEventBindingType.Activating, "#TwConfigCloseButton", EventData.of(K_ACTION, A_CLOSE), false);
        eventBuilder.addEventBinding(CustomUIEventBindingType.ValueChanged, "#TwConfigModDropdown", EventData.of(K_MOD_KEY, "#TwConfigModDropdown.Value"), false);
        eventBuilder.addEventBinding(CustomUIEventBindingType.ValueChanged, "#TwConfigFamilyDropdown", EventData.of(K_FAMILY_KEY, "#TwConfigFamilyDropdown.Value"), false);
        eventBuilder.addEventBinding(CustomUIEventBindingType.ValueChanged, "#TwConfigAssetFilterInput", EventData.of(K_ASSET_FILTER, "#TwConfigAssetFilterInput.Value"), false);
        eventBuilder.addEventBinding(CustomUIEventBindingType.ValueChanged, "#TwConfigPropertyFilterInput", EventData.of(K_PROPERTY_FILTER, "#TwConfigPropertyFilterInput.Value"), false);
        eventBuilder.addEventBinding(CustomUIEventBindingType.Activating, "#TwConfigConfirmApplyButton", EventData.of(K_ACTION, A_APPLY_CONFIRM), false);
        eventBuilder.addEventBinding(CustomUIEventBindingType.Activating, "#TwConfigCancelApplyButton", EventData.of(K_ACTION, A_APPLY_CANCEL), false);
    }

    private void render(@Nonnull UICommandBuilder commandBuilder, @Nonnull UIEventBuilder eventBuilder) {
        ensureSelectedMod();
        ensureSelectedFamily();
        ensureSelectedDescriptor();
        TwConfigAssetDescriptor selected = selectedDescriptor();
        ModView selectedMod = selectedMod();
        TwConfigSnapshot.FamilyView selectedFamily = selectedFamily();
        String modLabel = selectedMod == null
                ? tr("tamework.ui.configEditor.mod.unknown")
                : selectedMod.label();
        String familyLabel = selectedFamily == null
                ? tr("tamework.ui.configEditor.family.unknown")
                : selectedFamily.label();

        commandBuilder.set("#TwConfigTitle.Text", tr("tamework.ui.configEditor.title", familyLabel));
        commandBuilder.set("#TwConfigModDropdown.Entries", modDropdownEntries());
        commandBuilder.set("#TwConfigModDropdown.Value", selectedModKey == null ? "" : selectedModKey);
        commandBuilder.set("#TwConfigFamilyDropdown.Entries", familyDropdownEntries());
        commandBuilder.set("#TwConfigFamilyDropdown.Value", selectedFamilyKey == null ? "" : selectedFamilyKey);
        commandBuilder.set("#TwConfigAssetFilterInput.Value", assetFilter);
        commandBuilder.set("#TwConfigPropertyFilterInput.Value", propertyFilter);
        List<TwConfigAssetDescriptor> filteredDescriptors = filteredDescriptors();
        commandBuilder.set("#TwConfigAssetCount.Text", tr("tamework.ui.configEditor.assetCount", familyLabel, filteredDescriptors.size()));
        commandBuilder.set("#TwConfigAssetFamilyTitle.Text", tr("tamework.ui.configEditor.assets.title", familyLabel));
        commandBuilder.set("#TwConfigAssetScopeText.Text", tr("tamework.ui.configEditor.assets.scope", modLabel, familyLabel));
        renderAssetList(filteredDescriptors, commandBuilder, eventBuilder);
        renderNotice(commandBuilder);
        commandBuilder.set("#TwConfigWarningLine.Text", "");
        commandBuilder.set("#TwConfigApplyConfirmOverlay.Visible", applyConfirmVisible);
        commandBuilder.set("#TwConfigApplyConfirmCount.Text", tr("tamework.ui.configEditor.pendingDraftCount", pendingDraftFileCount()));

        if (selected == null) {
            commandBuilder.set("#TwConfigSelectedAssetTitle.Text", tr("tamework.ui.configEditor.noAssets"));
            commandBuilder.set("#TwConfigSelectedAssetMeta.Text", "");
            commandBuilder.set("#TwConfigSelectedAssetChain.Text", "");
            commandBuilder.set("#TwConfigSelectedAssetFieldSummary.Text", "");
            commandBuilder.set("#TwConfigOverridePath.Text", "");
            commandBuilder.set("#TwConfigPropertyEmptyState.Visible", true);
            commandBuilder.clear("#TwConfigPropertyRows");
            return;
        }

        commandBuilder.set("#TwConfigSelectedAssetTitle.Text", selected.assetId());
        commandBuilder.set(
                "#TwConfigSelectedAssetMeta.Text",
                tr("tamework.ui.configEditor.selectedAssetMeta", selected.familyDisplayName(), modForDescriptor(selected).label())
        );
        commandBuilder.set("#TwConfigSelectedAssetChain.Text", inheritanceChainText(selected));
        DescriptorLayout layout = layoutFor(selected);
        JsonObject source = TwConfigJsonUtil.copyObject(sourceByKey.get(selected.descriptorKey()));
        JsonObject draft = TwConfigJsonUtil.changedValues(
                draft(selected.descriptorKey()), inheritedJson(selected.descriptorKey(), new HashSet<>()));
        commandBuilder.set(
                "#TwConfigSelectedAssetFieldSummary.Text",
                tr(
                        "tamework.ui.configEditor.fieldSummary",
                        formatFieldCountSummary(
                                localFieldCount(layout, null, draft),
                                thisAssetFieldCount(layout, null, selected, source),
                                fieldCount(layout, null)
                        )
                )
        );
        commandBuilder.set("#TwConfigOverridePath.Text", shortenedPathForUi(overrideManager.resolveOverridePath(world, selected)));
        commandBuilder.set("#TwConfigPropertyEmptyState.Visible", false);
        renderRows(selected, layout, commandBuilder, eventBuilder);
    }

    private void renderRows(@Nonnull TwConfigAssetDescriptor descriptor,
                            @Nonnull DescriptorLayout layout,
                            @Nonnull UICommandBuilder commandBuilder,
                            @Nonnull UIEventBuilder eventBuilder) {
        commandBuilder.clear("#TwConfigPropertyRows");
        String descriptorKey = descriptor.descriptorKey();
        JsonObject effective = effectiveJson(descriptorKey, new HashSet<>());
        JsonObject merged = mergedCurrentJson(descriptorKey);
        JsonObject inherited = inheritedJson(descriptorKey, new HashSet<>());
        JsonObject draft = TwConfigJsonUtil.changedValues(draft(descriptorKey), inherited);
        JsonObject disk = TwConfigJsonUtil.changedValues(disk(descriptorKey), inherited);
        JsonObject source = TwConfigJsonUtil.copyObject(sourceByKey.get(descriptorKey));
        List<RowDef> visibleRows = visibleRows(layout);

        for (int i = 0; i < visibleRows.size(); i++) {
            RowDef row = visibleRows.get(i);
            String root = "#TwConfigPropertyRows[" + i + "]";
            if (row.section != null) {
                SectionDef section = row.section;
                commandBuilder.append("#TwConfigPropertyRows", UI_SECTION_ROW);
                boolean collapsed = collapsedSectionState(descriptorKey).getOrDefault(section.id, true);
                int depthLevel = depthBucket(section.depth);
                String toggleText = section.label;
                String countText = formatFieldCountSummary(
                        localFieldCount(layout, section.id, draft),
                        thisAssetFieldCount(layout, section.id, descriptor, source),
                        fieldCount(layout, section.id)
                );
                boolean hasStagedEdits = sectionHasStagedOverrides(layout, section.id, draft, disk);
                boolean hasAppliedLocal = !hasStagedEdits && sectionHasAppliedOverrides(layout, section.id, disk);
                boolean showBadge = hasStagedEdits || hasAppliedLocal;

                commandBuilder.set(root + " #SectionRowBackground.Background", sectionBackgroundColor(section.depth));
                commandBuilder.set(root + " #SectionGuideDepth1.Visible", depthLevel >= 1);
                commandBuilder.set(root + " #SectionGuideDepth2.Visible", depthLevel >= 2);
                commandBuilder.set(root + " #SectionToggleTopButton.Visible", depthLevel == 0);
                commandBuilder.set(root + " #SectionToggleNestedButton.Visible", depthLevel == 1);
                commandBuilder.set(root + " #SectionToggleDeepButton.Visible", depthLevel >= 2);
                commandBuilder.set(root + " #SectionToggleTopLabel.Text", toggleText);
                commandBuilder.set(root + " #SectionToggleNestedLabel.Text", toggleText);
                commandBuilder.set(root + " #SectionToggleDeepLabel.Text", toggleText);
                String sectionTooltip = tooltipForUi(section.tooltip());
                commandBuilder.set(root + " #SectionToggleTopButton.TooltipText", sectionTooltip);
                commandBuilder.set(root + " #SectionToggleNestedButton.TooltipText", sectionTooltip);
                commandBuilder.set(root + " #SectionToggleDeepButton.TooltipText", sectionTooltip);
                commandBuilder.set(root + " #SectionToggleTopCount.Text", countText);
                commandBuilder.set(root + " #SectionToggleNestedCount.Text", countText);
                commandBuilder.set(root + " #SectionToggleDeepCount.Text", countText);
                commandBuilder.set(root + " #SectionToggleTopDirtyBadge.Visible", false);
                commandBuilder.set(root + " #SectionToggleNestedDirtyBadge.Visible", false);
                commandBuilder.set(root + " #SectionToggleDeepDirtyBadge.Visible", false);
                commandBuilder.set(root + " #SectionToggleTopDirtyBadgeText.Visible", false);
                commandBuilder.set(root + " #SectionToggleNestedDirtyBadgeText.Visible", false);
                commandBuilder.set(root + " #SectionToggleDeepDirtyBadgeText.Visible", false);
                commandBuilder.set(root + " #SectionToggleTopDirtyBadgeCautionIcon.Visible", hasStagedEdits);
                commandBuilder.set(root + " #SectionToggleNestedDirtyBadgeCautionIcon.Visible", hasStagedEdits);
                commandBuilder.set(root + " #SectionToggleDeepDirtyBadgeCautionIcon.Visible", hasStagedEdits);
                commandBuilder.set(root + " #SectionToggleTopDirtyBadgeCheckIcon.Visible", hasAppliedLocal);
                commandBuilder.set(root + " #SectionToggleNestedDirtyBadgeCheckIcon.Visible", hasAppliedLocal);
                commandBuilder.set(root + " #SectionToggleDeepDirtyBadgeCheckIcon.Visible", hasAppliedLocal);
                commandBuilder.set(root + " #SectionToggleTopRightBadge.Visible", showBadge);
                commandBuilder.set(root + " #SectionToggleNestedRightBadge.Visible", showBadge);
                commandBuilder.set(root + " #SectionToggleDeepRightBadge.Visible", showBadge);
                commandBuilder.set(root + " #SectionToggleTopRightBadgeCautionIcon.Visible", hasStagedEdits);
                commandBuilder.set(root + " #SectionToggleNestedRightBadgeCautionIcon.Visible", hasStagedEdits);
                commandBuilder.set(root + " #SectionToggleDeepRightBadgeCautionIcon.Visible", hasStagedEdits);
                commandBuilder.set(root + " #SectionToggleTopRightBadgeCheckIcon.Visible", hasAppliedLocal);
                commandBuilder.set(root + " #SectionToggleNestedRightBadgeCheckIcon.Visible", hasAppliedLocal);
                commandBuilder.set(root + " #SectionToggleDeepRightBadgeCheckIcon.Visible", hasAppliedLocal);
                commandBuilder.set(root + " #SectionToggleTopExpandedIcon.Visible", !collapsed);
                commandBuilder.set(root + " #SectionToggleTopCollapsedIcon.Visible", collapsed);
                commandBuilder.set(root + " #SectionToggleNestedExpandedIcon.Visible", !collapsed);
                commandBuilder.set(root + " #SectionToggleNestedCollapsedIcon.Visible", collapsed);
                commandBuilder.set(root + " #SectionToggleDeepExpandedIcon.Visible", !collapsed);
                commandBuilder.set(root + " #SectionToggleDeepCollapsedIcon.Visible", collapsed);

                eventBuilder.addEventBinding(
                        CustomUIEventBindingType.Activating,
                        root + " #SectionToggleTopButton",
                        EventData.of(K_ACTION, A_TOGGLE_SECTION).append(K_PATH, section.id),
                        false
                );
                eventBuilder.addEventBinding(
                        CustomUIEventBindingType.Activating,
                        root + " #SectionToggleNestedButton",
                        EventData.of(K_ACTION, A_TOGGLE_SECTION).append(K_PATH, section.id),
                        false
                );
                eventBuilder.addEventBinding(
                        CustomUIEventBindingType.Activating,
                        root + " #SectionToggleDeepButton",
                        EventData.of(K_ACTION, A_TOGGLE_SECTION).append(K_PATH, section.id),
                        false
                );
                continue;
            }

            FieldDef field = row.field;
            commandBuilder.append("#TwConfigPropertyRows", UI_FIELD_ROW);
            boolean overridden = TwConfigJsonUtil.hasPath(draft, field.path);
            JsonElement draftValue = TwConfigJsonUtil.getPath(draft, field.path);
            JsonElement diskValue = TwConfigJsonUtil.getPath(disk, field.path);
            boolean fieldHasStagedEdits = !jsonElementsEqual(draftValue, diskValue);
            boolean fieldHasAppliedLocal = !fieldHasStagedEdits && TwConfigJsonUtil.hasPath(disk, field.path);
            boolean fieldShowBadge = fieldHasStagedEdits || fieldHasAppliedLocal;
            JsonElement value = fieldValue(field, draft, effective, merged, descriptor);
            String textValue = fieldDisplayValue(field, value, descriptorKey);
            boolean hasBufferedInput = inputs(descriptorKey).containsKey(field.path);
            SourceBadge sourceBadge = sourceBadgeForField(field, descriptor, draft, source);
            TwConfigEditorFieldPolicy.EditorFieldSpec fieldSpec = layout.specByPath.get(field.path);
            String fieldTooltip = fieldSpec == null ? "" : tooltipForUi(fieldSpec.tooltip());
            boolean hasFieldTooltip = !fieldTooltip.isBlank();
            String host = root + " #FieldValueHost";
            int fieldDepthLevel = depthBucket(field.depth);
            String fieldLabel = labelForPath(field.path);

            commandBuilder.set(root + " #FieldRowBackground.Background", fieldBackgroundColor(field.depth));
            commandBuilder.set(root + " #FieldGuideDepth1.Visible", fieldDepthLevel >= 1);
            commandBuilder.set(root + " #FieldGuideDepth2.Visible", fieldDepthLevel >= 2);
            commandBuilder.set(root + " #FieldNameTop.Visible", fieldDepthLevel == 0);
            commandBuilder.set(root + " #FieldNameNested.Visible", fieldDepthLevel == 1);
            commandBuilder.set(root + " #FieldNameDeep.Visible", fieldDepthLevel >= 2);
            commandBuilder.set(root + " #FieldNameTop.Text", fieldLabel);
            commandBuilder.set(root + " #FieldNameNested.Text", fieldLabel);
            commandBuilder.set(root + " #FieldNameDeep.Text", fieldLabel);
            commandBuilder.set(root + " #FieldTooltipButton.Visible", hasFieldTooltip);
            if (hasFieldTooltip) {
                commandBuilder.set(root + " #FieldTooltipButton.TooltipText", fieldTooltip);
            } else {
                commandBuilder.set(root + " #FieldTooltipButton.TooltipText", "");
            }
            commandBuilder.set(root + " #FieldSourceChip.Text", sourceBadge.label());
            commandBuilder.set(root + " #FieldSourceChip.TooltipText", tooltipForUi(sourceBadge.tooltip()));
            commandBuilder.set(root + " #FieldSourceChip.Visible", true);
            commandBuilder.set(root + " #FieldStateBadge.Visible", fieldShowBadge);
            commandBuilder.set(root + " #FieldStateBadgeCautionIcon.Visible", fieldHasStagedEdits);
            commandBuilder.set(root + " #FieldStateBadgeCheckIcon.Visible", fieldHasAppliedLocal);
            commandBuilder.set(root + " #FieldResetButton.Visible", overridden);
            commandBuilder.set(host + " #FieldCheckBox.Visible", field.kind == FieldKind.BOOLEAN && !field.handoffOnly);
            commandBuilder.set(host + " #FieldTextInput.Visible", (field.kind == FieldKind.STRING || field.kind == FieldKind.INTEGER || field.kind == FieldKind.DOUBLE || field.kind == FieldKind.STRING_LIST) && !field.handoffOnly);
            commandBuilder.set(host + " #FieldDropdown.Visible", field.kind == FieldKind.OPTION && !field.handoffOnly);
            commandBuilder.set(host + " #FieldHandoff.Visible", field.handoffOnly || field.kind == FieldKind.HANDOFF);

            if (field.kind == FieldKind.BOOLEAN && !field.handoffOnly) {
                commandBuilder.set(host + " #FieldCheckBox.Value", parseBooleanSafe(textValue));
                eventBuilder.addEventBinding(
                        CustomUIEventBindingType.ValueChanged,
                        host + " #FieldCheckBox",
                        EventData.of(K_ACTION, A_SET_VALUE).append(K_PATH, field.path).append(K_FIELD_BOOL, root + " #FieldCheckBox.Value"),
                        false
                );
            } else if ((field.kind == FieldKind.STRING || field.kind == FieldKind.INTEGER || field.kind == FieldKind.DOUBLE || field.kind == FieldKind.STRING_LIST) && !field.handoffOnly) {
                String inputValue = (overridden || hasBufferedInput) ? textValue : "";
                String placeholder = overridden ? tr("tamework.ui.configEditor.valuePlaceholder") : inheritedPlaceholderText(textValue);
                commandBuilder.set(host + " #FieldTextInput.Value", inputValue);
                commandBuilder.set(host + " #FieldTextInput.PlaceholderText", placeholder);
                eventBuilder.addEventBinding(
                        CustomUIEventBindingType.ValueChanged,
                        host + " #FieldTextInput",
                        EventData.of(K_ACTION, A_SET_VALUE).append(K_PATH, field.path).append(K_FIELD_VALUE, root + " #FieldTextInput.Value"),
                        false
                );
                eventBuilder.addEventBinding(
                        CustomUIEventBindingType.Validating,
                        host + " #FieldTextInput",
                        EventData.of(K_ACTION, A_SET_VALUE).append(K_PATH, field.path).append(K_FIELD_VALUE, root + " #FieldTextInput.Value"),
                        false
                );
            } else if (field.kind == FieldKind.OPTION && !field.handoffOnly) {
                List<String> options = optionsFor(layout, field, descriptor);
                commandBuilder.set(host + " #FieldDropdown.Entries", toDropdownEntries(options));
                commandBuilder.set(host + " #FieldDropdown.Value", normalizeOptionValue(textValue, options));
                eventBuilder.addEventBinding(
                        CustomUIEventBindingType.ValueChanged,
                        host + " #FieldDropdown",
                        EventData.of(K_ACTION, A_SET_VALUE).append(K_PATH, field.path).append(K_FIELD_VALUE, root + " #FieldDropdown.Value"),
                        false
                );
            } else {
                commandBuilder.set(host + " #FieldHandoff.Text", tr("tamework.ui.configEditor.field.fileOnly"));
            }

            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    root + " #FieldResetButton",
                    EventData.of(K_ACTION, A_RESET).append(K_PATH, field.path),
                    false
            );
        }
    }

    private void renderAssetList(@Nonnull List<TwConfigAssetDescriptor> descriptors,
                                 @Nonnull UICommandBuilder commandBuilder,
                                 @Nonnull UIEventBuilder eventBuilder) {
        commandBuilder.clear("#TwConfigAssetListRows");
        commandBuilder.set("#TwConfigAssetListEmpty.Visible", descriptors.isEmpty());
        if (descriptors.isEmpty()) {
            return;
        }
        for (int i = 0; i < descriptors.size(); i++) {
            TwConfigAssetDescriptor descriptor = descriptors.get(i);
            String root = "#TwConfigAssetListRows[" + i + "]";
            boolean selected = descriptor.descriptorKey().equalsIgnoreCase(trim(selectedDescriptorKey));
            String label = assetDisplayLabel(descriptor);

            commandBuilder.append("#TwConfigAssetListRows", UI_ASSET_ROW);
            commandBuilder.set(root + " #AssetRowSelectedBar.Visible", selected);
            commandBuilder.set(root + " #AssetRowLabel.Text", label);

            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    root + " #AssetRowButton",
                    EventData.of(K_ACTION, A_SELECT_ASSET).append(K_PATH, descriptor.descriptorKey()),
                    false
            );
        }
    }

    private void ensureSelectedMod() {
        if (selectedModKey != null && modByKey.containsKey(selectedModKey)) {
            return;
        }
        selectedModKey = firstModKey();
    }

    @Nullable
    private ModView selectedMod() {
        if (selectedModKey == null || selectedModKey.isBlank()) {
            return null;
        }
        return modByKey.get(selectedModKey);
    }

    @Nullable
    private String firstModKey() {
        if (modByKey.isEmpty()) {
            return null;
        }
        return modByKey.keySet().iterator().next();
    }

    @Nonnull
    private List<DropdownEntryInfo> modDropdownEntries() {
        if (modByKey.isEmpty()) {
            return List.of();
        }
        ArrayList<DropdownEntryInfo> entries = new ArrayList<>(modByKey.size());
        for (ModView mod : modByKey.values()) {
            entries.add(new DropdownEntryInfo(LocalizableString.fromString(mod.label()), mod.key()));
        }
        return List.copyOf(entries);
    }

    @Nullable
    private String resolveModKey(@Nullable String selectedValue) {
        String raw = trim(selectedValue);
        if (raw.isBlank() || looksLikeSelectorExpression(raw)) {
            return null;
        }
        ModView direct = modByKey.get(raw);
        if (direct != null) {
            return direct.key();
        }
        for (ModView mod : modByKey.values()) {
            if (mod.key().equalsIgnoreCase(raw) || mod.label().equalsIgnoreCase(raw)) {
                return mod.key();
            }
        }
        return null;
    }

    @Nonnull
    private ModView modForDescriptor(@Nonnull TwConfigAssetDescriptor descriptor) {
        String descriptorKey = descriptor.descriptorKey();
        ModView existing = modByDescriptorKey.get(descriptorKey);
        if (existing != null) {
            return existing;
        }
        ModView resolved = resolveModView(descriptor);
        modByDescriptorKey.put(descriptorKey, resolved);
        return resolved;
    }

    @Nonnull
    private ModView resolveModView(@Nonnull TwConfigAssetDescriptor descriptor) {
        if (descriptor.localOnly()) {
            return new ModView(MOD_LOCAL_KEY, tr("tamework.ui.configEditor.mod.local"));
        }
        String fromPath = modLabelFromSourcePath(descriptor.sourcePath());
        if (fromPath != null && !fromPath.isBlank()) {
            return new ModView("mod-path::" + fromPath.toLowerCase(Locale.ROOT), fromPath);
        }
        String packKey = trim(descriptor.sourcePackKey());
        if (packKey.isBlank()) {
            packKey = "<unknown-pack>";
        }
        return new ModView(packKey, modLabelForPackKey(packKey));
    }

    @Nullable
    private static String modLabelFromSourcePath(@Nullable Path sourcePath) {
        if (sourcePath == null || sourcePath.getNameCount() < 2) {
            return null;
        }
        for (int i = 0; i < sourcePath.getNameCount() - 1; i++) {
            String segment = sourcePath.getName(i).toString();
            if (!"mods".equalsIgnoreCase(segment)) {
                continue;
            }
            String modName = trim(sourcePath.getName(i + 1).toString());
            if (!modName.isBlank()) {
                return modName;
            }
            break;
        }
        return null;
    }

    @Nonnull
    private LinkedHashMap<String, TwConfigSnapshot.FamilyView> visibleFamilyByKey() {
        LinkedHashMap<String, TwConfigSnapshot.FamilyView> visible = new LinkedHashMap<>();
        if (familyByKey.isEmpty()) {
            return visible;
        }
        String selected = trim(selectedModKey);
        if (MOD_LOCAL_KEY.equalsIgnoreCase(selected)) {
            visible.putAll(familyByKey);
            return visible;
        }
        LinkedHashSet<String> availableFamilyKeys = new LinkedHashSet<>();
        for (TwConfigAssetDescriptor descriptor : descriptorByKey.values()) {
            if (!modMatchesSelection(descriptor)) {
                continue;
            }
            availableFamilyKeys.add(descriptor.familyKey().toLowerCase(Locale.ROOT));
        }
        for (Map.Entry<String, TwConfigSnapshot.FamilyView> entry : familyByKey.entrySet()) {
            if (availableFamilyKeys.contains(entry.getKey().toLowerCase(Locale.ROOT))) {
                visible.put(entry.getKey(), entry.getValue());
            }
        }
        return visible;
    }

    private void ensureSelectedFamily() {
        LinkedHashMap<String, TwConfigSnapshot.FamilyView> visible = visibleFamilyByKey();
        if (selectedFamilyKey != null && visible.containsKey(selectedFamilyKey)) {
            return;
        }
        selectedFamilyKey = visible.isEmpty() ? null : visible.keySet().iterator().next();
    }

    @Nullable
    private TwConfigSnapshot.FamilyView selectedFamily() {
        if (selectedFamilyKey == null || selectedFamilyKey.isBlank()) {
            return null;
        }
        return visibleFamilyByKey().get(selectedFamilyKey);
    }

    @Nullable
    private String firstFamilyKey() {
        LinkedHashMap<String, TwConfigSnapshot.FamilyView> visible = visibleFamilyByKey();
        if (visible.isEmpty()) {
            return null;
        }
        return visible.keySet().iterator().next();
    }

    @Nonnull
    private List<DropdownEntryInfo> familyDropdownEntries() {
        LinkedHashMap<String, TwConfigSnapshot.FamilyView> visible = visibleFamilyByKey();
        if (visible.isEmpty()) {
            return List.of();
        }
        ArrayList<DropdownEntryInfo> entries = new ArrayList<>(visible.size());
        for (TwConfigSnapshot.FamilyView family : visible.values()) {
            entries.add(new DropdownEntryInfo(LocalizableString.fromString(family.label()), family.key()));
        }
        return List.copyOf(entries);
    }

    @Nullable
    private String resolveFamilyKey(@Nullable String selectedValue) {
        String raw = trim(selectedValue);
        if (raw.isBlank() || looksLikeSelectorExpression(raw)) {
            return null;
        }
        LinkedHashMap<String, TwConfigSnapshot.FamilyView> visible = visibleFamilyByKey();
        TwConfigSnapshot.FamilyView direct = visible.get(raw);
        if (direct != null) {
            return direct.key();
        }
        for (TwConfigSnapshot.FamilyView family : visible.values()) {
            if (family.key().equalsIgnoreCase(raw) || family.label().equalsIgnoreCase(raw)) {
                return family.key();
            }
        }
        return null;
    }

    @Nullable
    private FieldDef fieldForSelectedPath(@Nullable String path) {
        TwConfigAssetDescriptor descriptor = selectedDescriptor();
        if (descriptor == null) {
            return null;
        }
        return layoutFor(descriptor).fieldByPath.get(trim(path));
    }

    @Nonnull
    private DescriptorLayout layoutFor(@Nonnull TwConfigAssetDescriptor descriptor) {
        JsonObject effective = effectiveJson(descriptor.descriptorKey(), new HashSet<>());
        List<TwConfigEditorFieldPolicy.EditorFieldSpec> schemaSpecs = TwConfigSchemaAdapter.fieldsFor(descriptor);
        List<TwConfigEditorFieldPolicy.EditorFieldSpec> specs =
                TwConfigEditorFieldPolicy.fieldsFor(descriptor, snapshot, effective);

        LinkedHashMap<String, SectionDef> sections = new LinkedHashMap<>();
        LinkedHashMap<String, FieldDef> fields = new LinkedHashMap<>();
        LinkedHashMap<String, TwConfigEditorFieldPolicy.EditorFieldSpec> specByPath = new LinkedHashMap<>();
        LinkedHashMap<String, String> tooltipByPath = new LinkedHashMap<>();
        LinkedHashSet<String> knownTopLevelKeys = new LinkedHashSet<>();
        HashMap<String, List<RowDef>> rowsBySection = new HashMap<>();

        for (TwConfigEditorFieldPolicy.EditorFieldSpec spec : schemaSpecs) {
            if (spec == null || spec.path() == null) {
                continue;
            }
            String tooltip = trim(spec.tooltip());
            if (tooltip.isBlank()) {
                continue;
            }
            tooltipByPath.putIfAbsent(spec.path().toLowerCase(Locale.ROOT), tooltip);
        }

        for (TwConfigEditorFieldPolicy.EditorFieldSpec spec : specs) {
            if (spec == null || spec.path() == null) {
                continue;
            }
            String tooltip = trim(spec.tooltip());
            if (tooltip.isBlank()) {
                continue;
            }
            tooltipByPath.put(spec.path().toLowerCase(Locale.ROOT), tooltip);
        }

        for (TwConfigEditorFieldPolicy.EditorFieldSpec spec : specs) {
            if (spec == null || spec.path() == null || spec.path().isBlank()) {
                continue;
            }
            String path = spec.path().trim();
            // A list entry is a section of its own: "Interactions[0].Type" becomes Interactions, [0], Type.
            String[] segments = path.replace("[", ".[").split("\\.");
            String sectionId = null;
            if (segments.length > 1) {
                StringBuilder prefix = new StringBuilder();
                String parentSectionId = null;
                for (int i = 0; i < segments.length - 1; i++) {
                    String segment = trim(segments[i]);
                    if (segment.isBlank()) {
                        continue;
                    }
                    boolean listEntry = segment.startsWith("[");
                    if (prefix.length() > 0 && !listEntry) {
                        prefix.append('.');
                    }
                    prefix.append(segment);
                    String id = prefix.toString().toLowerCase(Locale.ROOT);
                    if (!sections.containsKey(id)) {
                        SectionDef section = new SectionDef(
                                id,
                                listEntry ? listEntryLabel(effective, prefix.toString()) : humanize(segment),
                                i,
                                parentSectionId,
                                tooltipByPath.getOrDefault(id, "")
                        );
                        sections.put(id, section);
                        rowsBySection.computeIfAbsent(parentSectionId, key -> new ArrayList<>())
                                .add(RowDef.section(section));
                    }
                    parentSectionId = id;
                }
                sectionId = parentSectionId;
            }

            FieldKind fieldKind = mapFieldKind(spec);
            int depth = segments.length > 1 ? Math.max(spec.depth(), segments.length - 1) : Math.max(0, spec.depth());
            FieldDef field = new FieldDef(
                    path,
                    fieldKind,
                    sectionId,
                    depth,
                    spec.handoffOnly() || !spec.isEditableValue(),
                    spec.options()
            );
            fields.put(path, field);
            specByPath.put(path, spec);
            rowsBySection.computeIfAbsent(sectionId, key -> new ArrayList<>()).add(RowDef.field(field));
            knownTopLevelKeys.add(segments[0]);
        }

        LinkedHashMap<String, Boolean> collapseState = collapsedSectionState(descriptor.descriptorKey());
        for (SectionDef section : sections.values()) {
            collapseState.putIfAbsent(section.id, true);
        }

        ArrayList<RowDef> rows = new ArrayList<>();
        appendSectionRows(null, rowsBySection, rows);
        return new DescriptorLayout(
                List.copyOf(rows),
                Collections.unmodifiableMap(fields),
                Collections.unmodifiableMap(sections),
                Collections.unmodifiableSet(knownTopLevelKeys),
                Collections.unmodifiableMap(specByPath)
        );
    }

    /** Fields of one section can arrive in any order, so rows are grouped here before they are drawn. */
    private static void appendSectionRows(@Nullable String sectionId,
                                          @Nonnull Map<String, List<RowDef>> rowsBySection,
                                          @Nonnull List<RowDef> out) {
        for (RowDef row : rowsBySection.getOrDefault(sectionId, List.of())) {
            out.add(row);
            if (row.section != null) {
                appendSectionRows(row.section.id, rowsBySection, out);
            }
        }
    }

    /** Names a list entry by its position and first text value, such as "3. Harvest". */
    @Nonnull
    private static String listEntryLabel(@Nonnull JsonObject effective, @Nonnull String entryPath) {
        String position = String.valueOf(Integer.parseInt(
                entryPath.substring(entryPath.lastIndexOf('[') + 1, entryPath.length() - 1)) + 1);
        JsonElement entry = TwConfigJsonUtil.getPath(effective, entryPath);
        if (entry != null && entry.isJsonObject()) {
            for (Map.Entry<String, JsonElement> value : entry.getAsJsonObject().entrySet()) {
                if (value.getValue().isJsonPrimitive() && value.getValue().getAsJsonPrimitive().isString()) {
                    return position + ". " + value.getValue().getAsString();
                }
            }
        }
        return position + ".";
    }

    @Nonnull
    private static FieldKind mapFieldKind(@Nonnull TwConfigEditorFieldPolicy.EditorFieldSpec spec) {
        return switch (spec.type()) {
            case BOOLEAN -> FieldKind.BOOLEAN;
            case INTEGER -> FieldKind.INTEGER;
            case DOUBLE -> FieldKind.DOUBLE;
            case OPTION -> FieldKind.OPTION;
            case STRING_LIST -> FieldKind.STRING_LIST;
            case HANDOFF -> FieldKind.HANDOFF;
            case STRING -> FieldKind.STRING;
        };
    }

    @Nonnull
    private LinkedHashMap<String, Boolean> collapsedSectionState(@Nonnull String descriptorKey) {
        return collapsedSectionsByDescriptor.computeIfAbsent(descriptorKey, key -> new LinkedHashMap<>());
    }

    @Nonnull
    private List<RowDef> visibleRows(@Nonnull DescriptorLayout layout) {
        String search = trim(propertyFilter).toLowerCase(Locale.ROOT);
        boolean hasSearch = !search.isBlank();
        ArrayList<RowDef> out = new ArrayList<>();
        String descriptorKey = selectedDescriptorKey;
        Map<String, Boolean> collapsed = descriptorKey == null
                ? Collections.emptyMap()
                : collapsedSectionState(descriptorKey);
        for (RowDef row : layout.rows) {
            if (row.section != null) {
                SectionDef section = row.section;
                if (!hasSearch && isAnyAncestorCollapsed(layout, collapsed, section.parentId)) {
                    continue;
                }
                if (!hasSearch || section.label.toLowerCase(Locale.ROOT).contains(search) || sectionMatches(layout, search, section.id)) {
                    out.add(row);
                }
                continue;
            }
            FieldDef field = row.field;
            if (hasSearch && !matchesSearch(layout, field, search)) {
                continue;
            }
            if (!hasSearch && isFieldCollapsed(layout, collapsed, field)) {
                continue;
            }
            out.add(row);
        }
        return out;
    }

    private boolean sectionMatches(@Nonnull DescriptorLayout layout,
                                   @Nonnull String search,
                                   @Nonnull String sectionId) {
        for (FieldDef field : layout.fieldByPath.values()) {
            if (field.sectionId == null) {
                continue;
            }
            if (!isSectionOrAncestor(layout, field.sectionId, sectionId)) {
                continue;
            }
            if (matchesSearch(layout, field, search)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesSearch(@Nonnull DescriptorLayout layout,
                                  @Nonnull FieldDef field,
                                  @Nonnull String search) {
        if (search.isBlank()) {
            return true;
        }
        String label = labelForPath(field.path).toLowerCase(Locale.ROOT);
        if (label.contains(search) || field.path.toLowerCase(Locale.ROOT).contains(search)) {
            return true;
        }
        SectionDef section = field.sectionId == null ? null : layout.sectionById.get(field.sectionId);
        while (section != null) {
            if (section.label.toLowerCase(Locale.ROOT).contains(search)) {
                return true;
            }
            section = section.parentId == null ? null : layout.sectionById.get(section.parentId);
        }
        return false;
    }

    private boolean isSectionOrAncestor(@Nonnull DescriptorLayout layout,
                                        @Nonnull String sectionId,
                                        @Nonnull String targetSectionId) {
        String current = sectionId;
        while (current != null) {
            if (current.equalsIgnoreCase(targetSectionId)) {
                return true;
            }
            SectionDef section = layout.sectionById.get(current);
            current = section == null ? null : section.parentId;
        }
        return false;
    }

    private boolean isFieldCollapsed(@Nonnull DescriptorLayout layout,
                                     @Nonnull Map<String, Boolean> collapsed,
                                     @Nonnull FieldDef field) {
        String current = field.sectionId;
        while (current != null) {
            if (collapsed.getOrDefault(current, true)) {
                return true;
            }
            SectionDef section = layout.sectionById.get(current);
            current = section == null ? null : section.parentId;
        }
        return false;
    }

    private boolean isAnyAncestorCollapsed(@Nonnull DescriptorLayout layout,
                                           @Nonnull Map<String, Boolean> collapsed,
                                           @Nullable String sectionId) {
        String current = sectionId;
        while (current != null) {
            if (collapsed.getOrDefault(current, true)) {
                return true;
            }
            SectionDef section = layout.sectionById.get(current);
            current = section == null ? null : section.parentId;
        }
        return false;
    }

    private void toggleSection(@Nullable String sectionId) {
        String key = trim(sectionId);
        TwConfigAssetDescriptor descriptor = selectedDescriptor();
        if (descriptor == null) {
            return;
        }
        DescriptorLayout layout = layoutFor(descriptor);
        if (!layout.sectionById.containsKey(key)) {
            return;
        }
        Map<String, Boolean> collapsed = collapsedSectionState(descriptor.descriptorKey());
        collapsed.put(key, !collapsed.getOrDefault(key, true));
    }

    private void resetField(@Nullable String path) {
        TwConfigAssetDescriptor descriptor = selectedDescriptor();
        if (descriptor == null) {
            return;
        }
        DescriptorLayout layout = layoutFor(descriptor);
        FieldDef field = layout.fieldByPath.get(trim(path));
        if (field == null) {
            return;
        }
        String key = descriptor.descriptorKey();
        TwConfigJsonUtil.resetOverrideValue(draft(key), inheritedJson(key, new HashSet<>()), field.path);
        clearFieldInputState(key, field.path);
        statusLine = tr("tamework.ui.configEditor.status.resetToInherited", labelForPath(field.path));
        warningLine = "";
    }

    private void stageValue(@Nullable String path, @Nullable String rawValue) {
        TwConfigAssetDescriptor descriptor = selectedDescriptor();
        if (descriptor == null) {
            return;
        }
        DescriptorLayout layout = layoutFor(descriptor);
        FieldDef field = layout.fieldByPath.get(trim(path));
        if (field == null || field.handoffOnly) {
            return;
        }
        if (looksLikeSelectorExpression(rawValue)) {
            return;
        }
        String key = descriptor.descriptorKey();
        LinkedHashMap<String, String> input = inputs(key);
        LinkedHashMap<String, String> errors = errors(key);
        String raw = rawValue == null ? "" : rawValue;
        input.put(field.path, raw);
        try {
            JsonElement parsed = parseInput(field, raw, optionsFor(layout, field, descriptor));
            if (parsed == null) {
                TwConfigJsonUtil.resetOverrideValue(draft(key), inheritedJson(key, new HashSet<>()), field.path);
                errors.remove(field.path);
                input.remove(field.path);
                statusLine = tr("tamework.ui.configEditor.status.setToInherited", labelForPath(field.path));
                warningLine = "";
                return;
            }
            TwConfigJsonUtil.setOverrideValue(
                    draft(key), inheritedJson(key, new HashSet<>()), field.path, parsed);
            errors.remove(field.path);
            if (field.kind != FieldKind.STRING) {
                input.remove(field.path);
            }
            statusLine = tr("tamework.ui.configEditor.status.staged", labelForPath(field.path));
            warningLine = "";
        } catch (IllegalArgumentException ex) {
            // Apply checks every edited asset, so the message must say which one holds the bad value.
            errors.put(field.path, tr(
                    "tamework.ui.configEditor.validation.inAsset", descriptor.assetId(), ex.getMessage()));
            warningLine = "";
            statusLine = "";
        }
    }

    private static boolean shouldRefreshAfterSetValue(@Nullable FieldDef field) {
        if (field == null) {
            return true;
        }
        return field.kind == FieldKind.BOOLEAN || field.kind == FieldKind.OPTION;
    }

    @Nullable
    private JsonElement parseInput(@Nonnull FieldDef field, @Nonnull String raw, @Nonnull List<String> options) {
        String trimmed = raw.trim();
        return switch (field.kind) {
            case STRING -> new JsonPrimitive(raw);
            case STRING_LIST -> {
                JsonArray values = new JsonArray();
                if (!trimmed.isBlank()) {
                    String[] tokens = raw.split("[,\\n\\r]");
                    for (String token : tokens) {
                        String item = trim(token);
                        if (!item.isBlank()) {
                            values.add(item);
                        }
                    }
                }
                yield values;
            }
            case BOOLEAN -> {
                try {
                    yield new JsonPrimitive(parseBooleanStrict(trimmed));
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException(tr(
                            "tamework.ui.configEditor.validation.booleanTrueFalse", labelForPath(field.path)));
                }
            }
            case INTEGER -> {
                if (trimmed.isBlank()) {
                    yield null;
                }
                try {
                    yield new JsonPrimitive(Integer.parseInt(trimmed));
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException(tr("tamework.ui.configEditor.validation.mustBeInteger", labelForPath(field.path)));
                }
            }
            case DOUBLE -> {
                if (trimmed.isBlank()) {
                    yield null;
                }
                try {
                    double parsed = Double.parseDouble(trimmed);
                    if (!Double.isFinite(parsed)) {
                        throw new NumberFormatException("non-finite");
                    }
                    yield new JsonPrimitive(parsed);
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException(tr("tamework.ui.configEditor.validation.mustBeNumber", labelForPath(field.path)));
                }
            }
            case OPTION -> {
                if ("Parent".equalsIgnoreCase(field.path)
                        && (trimmed.isBlank() || PARENT_NONE_VALUE.equalsIgnoreCase(trimmed))) {
                    yield null;
                }
                if (trimmed.isBlank()) {
                    throw new IllegalArgumentException(tr("tamework.ui.configEditor.validation.mustBeSelected", labelForPath(field.path)));
                }
                yield new JsonPrimitive(normalizeOptionValue(trimmed, options));
            }
            case HANDOFF -> null;
        };
    }

    @Nullable
    private JsonElement fieldValue(@Nonnull FieldDef field,
                                   @Nonnull JsonObject draft,
                                   @Nonnull JsonObject effective,
                                   @Nonnull JsonObject merged,
                                   @Nonnull TwConfigAssetDescriptor descriptor) {
        JsonElement local = TwConfigJsonUtil.getPath(draft, field.path);
        if (local != null) {
            return local;
        }
        if ("Parent".equalsIgnoreCase(field.path)) {
            JsonElement mergedParent = TwConfigJsonUtil.getPath(merged, "Parent");
            if (mergedParent != null) {
                return mergedParent;
            }
            if (descriptor.parentAssetId() != null && !descriptor.parentAssetId().isBlank()) {
                return new JsonPrimitive(descriptor.parentAssetId());
            }
            return null;
        }
        JsonElement inherited = TwConfigJsonUtil.getPath(effective, field.path);
        if (inherited != null) {
            return inherited;
        }
        JsonElement mergedValue = TwConfigJsonUtil.getPath(merged, field.path);
        if (mergedValue != null) {
            return mergedValue;
        }
        return null;
    }

    @Nonnull
    private String fieldDisplayValue(@Nonnull FieldDef field, @Nullable JsonElement value, @Nonnull String descriptorKey) {
        String buffered = inputs(descriptorKey).get(field.path);
        if (buffered != null) {
            return buffered;
        }
        if (value == null || value.isJsonNull()) {
            return "";
        }
        if (field.kind == FieldKind.STRING_LIST && value.isJsonArray()) {
            ArrayList<String> items = new ArrayList<>();
            value.getAsJsonArray().forEach(element -> {
                if (element != null && element.isJsonPrimitive()) {
                    JsonPrimitive primitive = element.getAsJsonPrimitive();
                    if (primitive.isString()) {
                        String item = primitive.getAsString();
                        if (item != null && !item.isBlank()) {
                            items.add(item);
                        }
                    }
                }
            });
            return String.join(", ", items);
        }
        if (!value.isJsonPrimitive()) {
            return value.toString();
        }
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        if (primitive.isBoolean()) {
            return primitive.getAsBoolean() ? "true" : "false";
        }
        if (primitive.isNumber()) {
            return field.kind == FieldKind.INTEGER
                    ? String.valueOf(primitive.getAsInt())
                    : String.valueOf(primitive.getAsDouble());
        }
        return primitive.getAsString();
    }

    @Nonnull
    private List<String> optionsFor(@Nonnull DescriptorLayout layout,
                                    @Nonnull FieldDef field,
                                    @Nonnull TwConfigAssetDescriptor descriptor) {
        TwConfigEditorFieldPolicy.EditorFieldSpec spec = layout.specByPath.get(field.path);
        if (spec == null) {
            return field.options;
        }
        List<String> resolved = TwConfigEditorFieldPolicy.optionsFor(spec, descriptor, snapshot);
        if (resolved == null || resolved.isEmpty()) {
            return field.options;
        }
        if (spec.parentSelector()) {
            ArrayList<String> options = new ArrayList<>(resolved.size() + 1);
            options.add(PARENT_NONE_VALUE);
            options.addAll(resolved);
            return List.copyOf(options);
        }
        return resolved;
    }

    @Nullable
    private String resolveDescriptorKey(@Nullable String selectedValue) {
        String raw = trim(selectedValue);
        if (raw.isBlank() || looksLikeSelectorExpression(raw)) {
            return null;
        }
        TwConfigAssetDescriptor direct = descriptorByKey.get(raw);
        if (direct != null
                && direct.familyKey().equalsIgnoreCase(selectedFamilyKey == null ? "" : selectedFamilyKey)
                && modMatchesSelection(direct)) {
            return direct.descriptorKey();
        }
        List<TwConfigAssetDescriptor> familyDescriptors = descriptorsForSelectedFamily();
        for (TwConfigAssetDescriptor descriptor : familyDescriptors) {
            if (descriptor.descriptorKey().equalsIgnoreCase(raw)) {
                return descriptor.descriptorKey();
            }
        }
        for (TwConfigAssetDescriptor descriptor : familyDescriptors) {
            if (descriptor.assetId().equalsIgnoreCase(raw)) {
                return descriptor.descriptorKey();
            }
        }
        int bracket = raw.indexOf('[');
        if (bracket > 0) {
            String assetId = raw.substring(0, bracket).trim();
            for (TwConfigAssetDescriptor descriptor : familyDescriptors) {
                if (descriptor.assetId().equalsIgnoreCase(assetId)) {
                    return descriptor.descriptorKey();
                }
            }
        }
        return null;
    }

    @Nonnull
    private JsonObject effectiveJson(@Nonnull String descriptorKey, @Nonnull Set<String> visited) {
        return TwConfigJsonUtil.merge(inheritedJson(descriptorKey, visited), draftByKey.get(descriptorKey));
    }

    /** The values this config has without its local override: its own file on top of its parents. */
    @Nonnull
    private JsonObject inheritedJson(@Nonnull String descriptorKey, @Nonnull Set<String> visited) {
        JsonObject source = TwConfigJsonUtil.copyObject(sourceByKey.get(descriptorKey));
        TwConfigAssetDescriptor descriptor = descriptorByKey.get(descriptorKey);
        if (descriptor == null || !visited.add(descriptorKey)) {
            return source;
        }
        String parentId = parentId(mergedCurrentJson(descriptorKey), descriptor);
        TwConfigAssetDescriptor parent = parentId == null || parentId.isBlank()
                ? null
                : findParent(descriptor, parentId);
        return parent == null
                ? source
                : TwConfigJsonUtil.merge(effectiveJson(parent.descriptorKey(), visited), source);
    }

    @Nonnull
    private JsonObject mergedCurrentJson(@Nonnull String descriptorKey) {
        return TwConfigJsonUtil.merge(TwConfigJsonUtil.copyObject(sourceByKey.get(descriptorKey)), TwConfigJsonUtil.copyObject(draftByKey.get(descriptorKey)));
    }

    @Nullable
    private String parentId(@Nonnull JsonObject merged, @Nonnull TwConfigAssetDescriptor descriptor) {
        JsonElement parent = TwConfigJsonUtil.getPath(merged, "Parent");
        if (parent != null && parent.isJsonPrimitive() && parent.getAsJsonPrimitive().isString()) {
            String value = parent.getAsString();
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return descriptor.parentAssetId();
    }

    @Nullable
    private TwConfigAssetDescriptor findParent(@Nonnull TwConfigAssetDescriptor descriptor, @Nonnull String parentAssetId) {
        for (TwConfigAssetDescriptor candidate : descriptorByKey.values()) {
            if (!candidate.familyKey().equalsIgnoreCase(descriptor.familyKey())) {
                continue;
            }
            if (!candidate.assetId().equalsIgnoreCase(parentAssetId)) {
                continue;
            }
            if (candidate.sourcePackKey().equalsIgnoreCase(descriptor.sourcePackKey())) {
                return candidate;
            }
        }
        for (TwConfigAssetDescriptor candidate : descriptorByKey.values()) {
            if (!candidate.familyKey().equalsIgnoreCase(descriptor.familyKey())) {
                continue;
            }
            if (candidate.assetId().equalsIgnoreCase(parentAssetId)) {
                return candidate;
            }
        }
        return null;
    }

    @Nonnull
    private SourceBadge sourceBadgeForField(@Nonnull FieldDef field,
                                            @Nonnull TwConfigAssetDescriptor descriptor,
                                            @Nonnull JsonObject draft,
                                            @Nonnull JsonObject source) {
        if (TwConfigJsonUtil.hasPath(draft, field.path)) {
            return new SourceBadge(
                    tr("tamework.ui.configEditor.source.local.label"),
                    tr("tamework.ui.configEditor.source.local.tooltip", descriptor.assetId())
            );
        }
        if ("Parent".equalsIgnoreCase(field.path)) {
            JsonElement explicitParent = TwConfigJsonUtil.getPath(source, "Parent");
            if (explicitParent != null && explicitParent.isJsonPrimitive()) {
                String value = explicitParent.getAsString();
                if (value != null && !value.isBlank()) {
                    return new SourceBadge(
                            tr("tamework.ui.configEditor.source.asset.label"),
                            tr("tamework.ui.configEditor.source.parentDefinedOnAsset", value.trim())
                    );
                }
            }
            if (descriptor.parentAssetId() != null && !descriptor.parentAssetId().isBlank()) {
                return new SourceBadge(
                        tr("tamework.ui.configEditor.source.asset.label"),
                        tr("tamework.ui.configEditor.source.parentFromMetadata", descriptor.parentAssetId().trim())
                );
            }
            return new SourceBadge(
                    tr("tamework.ui.configEditor.source.default.label"),
                    tr("tamework.ui.configEditor.source.noParentConfigured")
            );
        }
        if (TwConfigJsonUtil.hasPath(source, field.path)) {
            return new SourceBadge(
                    tr("tamework.ui.configEditor.source.asset.label"),
                    tr("tamework.ui.configEditor.source.definedOnAsset", descriptor.assetId())
            );
        }

        HashSet<String> visited = new HashSet<>();
        visited.add(descriptor.descriptorKey());
        TwConfigAssetDescriptor current = descriptor;
        int ancestorDepth = 0;
        while (current != null) {
            String parentId = parentId(mergedCurrentJson(current.descriptorKey()), current);
            if (parentId == null || parentId.isBlank()) {
                break;
            }
            TwConfigAssetDescriptor parent = findParent(current, parentId);
            if (parent == null) {
                String tier = ancestorDepth == 0
                        ? tr("tamework.ui.configEditor.source.parent.label")
                        : tr("tamework.ui.configEditor.source.ancestor.label");
                return new SourceBadge(tier, tr("tamework.ui.configEditor.source.assetNotFound", tier, parentId));
            }
            if (!visited.add(parent.descriptorKey())) {
                return new SourceBadge(
                        tr("tamework.ui.configEditor.source.ancestor.label"),
                        tr("tamework.ui.configEditor.source.inheritanceLoop", parent.assetId())
                );
            }
            if (TwConfigJsonUtil.hasPath(mergedCurrentJson(parent.descriptorKey()), field.path)) {
                String tier = ancestorDepth == 0
                        ? tr("tamework.ui.configEditor.source.parent.label")
                        : tr("tamework.ui.configEditor.source.ancestor.label");
                return new SourceBadge(
                        tier,
                        tr("tamework.ui.configEditor.source.parentSource", tier, parent.assetId(), shortPackLabel(parent.sourcePackKey()))
                );
            }
            current = parent;
            ancestorDepth++;
        }

        return new SourceBadge(
                tr("tamework.ui.configEditor.source.default.label"),
                tr("tamework.ui.configEditor.source.resolvedDefault")
        );
    }

    @Nonnull
    private String inheritanceChainText(@Nonnull TwConfigAssetDescriptor descriptor) {
        ArrayList<String> chain = new ArrayList<>();
        chain.add(descriptor.assetId());
        HashSet<String> visited = new HashSet<>();
        visited.add(descriptor.descriptorKey());

        TwConfigAssetDescriptor current = descriptor;
        for (int i = 0; i < 12 && current != null; i++) {
            String parentId = parentId(mergedCurrentJson(current.descriptorKey()), current);
            if (parentId == null || parentId.isBlank()) {
                break;
            }
            TwConfigAssetDescriptor parent = findParent(current, parentId);
            if (parent == null) {
                chain.add(tr("tamework.ui.configEditor.chain.node.missing", parentId));
                break;
            }
            if (!visited.add(parent.descriptorKey())) {
                chain.add(tr("tamework.ui.configEditor.chain.node.loop", parent.assetId()));
                break;
            }
            chain.add(parent.assetId());
            current = parent;
        }

        if (chain.size() <= 1) {
            return tr("tamework.ui.configEditor.chain.noParent");
        }
        return tr("tamework.ui.configEditor.chain.value", String.join(" -> ", chain));
    }

    private int pendingDraftFileCount() {
        int count = 0;
        for (TwConfigAssetDescriptor descriptor : descriptorByKey.values()) {
            String key = descriptor.descriptorKey();
            if (!TwConfigJsonUtil.copyObject(draftByKey.get(key)).equals(TwConfigJsonUtil.copyObject(diskByKey.get(key)))) {
                count++;
            }
        }
        return count;
    }

    @Nonnull
    private TelemetryEventContext.Builder configEditorContext(@Nonnull String operation, @Nonnull String detail) {
        return TameworkTelemetryEvents.featureContext("config_editor", "config_editor", "/tw config")
                .operation(operation)
                .detail(detail)
                .detail("source", "settings_ui");
    }

    @Nullable
    private String firstValidationError() {
        for (Map<String, String> errors : validationByDescriptor.values()) {
            if (errors == null || errors.isEmpty()) {
                continue;
            }
            for (String value : errors.values()) {
                if (value != null && !value.isBlank()) {
                    return value;
                }
            }
        }
        return null;
    }

    private void renderNotice(@Nonnull UICommandBuilder commandBuilder) {
        String resolvedWarning = resolvedWarningLine();
        String inlineNotice = resolvedWarning.isBlank() ? statusLine : resolvedWarning;
        commandBuilder.set("#TwConfigStatusLine.Text", inlineNotice);
        commandBuilder.set("#TwConfigInlineNotice.Text", inlineNotice);
    }

    @Nonnull
    private String resolvedWarningLine() {
        if (warningLine != null && !warningLine.isBlank()) {
            return warningLine;
        }
        String validation = firstValidationError();
        if (validation != null) {
            return validation;
        }
        TwConfigAssetDescriptor selected = selectedDescriptor();
        if (selected == null) {
            return "";
        }
        ArrayList<String> unknown = new ArrayList<>();
        DescriptorLayout layout = layoutFor(selected);
        JsonObject draft = draft(selected.descriptorKey());
        for (Map.Entry<String, JsonElement> entry : draft.entrySet()) {
            if (!layout.knownTopLevelKeys.contains(entry.getKey())) {
                unknown.add(entry.getKey());
            }
        }
        unknown.sort(String.CASE_INSENSITIVE_ORDER);
        return unknown.isEmpty() ? "" : tr("tamework.ui.configEditor.warning.unknownOverrideKeys", String.join(", ", unknown));
    }

    @Nonnull
    private List<DropdownEntryInfo> assetDropdownEntries() {
        List<TwConfigAssetDescriptor> filtered = filteredDescriptors();
        if (filtered.isEmpty()) {
            return List.of();
        }
        ArrayList<DropdownEntryInfo> entries = new ArrayList<>(filtered.size());
        for (TwConfigAssetDescriptor descriptor : filtered) {
            String label = assetDisplayLabel(descriptor);
            entries.add(new DropdownEntryInfo(LocalizableString.fromString(label), descriptor.descriptorKey()));
        }
        return List.copyOf(entries);
    }

    @Nonnull
    private String assetDisplayLabel(@Nonnull TwConfigAssetDescriptor descriptor) {
        if (!shouldShowPackContextInAssetLabel()) {
            return descriptor.assetId();
        }
        return descriptor.assetId() + " [" + modForDescriptor(descriptor).label() + "]";
    }

    private boolean shouldShowPackContextInAssetLabel() {
        String selected = trim(selectedModKey);
        return selected.isBlank()
                || MOD_ALL_KEY.equalsIgnoreCase(selected)
                || MOD_LOCAL_KEY.equalsIgnoreCase(selected);
    }

    @Nonnull
    private List<TwConfigAssetDescriptor> filteredDescriptors() {
        String search = trim(assetFilter).toLowerCase(Locale.ROOT);
        boolean hasSearch = !search.isBlank();
        ArrayList<TwConfigAssetDescriptor> filtered = new ArrayList<>();
        for (TwConfigAssetDescriptor descriptor : descriptorsForSelectedFamily()) {
            if (!hasSearch) {
                filtered.add(descriptor);
                continue;
            }
            if (descriptor.assetId().toLowerCase(Locale.ROOT).contains(search)
                    || descriptor.sourcePackKey().toLowerCase(Locale.ROOT).contains(search)) {
                filtered.add(descriptor);
            }
        }
        filtered.sort(Comparator.comparing(TwConfigAssetDescriptor::assetId, String.CASE_INSENSITIVE_ORDER));
        return filtered;
    }

    private boolean modMatchesSelection(@Nonnull TwConfigAssetDescriptor descriptor) {
        String selected = trim(selectedModKey);
        if (selected.isBlank() || MOD_ALL_KEY.equalsIgnoreCase(selected)) {
            return true;
        }
        if (MOD_LOCAL_KEY.equalsIgnoreCase(selected)) {
            return descriptor.localOnly();
        }
        if (descriptor.localOnly()) {
            return false;
        }
        return modForDescriptor(descriptor).key().equalsIgnoreCase(selected);
    }

    @Nonnull
    private List<TwConfigAssetDescriptor> descriptorsForSelectedFamily() {
        if (selectedFamilyKey == null || selectedFamilyKey.isBlank()) {
            return List.of();
        }
        LinkedHashMap<String, TwConfigSnapshot.FamilyView> visibleFamilies = visibleFamilyByKey();
        if (!visibleFamilies.containsKey(selectedFamilyKey)) {
            return List.of();
        }
        ArrayList<TwConfigAssetDescriptor> out = new ArrayList<>();
        for (TwConfigAssetDescriptor descriptor : descriptorByKey.values()) {
            if (descriptor.familyKey().equalsIgnoreCase(selectedFamilyKey) && modMatchesSelection(descriptor)) {
                out.add(descriptor);
            }
        }
        return out;
    }

    @Nullable
    private TwConfigAssetDescriptor selectedDescriptor() {
        if (selectedDescriptorKey == null || selectedDescriptorKey.isBlank()) {
            return null;
        }
        TwConfigAssetDescriptor descriptor = descriptorByKey.get(selectedDescriptorKey);
        if (descriptor == null) {
            return null;
        }
        if (selectedFamilyKey == null || selectedFamilyKey.isBlank()) {
            return null;
        }
        if (!descriptor.familyKey().equalsIgnoreCase(selectedFamilyKey)) {
            return null;
        }
        return modMatchesSelection(descriptor) ? descriptor : null;
    }

    @Nonnull
    private JsonObject draft(@Nonnull String descriptorKey) {
        return draftByKey.computeIfAbsent(descriptorKey, key -> new JsonObject());
    }

    @Nonnull
    private JsonObject disk(@Nonnull String descriptorKey) {
        return diskByKey.computeIfAbsent(descriptorKey, key -> new JsonObject());
    }

    @Nonnull
    private LinkedHashMap<String, String> inputs(@Nonnull String descriptorKey) {
        return inputByDescriptor.computeIfAbsent(descriptorKey, key -> new LinkedHashMap<>());
    }

    @Nonnull
    private LinkedHashMap<String, String> errors(@Nonnull String descriptorKey) {
        return validationByDescriptor.computeIfAbsent(descriptorKey, key -> new LinkedHashMap<>());
    }

    private void clearFieldInputState(@Nonnull String descriptorKey, @Nonnull String path) {
        inputs(descriptorKey).remove(path);
        errors(descriptorKey).remove(path);
    }

    @Nonnull
    private String tr(@Nonnull String key, Object... args) {
        return LocalizedText.format(playerRef, key, args);
    }

    @Nonnull
    private static String labelForPath(@Nonnull String path) {
        String leaf = path;
        int dot = path.lastIndexOf('.');
        if (dot >= 0 && dot < path.length() - 1) {
            leaf = path.substring(dot + 1);
        }
        return humanize(leaf);
    }

    @Nonnull
    private static String humanize(@Nonnull String value) {
        String spaced = value.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('_', ' ').replace('-', ' ').trim();
        if (spaced.isBlank()) {
            return value;
        }
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    @Nonnull
    private static String sanitizeFilter(@Nullable String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() <= 80 ? trimmed : trimmed.substring(0, 80);
    }

    @Nonnull
    private static String trim(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    @Nonnull
    private static String tooltipForUi(@Nullable String value) {
        String trimmed = trim(value);
        if (trimmed.isBlank()) {
            return "";
        }
        String cleaned = trimmed
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replaceAll("[ \\t]+", " ")
                .trim();
        if (cleaned.isBlank()) {
            return "";
        }
        return wrapTooltip(cleaned, TOOLTIP_WRAP_COLUMNS);
    }

    @Nonnull
    private static String wrapTooltip(@Nonnull String text, int columns) {
        if (columns < 20 || text.length() <= columns) {
            return text;
        }
        String[] paragraphs = text.split("\\n");
        StringBuilder out = new StringBuilder(text.length() + (text.length() / columns) + 8);
        for (int p = 0; p < paragraphs.length; p++) {
            String paragraph = paragraphs[p].trim();
            if (paragraph.isBlank()) {
                if (out.length() > 0) {
                    out.append('\n');
                }
            } else {
                int index = 0;
                while (index < paragraph.length()) {
                    int remaining = paragraph.length() - index;
                    if (remaining <= columns) {
                        out.append(paragraph, index, paragraph.length());
                        break;
                    }
                    int breakAt = paragraph.lastIndexOf(' ', index + columns);
                    if (breakAt <= index) {
                        breakAt = index + columns;
                    }
                    out.append(paragraph, index, breakAt).append('\n');
                    while (breakAt < paragraph.length() && paragraph.charAt(breakAt) == ' ') {
                        breakAt++;
                    }
                    index = breakAt;
                }
            }
            if (p < paragraphs.length - 1) {
                out.append('\n');
            }
        }
        return out.toString().trim();
    }

    @Nonnull
    private static String shortPackLabel(@Nullable String sourcePackKey) {
        if (sourcePackKey == null || sourcePackKey.isBlank()) {
            return LocalizedText.resolve((String) null, "tamework.ui.configEditor.pack.unknown");
        }
        String normalized = sourcePackKey.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        return slash >= 0 && slash < normalized.length() - 1 ? normalized.substring(slash + 1) : normalized;
    }

    @Nonnull
    private static String modLabelForPackKey(@Nullable String sourcePackKey) {
        if (sourcePackKey == null || sourcePackKey.isBlank()) {
            return LocalizedText.resolve((String) null, "tamework.ui.configEditor.mod.unknown");
        }
        String key = sourcePackKey.trim();
        int doubleColon = key.lastIndexOf("::");
        if (doubleColon >= 0 && doubleColon + 2 < key.length()) {
            key = key.substring(doubleColon + 2);
        }
        int colon = key.indexOf(':');
        if (colon >= 0 && colon + 1 < key.length()) {
            return key.substring(colon + 1).trim();
        }
        return shortPackLabel(key);
    }

    private static boolean looksLikeSelectorExpression(@Nullable String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        if (trimmed.isBlank() || !trimmed.startsWith("#")) {
            return false;
        }
        return trimmed.contains(".Value")
                || trimmed.contains(".Color")
                || trimmed.contains(".Text")
                || trimmed.contains(" #");
    }

    private static boolean parseBooleanSafe(@Nullable String value) {
        try {
            return parseBooleanStrict(trim(value));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static boolean parseBooleanStrict(@Nonnull String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "1", "true", "yes", "on" -> true;
            case "0", "false", "no", "off", "" -> false;
            default -> throw new IllegalArgumentException();
        };
    }

    @Nonnull
    private static String normalizeOptionValue(@Nullable String candidate, @Nonnull List<String> options) {
        if (candidate == null || candidate.isBlank()) {
            return options.isEmpty() ? "" : options.get(0);
        }
        String trimmed = candidate.trim();
        for (String option : options) {
            if (option != null && option.equalsIgnoreCase(trimmed)) {
                return option;
            }
        }
        return trimmed;
    }

    @Nonnull
    private String inheritedPlaceholderText(@Nullable String value) {
        String raw = value == null ? "" : value;
        return raw.isBlank() ? tr("tamework.ui.configEditor.valuePlaceholder") : raw;
    }

    @Nonnull
    private List<DropdownEntryInfo> toDropdownEntries(@Nonnull List<String> options) {
        if (options.isEmpty()) {
            return List.of();
        }
        ArrayList<DropdownEntryInfo> out = new ArrayList<>(options.size());
        for (String option : options) {
            String label = PARENT_NONE_VALUE.equals(option)
                    ? tr("tamework.ui.configEditor.dropdown.inherit")
                    : option;
            out.add(new DropdownEntryInfo(LocalizableString.fromString(label), option));
        }
        return List.copyOf(out);
    }

    private int fieldCount(@Nonnull DescriptorLayout layout, @Nullable String sectionId) {
        int count = 0;
        for (FieldDef field : layout.fieldByPath.values()) {
            if (fieldMatchesSection(layout, field, sectionId)) {
                count++;
            }
        }
        return count;
    }

    private int localFieldCount(@Nonnull DescriptorLayout layout,
                                @Nullable String sectionId,
                                @Nonnull JsonObject draft) {
        int count = 0;
        for (FieldDef field : layout.fieldByPath.values()) {
            if (!fieldMatchesSection(layout, field, sectionId)) {
                continue;
            }
            if (TwConfigJsonUtil.hasPath(draft, field.path)) {
                count++;
            }
        }
        return count;
    }

    private int thisAssetFieldCount(@Nonnull DescriptorLayout layout,
                                    @Nullable String sectionId,
                                    @Nonnull TwConfigAssetDescriptor descriptor,
                                    @Nonnull JsonObject source) {
        int count = 0;
        for (FieldDef field : layout.fieldByPath.values()) {
            if (!fieldMatchesSection(layout, field, sectionId)) {
                continue;
            }
            if (fieldDefinedOnAsset(field, descriptor, source)) {
                count++;
            }
        }
        return count;
    }

    private boolean fieldMatchesSection(@Nonnull DescriptorLayout layout,
                                        @Nonnull FieldDef field,
                                        @Nullable String sectionId) {
        if (sectionId == null || sectionId.isBlank()) {
            return true;
        }
        if (field.sectionId == null) {
            return false;
        }
        return isSectionOrAncestor(layout, field.sectionId, sectionId);
    }

    private boolean fieldDefinedOnAsset(@Nonnull FieldDef field,
                                        @Nonnull TwConfigAssetDescriptor descriptor,
                                        @Nonnull JsonObject source) {
        if ("Parent".equalsIgnoreCase(field.path)) {
            JsonElement explicitParent = TwConfigJsonUtil.getPath(source, "Parent");
            if (explicitParent != null
                    && explicitParent.isJsonPrimitive()
                    && explicitParent.getAsJsonPrimitive().isString()
                    && !trim(explicitParent.getAsString()).isBlank()) {
                return true;
            }
            return descriptor.parentAssetId() != null && !descriptor.parentAssetId().isBlank();
        }
        return TwConfigJsonUtil.hasPath(source, field.path);
    }

    private boolean sectionHasAppliedOverrides(@Nonnull DescriptorLayout layout,
                                               @Nonnull String sectionId,
                                               @Nonnull JsonObject disk) {
        for (FieldDef field : layout.fieldByPath.values()) {
            if (field.sectionId == null) {
                continue;
            }
            if (!isSectionOrAncestor(layout, field.sectionId, sectionId)) {
                continue;
            }
            if (TwConfigJsonUtil.hasPath(disk, field.path)) {
                return true;
            }
        }
        return false;
    }

    private boolean sectionHasStagedOverrides(@Nonnull DescriptorLayout layout,
                                              @Nonnull String sectionId,
                                              @Nonnull JsonObject draft,
                                              @Nonnull JsonObject disk) {
        for (FieldDef field : layout.fieldByPath.values()) {
            if (field.sectionId == null) {
                continue;
            }
            if (!isSectionOrAncestor(layout, field.sectionId, sectionId)) {
                continue;
            }
            JsonElement draftValue = TwConfigJsonUtil.getPath(draft, field.path);
            JsonElement diskValue = TwConfigJsonUtil.getPath(disk, field.path);
            if (!jsonElementsEqual(draftValue, diskValue)) {
                return true;
            }
        }
        return false;
    }

    private static boolean jsonElementsEqual(@Nullable JsonElement a, @Nullable JsonElement b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.equals(b);
    }

    @Nonnull
    private String formatFieldCountSummary(int localCount, int thisAssetCount, int totalCount) {
        int local = Math.max(0, localCount);
        int thisAsset = Math.max(0, thisAssetCount);
        int total = Math.max(0, totalCount);
        ArrayList<String> segments = new ArrayList<>(3);
        if (local > 0) {
            segments.add(tr("tamework.ui.configEditor.fieldCount.local", local));
        }
        if (thisAsset > 0) {
            segments.add(tr("tamework.ui.configEditor.fieldCount.thisAsset", thisAsset));
        }
        String totalSegment = total == 1
                ? tr("tamework.ui.configEditor.fieldCount.total.single")
                : tr("tamework.ui.configEditor.fieldCount.total.plural", total);
        segments.add(totalSegment);
        return String.join(" > ", segments);
    }

    private static int depthBucket(int depth) {
        if (depth <= 0) {
            return 0;
        }
        if (depth == 1) {
            return 1;
        }
        return 2;
    }

    @Nonnull
    private static String sectionBackgroundColor(int depth) {
        return switch (depthBucket(depth)) {
            case 0 -> "#213249";
            case 1 -> "#1c2b3e";
            default -> "#172434";
        };
    }

    @Nonnull
    private static String fieldBackgroundColor(int depth) {
        return switch (depthBucket(depth)) {
            case 0 -> "#0f1722";
            case 1 -> "#131e2c";
            default -> "#172434";
        };
    }

    @Nonnull
    private static String shortenedPathForUi(@Nullable Path path) {
        if (path == null) {
            return "";
        }
        Path normalized = path.toAbsolutePath().normalize();
        ArrayList<String> segments = new ArrayList<>();
        for (Path segment : normalized) {
            if (segment == null) {
                continue;
            }
            String part = segment.toString();
            if (part == null || part.isBlank()) {
                continue;
            }
            segments.add(part);
        }
        if (segments.isEmpty()) {
            return normalized.toString();
        }

        int startIndex = -1;
        for (int i = 0; i < segments.size(); i++) {
            if ("server".equalsIgnoreCase(segments.get(i))) {
                startIndex = i;
                break;
            }
        }
        if (startIndex < 0) {
            for (int i = 0; i < segments.size(); i++) {
                if ("universe".equalsIgnoreCase(segments.get(i))) {
                    startIndex = i;
                    break;
                }
            }
        }
        if (startIndex < 0) {
            startIndex = Math.max(0, segments.size() - 6);
        }

        StringBuilder out = new StringBuilder();
        if (startIndex > 0) {
            out.append("...\\");
        }
        for (int i = startIndex; i < segments.size(); i++) {
            if (i > startIndex) {
                out.append("\\");
            }
            out.append(normalizePathSegmentForUi(segments.get(i)));
        }
        return out.toString();
    }

    @Nonnull
    private static String normalizePathSegmentForUi(@Nonnull String segment) {
        if ("server".equalsIgnoreCase(segment)) {
            return "Server";
        }
        if ("universe".equalsIgnoreCase(segment)) {
            return "Universe";
        }
        if ("tamework".equalsIgnoreCase(segment)) {
            return "Tamework";
        }
        return segment;
    }

    /** Updates only the notice, because rebuilding the rows would interrupt typing in a text field. */
    private void refreshNotice() {
        UICommandBuilder commandBuilder = new UICommandBuilder();
        renderNotice(commandBuilder);
        sendUpdate(commandBuilder, new UIEventBuilder(), false);
    }

    private void refreshUi() {
        UICommandBuilder commandBuilder = new UICommandBuilder();
        UIEventBuilder eventBuilder = new UIEventBuilder();
        bindStaticEvents(eventBuilder);
        render(commandBuilder, eventBuilder);
        sendUpdate(commandBuilder, eventBuilder, false);
    }

    private enum FieldKind {
        STRING, STRING_LIST, INTEGER, DOUBLE, BOOLEAN, OPTION, HANDOFF
    }

    private record SectionDef(@Nonnull String id,
                              @Nonnull String label,
                              int depth,
                              @Nullable String parentId,
                              @Nonnull String tooltip) {
    }

    private record FieldDef(@Nonnull String path,
                            @Nonnull FieldKind kind,
                            @Nullable String sectionId,
                            int depth,
                            boolean handoffOnly,
                            @Nonnull List<String> options) {
    }

    private record RowDef(@Nullable SectionDef section, @Nullable FieldDef field) {
        static RowDef section(@Nonnull SectionDef section) {
            return new RowDef(section, null);
        }

        static RowDef field(@Nonnull FieldDef field) {
            return new RowDef(null, field);
        }
    }

    private record SourceBadge(@Nonnull String label, @Nonnull String tooltip) {
    }

    private record ModView(@Nonnull String key, @Nonnull String label) {
    }

    private record DescriptorLayout(
            @Nonnull List<RowDef> rows,
            @Nonnull Map<String, FieldDef> fieldByPath,
            @Nonnull Map<String, SectionDef> sectionById,
            @Nonnull Set<String> knownTopLevelKeys,
            @Nonnull Map<String, TwConfigEditorFieldPolicy.EditorFieldSpec> specByPath
    ) {
    }

    public static final class EventPayload {
        public static final BuilderCodec<EventPayload> CODEC = BuilderCodec.builder(EventPayload.class, EventPayload::new)
                .<String>append(new KeyedCodec<>(K_ACTION, Codec.STRING), (x, v) -> x.action = v, x -> x.action).add()
                .<String>append(new KeyedCodec<>(K_PATH, Codec.STRING), (x, v) -> x.path = v, x -> x.path).add()
                .<String>append(new KeyedCodec<>(K_FIELD_VALUE, Codec.STRING), (x, v) -> x.value = v, x -> x.value).add()
                .<Boolean>append(new KeyedCodec<>(K_FIELD_BOOL, Codec.BOOLEAN), (x, v) -> x.boolValue = v, x -> x.boolValue).add()
                .<String>append(new KeyedCodec<>(K_MOD_KEY, Codec.STRING), (x, v) -> x.modKey = v, x -> x.modKey).add()
                .<String>append(new KeyedCodec<>(K_FAMILY_KEY, Codec.STRING), (x, v) -> x.familyKey = v, x -> x.familyKey).add()
                .<String>append(new KeyedCodec<>(K_ASSET_KEY, Codec.STRING), (x, v) -> x.assetKey = v, x -> x.assetKey).add()
                .<String>append(new KeyedCodec<>(K_ASSET_FILTER, Codec.STRING), (x, v) -> x.assetFilter = v, x -> x.assetFilter).add()
                .<String>append(new KeyedCodec<>(K_PROPERTY_FILTER, Codec.STRING), (x, v) -> x.propertyFilter = v, x -> x.propertyFilter).add()
                .build();

        private String action;
        private String path;
        private String value;
        private Boolean boolValue;
        private String modKey;
        private String familyKey;
        private String assetKey;
        private String assetFilter;
        private String propertyFilter;
    }
}
