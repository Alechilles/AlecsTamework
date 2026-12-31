package com.alechilles.alecstamework.ui;

import com.alechilles.alecstamework.api.access.AccessAction;
import com.alechilles.alecstamework.localization.LocalizedText;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.PatchStyle;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;

/**
 * Binds one linked-panel NPC card including visual state and per-row interaction handlers.
 */
final class LinkedNpcPanelCardBinder {
    private static final int NORMAL_CARD_HEIGHT = 176;
    /** Width of the right section, and of the inline status text when action buttons sit beside it. */
    private static final int ACTION_SECTION_WIDTH = 414;
    private static final int INLINE_LOCATION_WIDTH_BESIDE_ACTIONS = 296;
    /** The cooldown meters sit in an inset tray: 34 px of content plus its top inset. A pushed-down row must still end inside the card. */
    private static final int COOLDOWN_ROW_HEIGHT = 37;
    /** Left edge that centers a 48 px action button in the column the roster Summon/Dismiss button uses. */
    private static final int ROSTER_ACTION_LEFT = 767;

    static void bindBreedingTooltips(UICommandBuilder commands, String selector,
                                     LinkedNpcEntry entry, String language) {
        String requirement = entry.hasHappiness() && entry.breedingHappinessRatio() > 0.0
                ? "\n" + LocalizedText.format(language,
                        "tamework.ui.linkedPanel.card.tooltip.breedingRequirement",
                        Math.round(entry.breedingHappinessRatio() * entry.maxHappiness()))
                : "";
        commands.set(selector + " #BreedingToggleEnabledButton.TooltipText",
                LocalizedText.resolve(language,
                        "tamework.ui.linkedPanel.card.tooltip.breedingEnabled") + requirement);
        commands.set(selector + " #BreedingToggleDisabledButton.TooltipText",
                LocalizedText.resolve(language,
                        "tamework.ui.linkedPanel.card.tooltip.breedingDisabled") + requirement);
    }

    private LinkedNpcPanelCardBinder() {
    }

    static void bind(UICommandBuilder commandBuilder,
                     UIEventBuilder eventBuilder,
                     int index,
                     LinkedNpcEntry entry,
                     boolean appendCard,
                     boolean pendingUnlink,
                     CardBindingConfig config) {
        bind(commandBuilder, eventBuilder, index, entry, appendCard, pendingUnlink, config, null);
    }

    static void bind(UICommandBuilder commandBuilder,
                     UIEventBuilder eventBuilder,
                     int index,
                     LinkedNpcEntry entry,
                     boolean appendCard,
                     boolean pendingUnlink,
                     CardBindingConfig config,
                     String language) {
        bind(
                commandBuilder,
                eventBuilder,
                index,
                entry,
                appendCard,
                pendingUnlink,
                config,
                language,
                null
        );
    }

    static void bind(UICommandBuilder commandBuilder,
                     UIEventBuilder eventBuilder,
                     int index,
                     LinkedNpcEntry entry,
                     boolean appendCard,
                     boolean pendingUnlink,
                     CardBindingConfig config,
                     String language,
                     CommandPanelFeaturePresentation feature) {
        String entrySelector = "#TameworkLinkedPanelList[" + index + "]";
        if (feature != null && feature.bonded() != null) {
            if (appendCard) {
                commandBuilder.append("#TameworkLinkedPanelList",
                        BondedCompanionCardPresenter.CARD_UI_PATH);
            }
            BondedCompanionCardPresenter.bind(
                    commandBuilder, eventBuilder, entrySelector,
                    entry.npcUuid(), feature.bonded(), pendingUnlink, config,
                    language
            );
            return;
        }
        if (appendCard) {
            commandBuilder.append("#TameworkLinkedPanelList", config.linkedPanelCardUiPath());
        }
        bind(commandBuilder, eventBuilder, entrySelector, entry, pendingUnlink, config, language, feature);
    }

    /** Binds an already-appended generic card under an explicit selector. */
    static void bind(UICommandBuilder commandBuilder,
                     UIEventBuilder eventBuilder,
                     String entrySelector,
                     LinkedNpcEntry entry,
                     boolean pendingUnlink,
                     CardBindingConfig config,
                     String language) {
        bind(commandBuilder, eventBuilder, entrySelector, entry, pendingUnlink,
                config, language, null);
    }

    /**
     * Whether a generic row has a removal menu for its viewer. The viewer's own rows always do. A
     * row someone else shares with the viewer has one only while it can offer Cull: Release and
     * Forget stay with the owner.
     */
    static boolean removalMenuOffered(LinkedNpcEntry entry) {
        return entry.viewerMay(AccessAction.OWNER_ONLY)
                || entry.viewerMay(AccessAction.CULL) && cullable(entry);
    }

    private static boolean cullable(LinkedNpcEntry entry) {
        return !entry.captured() && !entry.inCoop() && entry.loaded() && !entry.dead() && !entry.lost();
    }

    private static void bind(UICommandBuilder commandBuilder,
                     UIEventBuilder eventBuilder,
                     String entrySelector,
                     LinkedNpcEntry entry,
                     boolean pendingUnlinkRequested,
                     CardBindingConfig config,
                     String language,
                     CommandPanelFeaturePresentation feature) {
        // A shared row that can no longer offer its removal menu shows as a normal card again.
        boolean pendingUnlink = pendingUnlinkRequested && removalMenuOffered(entry);
        // On a row another owner shares with the viewer each action needs its own access level.
        // The viewer's own rows pass every check, so they bind as before.
        boolean mayCommand = entry.viewerMay(AccessAction.COMMAND);
        boolean mayMount = entry.viewerMay(AccessAction.MOUNT);
        boolean mayBreed = entry.viewerMay(AccessAction.BREED);
        boolean ownerOnly = entry.viewerMay(AccessAction.OWNER_ONLY);
        LinkedNpcEntry.SharedAccess sharedAccess = entry.sharedAccess();
        String nameSelector = entrySelector + " #Name";
        String maleIconSelector = entrySelector + " #GenderMaleIcon";
        String femaleIconSelector = entrySelector + " #GenderFemaleIcon";
        String statusUnloadedSelector = entrySelector + " #StatusUnloaded";
        String recallCountdownSelector = entrySelector + " #RecallCountdown";
        String statusConfirmSelector = entrySelector + " #StatusConfirm";
        String inlineLocationSelector = entrySelector + " #InlineLocation";
        String inlineLocationStatusSelector = inlineLocationSelector + " #Status";
        String inlineLocationWorldSelector = inlineLocationSelector + " #World";
        String inlineLocationCoordinatesSelector = inlineLocationSelector + " #Coordinates";
        String xpProgressRingSelector = entrySelector + " #XpProgressRing";
        String xpLevelTextSelector = xpProgressRingSelector + " #XpLevelText";
        String xpTooltipSelector = xpProgressRingSelector + " #XpTooltip";
        String talentPointActionSelector = entrySelector + " #TalentPointAction";
        String talentPointCountSelector = talentPointActionSelector + " #TalentPointCount";
        String talentPointCountShadowSelector = talentPointActionSelector + " #TalentPointCountShadow";
        String talentPointButtonSelector = talentPointActionSelector + " #TalentPointButton";
        String linkSelector = entrySelector + " #LinkButton";
        String removeSelector = entrySelector + " #RemoveButton";
        String unlinkSelector = entrySelector + " #UnlinkButton";
        String unlinkDisabledSelector = entrySelector + " #UnlinkButtonDisabled";
        String activeToggleActiveSelector = entrySelector + " #ActiveToggleActiveButton";
        String activeToggleInactiveSelector = entrySelector + " #ActiveToggleInactiveButton";
        String breedingToggleEnabledSelector = entrySelector + " #BreedingToggleEnabledButton";
        String breedingToggleDisabledSelector = entrySelector + " #BreedingToggleDisabledButton";
        String inactiveBadgeSelector = entrySelector + " #StatusInactive";
        String respawnSelector = entrySelector + " #RespawnButton";
        String locateSelector = entrySelector + " #LocateButton";
        String recallSelector = entrySelector + " #RecallButton";
        String setHomeSelector = entrySelector + " #SetHomeButton";
        String returnHomeSelector = entrySelector + " #ReturnHomeButton";
        String flightToggleSelector = entrySelector + " #FlightToggleButton";
        String shoulderRideSelector = entrySelector + " #ShoulderRideButton";
        String shoulderRideIconSelector = entrySelector + " #ShoulderRideIcon";
        String flightModeGroundedSelector = entrySelector + " #FlightModeGroundedIcon";
        String flightModeAirborneSelector = entrySelector + " #FlightModeAirborneIcon";
        String releaseSelector = entrySelector + " #ReleaseButton";
        String releaseDisabledSelector = entrySelector + " #ReleaseButtonDisabled";
        String cullSelector = entrySelector + " #CullButton";
        LifecycleDisplay lifecycleDisplay = resolveLifecycleDisplay(entry, language);
        LinkedNpcEntry.AnimalLifecycle lifecycle = entry.animalLifecycle();
        // A shared row names its owner where the species subtitle goes, so it is told apart at a
        // glance; the name's tooltip keeps the species.
        String ownerLabel = sharedAccess == null || sharedAccess.ownerName().isBlank() ? ""
                : LocalizedText.format(language, "tamework.ui.commandTargetHud.owner", sharedAccess.ownerName());
        String subtitle = ownerLabel.isEmpty() ? entry.roleSubtitle() : ownerLabel;
        commandBuilder.set(nameSelector + ".Text", entry.displayName());
        commandBuilder.set(nameSelector + ".TooltipText", ownerLabel.isEmpty() ? entry.displayName()
                : entry.displayName() + (entry.roleSubtitle().isBlank() ? "" : "\n" + entry.roleSubtitle())
                        + "\n" + ownerLabel);
        String slateState = slateState(entry);
        String slateArt = Character.toUpperCase(slateState.charAt(0)) + slateState.substring(1);
        commandBuilder.setObject(entrySelector + " #SlatePlate.Background",
                new PatchStyle(Value.of("Tamework/Slate/Card_" + slateArt + ".png"), Value.of(38)));
        commandBuilder.setObject(entrySelector + " #PortraitFrame.Background",
                UiIconStyle.forTexture("Tamework/Slate/Portrait_" + slateArt + ".png"));
        commandBuilder.set(entrySelector + " #RoleSubtitle.Text", subtitle);
        commandBuilder.set(entrySelector + " #RoleSubtitle.Visible", !subtitle.isBlank());
        bindLifecycleProgress(commandBuilder, entrySelector, lifecycle, lifecycleDisplay, language, entry.captured() || entry.dead());
        commandBuilder.set(maleIconSelector + ".Visible", entry.isMale());
        commandBuilder.set(femaleIconSelector + ".Visible", entry.isFemale());
        boolean isLinked = entry.linked();
        // Feature-managed roster membership is canonical. Its synthetic card
        // identity must never fall through to legacy per-item link actions.
        boolean managedRoster = config.ownerCommandFamilyRoster()
                || feature != null && feature.managesRosterRow();
        // Read-only ordinary companions keep the normal card and location layout.
        boolean rosterLayout = config.ownerCommandFamilyRoster()
                || feature != null && (feature.roster() != null || feature.bonded() != null);
        // Roster lines take the status area at the top of the action section, as inline location
        // text does on generic cards, so the emblem and its label are not drawn under them.
        boolean rosterLines = feature != null && feature.roster() != null;
        boolean legacyLinked = isLinked && !managedRoster;
        boolean genericLinkedOrOwned = !managedRoster
                && (legacyLinked || entry.ownedActions());
        boolean paidRevivalManaged = feature != null
                && feature.managesPaidRevival();
        LinkedNpcEntry.Location location = entry.location();
        boolean showInlineLocation = !rosterLayout
                && !pendingUnlink
                && !entry.loaded()
                && !entry.dead()
                && !entry.lost()
                && (!location.status().isBlank()
                        || !location.world().isBlank()
                        || !location.coordinates().isBlank());
        // Revive and Recover restore the companion for its owner, at the owner's cost.
        boolean showReviveAction = !paidRevivalManaged && genericLinkedOrOwned && ownerOnly
                && (entry.dead() || entry.recoverable())
                && entry.deadRespawnRemainingMs() == 0L
                && !pendingUnlink;
        boolean showLocate = !showInlineLocation && genericLinkedOrOwned && mayCommand
                && !entry.dead() && !entry.lost() && !entry.stored() && !pendingUnlink;
        // A captured or cooped companion's Recall restores it from its snapshot (spec 8.14): its item
        // or coop may be gone. It does not depend on the recall-teleport setting, and it is the
        // owner's, like Recover.
        boolean showRecall = genericLinkedOrOwned
                && !pendingUnlink
                && (entry.captured() || entry.inCoop() ? ownerOnly
                        : mayCommand && config.recallActionEnabled()
                        && !entry.dead()
                        && !entry.lost()
                        && !entry.stored());
        boolean showSetHome = genericLinkedOrOwned
                && mayCommand
                && entry.loaded()
                && !entry.dead()
                && !entry.captured()
                && !entry.inCoop()
                && !entry.lost()
                && !pendingUnlink;
        boolean showReturnHome =
                genericLinkedOrOwned
                        && mayCommand
                        && !entry.dead()
                        && !entry.captured()
                        && !entry.inCoop()
                        && !entry.lost()
                        && !entry.stored()
                        && entry.hasHome()
                        && !pendingUnlink;
        boolean removalMenuAvailable = !managedRoster && removalMenuOffered(entry);
        boolean canRelease = removalMenuAvailable && ownerOnly && !entry.captured() && !entry.stored();
        boolean canCull = removalMenuAvailable && cullable(entry) && entry.viewerMay(AccessAction.CULL);
        // The release slot becomes Forget for a companion in a capture item; the page picks the action.
        boolean canForget = removalMenuAvailable && ownerOnly && genericLinkedOrOwned && entry.captured();
        boolean showLink = !entry.ownedActions() && !legacyLinked && !managedRoster && entry.loaded()
                && !entry.dead() && !entry.captured() && !entry.inCoop() && !entry.lost() && !pendingUnlink;
        boolean showRemovalMenu = removalMenuAvailable && pendingUnlink;
        boolean showUnlink = showRemovalMenu && legacyLinked && !entry.ownedActions();
        boolean showUnlinkDisabled = showRemovalMenu && !legacyLinked && !entry.ownedActions();
        boolean showRelease = showRemovalMenu && (canRelease || canForget);
        boolean showReleaseDisabled = showRemovalMenu && !canRelease && !canForget;
        boolean showCull = showRemovalMenu && canCull;
        // Deselecting is always open; selecting a companion for this item is commanding it.
        boolean showActiveToggleActive = genericLinkedOrOwned && entry.active();
        boolean showActiveToggleInactive = genericLinkedOrOwned && mayCommand && !entry.active();
        boolean showBreedingToggleEnabled = genericLinkedOrOwned && mayBreed
                && entry.loaded() && entry.breedingAvailable() && entry.breedingEnabled() && !pendingUnlink;
        boolean showBreedingToggleDisabled = genericLinkedOrOwned && mayBreed
                && entry.loaded() && entry.breedingAvailable() && !entry.breedingEnabled() && !pendingUnlink;
        boolean showFlightToggle = genericLinkedOrOwned && mayMount && entry.loaded()
                && entry.flightToggleAvailable() && !pendingUnlink;
        boolean showShoulderRide = genericLinkedOrOwned && mayMount && entry.loaded()
                && entry.shoulderRideAvailable() && !pendingUnlink;
        boolean showRespawn = paidRevivalManaged
                ? LinkedNpcPanelFeatureBinder.paidReviveVisible(feature)
                : showReviveAction;
        boolean showInactiveBadge = !entry.ownedActions() && legacyLinked && !entry.active()
                && !showRespawn && !pendingUnlink;
        boolean showRecallCountdown = genericLinkedOrOwned
                && entry.recallPending()
                && !entry.loaded()
                && !entry.dead()
                && !entry.captured()
                && !entry.inCoop()
                && !entry.lost()
                && !pendingUnlink;
        commandBuilder.set(
                statusUnloadedSelector + ".Visible",
                !showInlineLocation && !rosterLines
                        && (!entry.loaded() || entry.dead() || entry.lost() || entry.captured() || entry.inCoop())
        );
        commandBuilder.set(statusUnloadedSelector + ".Text", LinkedNpcPanelStatusTextService.resolveAvailabilityStatusText(entry, language));
        commandBuilder.set(recallCountdownSelector + ".Visible", showRecallCountdown);
        commandBuilder.set(recallCountdownSelector + ".Style",
                Value.ref("TameworkLinkedNpcPanelCard.ui", "RecallCountdown"));
        commandBuilder.set(
                recallCountdownSelector + ".Text",
                LocalizedText.format(
                        language,
                        "tamework.ui.linkedPanel.card.recallCountdown",
                        (entry.recallLostRemainingMs() + 999L) / 1000L
                )
        );
        commandBuilder.set(statusConfirmSelector + ".Visible", pendingUnlink);
        commandBuilder.set(
                statusConfirmSelector + ".Text",
                LocalizedText.resolve(language, "tamework.ui.linkedPanel.card.releaseOrCull")
        );
        commandBuilder.set(linkSelector + ".Visible", showLink);
        LinkedNpcPanelIconStyles.visible(commandBuilder, removeSelector, removalMenuAvailable);
        LinkedNpcPanelIconStyles.visible(commandBuilder, unlinkSelector, showUnlink);
        LinkedNpcPanelIconStyles.visible(commandBuilder, unlinkDisabledSelector, showUnlinkDisabled);
        commandBuilder.set(activeToggleActiveSelector + ".Visible", showActiveToggleActive);
        commandBuilder.set(entrySelector + " #SlateSelected.Visible", showActiveToggleActive);
        bindStatePill(commandBuilder, entrySelector, entry, slateState, language);
        commandBuilder.set(activeToggleInactiveSelector + ".Visible", showActiveToggleInactive);
        if (entry.ownedActions()) {
            commandBuilder.set(activeToggleInactiveSelector + ".Disabled", !entry.selectionSupported());
            commandBuilder.set(activeToggleActiveSelector + ".TooltipText", LocalizedText.resolve(language, "tamework.ui.companions.deselect"));
            commandBuilder.set(activeToggleInactiveSelector + ".TooltipText", LocalizedText.resolve(language,
                    entry.selectionSupported() ? "tamework.ui.companions.select" : "tamework.ui.companions.unsupported"));
        }
        LinkedNpcPanelIconStyles.visible(commandBuilder, breedingToggleEnabledSelector, showBreedingToggleEnabled);
        LinkedNpcPanelIconStyles.visible(commandBuilder, breedingToggleDisabledSelector, showBreedingToggleDisabled);
        bindBreedingTooltips(commandBuilder, entrySelector, entry, language);
        LinkedNpcPanelIconStyles.visible(commandBuilder, flightToggleSelector, showFlightToggle);
        commandBuilder.set(flightModeGroundedSelector + ".Visible",
                showFlightToggle && !entry.flightToggleAirborne());
        commandBuilder.set(flightModeAirborneSelector + ".Visible",
                showFlightToggle && entry.flightToggleAirborne());
        commandBuilder.set(flightToggleSelector + ".TooltipText", showFlightToggle
                ? LocalizedText.resolve(language, entry.flightToggleAirborne()
                        ? "tamework.ui.linkedPanel.bonded.flight.switchToGround"
                        : "tamework.ui.linkedPanel.bonded.flight.switchToFlight")
                : "");
        LinkedNpcPanelIconStyles.visible(commandBuilder, shoulderRideSelector, showShoulderRide);
        commandBuilder.set(shoulderRideIconSelector + ".Visible", showShoulderRide);
        commandBuilder.set(shoulderRideSelector + ".Text", "");
        commandBuilder.set(shoulderRideSelector + ".TooltipText", showShoulderRide
                ? LocalizedText.resolve(language, entry.shoulderRideMounted()
                ? "tamework.ui.linkedPanel.bonded.shoulder.down.tooltip"
                : "tamework.ui.linkedPanel.bonded.shoulder.toMe.tooltip") : "");
        commandBuilder.set(inactiveBadgeSelector + ".Visible", showInactiveBadge);
        bindCardLayout(commandBuilder, entrySelector, entry, rosterLayout,
                showActiveToggleActive || showActiveToggleInactive, showInlineLocation);
        commandBuilder.set(entrySelector + " #CooldownRow.Visible",
                lifecycleDisplay.visible() || entry.hasKnownCooldowns());
        commandBuilder.set(entrySelector + " #LifecycleProgress #Paused.Visible", entry.captured() || entry.dead() || lifecycle.frozen());
        commandBuilder.set(entrySelector + " #BreedingCooldown #Paused.Visible", entry.captured() || entry.dead());
        commandBuilder.set(entrySelector + " #HarvestCooldown #Paused.Visible", entry.captured() || entry.dead());
        LinkedNpcPanelVitalsBinder.bind(commandBuilder, entrySelector, entry, language);

        LinkedNpcPanelProgressionBinder.bindXpProgressRing(
                commandBuilder,
                xpProgressRingSelector,
                xpLevelTextSelector,
                xpTooltipSelector,
                entry.futureStatA()
        );
        // Talent points are the owner's to spend, so only the owner opens the talent page.
        boolean canOpenTalentsFromLevelIndicator =
                ownerOnly
                        && entry.isTalentsActionVisible()
                        && entry.isTalentsActionEnabled()
                        && entry.futureStatA() != null;
        commandBuilder.set(xpTooltipSelector + ".Disabled", !canOpenTalentsFromLevelIndicator);
        commandBuilder.set(xpProgressRingSelector + " #TalentsArrow.Visible", canOpenTalentsFromLevelIndicator);
        boolean showTalentPointAction =
                entry.isTalentsActionVisible()
                        && LinkedNpcPanelProgressionBinder.availableTalentPoints(entry.futureStatB()) > 0;
        boolean canOpenTalentPoints = ownerOnly && showTalentPointAction && entry.isTalentsActionEnabled();
        commandBuilder.set(talentPointButtonSelector + ".Disabled", !canOpenTalentPoints);
        LinkedNpcPanelProgressionBinder.bindTalentPointIndicator(
                commandBuilder,
                talentPointActionSelector,
                talentPointCountSelector,
                talentPointCountShadowSelector,
                entry.futureStatB(),
                showTalentPointAction
        );
        LinkedNpcPanelIconStyles.visible(commandBuilder, respawnSelector, showRespawn);
        LinkedNpcPanelFeatureBinder.bind(
                commandBuilder,
                eventBuilder,
                entrySelector,
                entry.npcUuid(),
                feature,
                config,
                language
        );
        LinkedNpcPanelIconStyles.apply(commandBuilder, entrySelector, entry);
        String emblem = LinkedNpcPanelStatusTextService.resolveAvailabilityEmblem(entry);
        // Roster rows report state and revival in their roster lines; the removal menu keeps the
        // emblem because its buttons occupy the strip's area.
        boolean showStatusStrip = emblem != null && !showInlineLocation && !rosterLayout
                && !pendingUnlink && LinkedNpcPanelStatusStrip.applies(entry);
        // A roster row's only icon action is Revive/Recover, shown when Summon and Dismiss are not.
        int actionLeft = rosterLines ? ROSTER_ACTION_LEFT : showInlineLocation ? 736 : 432;
        String[] actionSelectors = {shoulderRideSelector, flightToggleSelector,
                showBreedingToggleEnabled ? breedingToggleEnabledSelector : breedingToggleDisabledSelector,
                respawnSelector, locateSelector, recallSelector, setHomeSelector,
                returnHomeSelector, releaseSelector, releaseDisabledSelector,
                unlinkSelector, unlinkDisabledSelector, cullSelector};
        boolean[] actionVisible = {showShoulderRide, showFlightToggle,
                showBreedingToggleEnabled || showBreedingToggleDisabled,
                // The strip places its own Revive/Recover button.
                showRespawn && !showStatusStrip, showLocate, showRecall, showSetHome, showReturnHome,
                showRelease, showReleaseDisabled, showUnlink, showUnlinkDisabled, showCull};
        for (int actionIndex = 0; actionIndex < actionSelectors.length; actionIndex++) {
            if (actionVisible[actionIndex]) {
                LinkedNpcPanelIconStyles.placeAction(commandBuilder, actionSelectors[actionIndex], actionLeft);
                if (showRemovalMenu) {
                    LinkedNpcPanelIconStyles.anchor(commandBuilder, actionSelectors[actionIndex],
                            fixedAnchor(52, actionLeft, 42, 42));
                    commandBuilder.setObject(actionSelectors[actionIndex] + "Caption.Anchor",
                            fixedAnchor(96, actionLeft - 6, 54, 12));
                }
                actionLeft += 60;
            }
        }
        commandBuilder.set(entrySelector + " #StatusStrip.Visible", false);
        commandBuilder.set(entrySelector + " #StatusEmblem.Visible",
                emblem != null && !showInlineLocation && !showStatusStrip && !rosterLines);
        if (showStatusStrip) {
            commandBuilder.set(statusUnloadedSelector + ".Visible", false);
            LinkedNpcPanelStatusStrip.bind(commandBuilder, entrySelector, entry, emblem,
                    respawnSelector, showRespawn,
                    paidRevivalManaged && entry.dead() ? feature.revival() : null, language);
        } else if (emblem != null && !showInlineLocation && !rosterLines) {
            boolean compact = !rosterLayout && !entry.hasKnownCardDetails();
            // Center in the entire action section, independently of visible actions.
            int statusLeft = 432;
            int statusWidth = 414;
            boolean lost = entry.lost() && !entry.dead() && !entry.inCoop();
            int emblemSize = lost ? (compact ? 48 : 72) : compact ? 36 : 44;
            int emblemTop = lost ? (compact ? 37 : rosterLayout ? 64 : 46) : 36;
            int labelTop = lost ? emblemTop + emblemSize + 4 : compact ? 74 : 82;
            commandBuilder.setObject(entrySelector + " #StatusEmblem.Background", UiIconStyle.forTexture(emblem));
            commandBuilder.setObject(entrySelector + " #StatusEmblem.Anchor",
                    fixedAnchor(emblemTop, statusLeft + (statusWidth - emblemSize) / 2, emblemSize, emblemSize));
            commandBuilder.setObject(statusUnloadedSelector + ".Anchor",
                    fixedAnchor(labelTop, statusLeft, statusWidth, 16));
            commandBuilder.setObject(recallCountdownSelector + ".Anchor",
                    fixedAnchor(lost ? labelTop + 18 : 98, statusLeft, statusWidth, 12));
        }
        commandBuilder.set(inlineLocationSelector + ".Visible", showInlineLocation);
        if (showInlineLocation) {
            boolean showInlineStatus = !location.status().isBlank();
            boolean showInlineWorld = !location.world().isBlank();
            boolean showInlineCoordinates = !location.coordinates().isBlank();
            commandBuilder.set(inlineLocationStatusSelector + ".Visible", showInlineStatus);
            commandBuilder.set(inlineLocationWorldSelector + ".Visible", showInlineWorld);
            commandBuilder.set(inlineLocationCoordinatesSelector + ".Visible", false);
            commandBuilder.set(inlineLocationSelector + " #CoordinateLabel.Visible", showInlineCoordinates);
            commandBuilder.set(inlineLocationSelector + " #CopyButton.Visible", showInlineCoordinates);
            commandBuilder.set(inlineLocationSelector + " #CopyGlyph.Visible", showInlineCoordinates);
            commandBuilder.set(inlineLocationSelector + " #CopyHint.Visible", false);
            commandBuilder.set(inlineLocationSelector + " #RelativeDistance.Visible",
                    showInlineCoordinates && !location.relativeDistance().isBlank());
            commandBuilder.set(inlineLocationSelector + " #RelativeDistance.Text", location.relativeDistance());
            commandBuilder.set(inlineLocationSelector + " #Heading.Text", entry.captured()
                    ? LocalizedText.resolve(language, "tamework.ui.linkedLocation.captured")
                    : LinkedNpcPanelStatusTextService.resolveAvailabilityStatusText(entry, language));
            commandBuilder.set(inlineLocationStatusSelector + ".Text", location.status());
            commandBuilder.set(inlineLocationWorldSelector + ".Text",
                    LocalizedText.resolve(language, "tamework.ui.linkedLocation.worldLabel") + " " + location.world());
            commandBuilder.set(inlineLocationSelector + " #CoordinateLabel.Text",
                    LinkedNpcLocationCopyControl.labeledCoordinates(location.coordinates()));
            commandBuilder.set(inlineLocationSelector + " #CopyButton.TooltipText",
                    LocalizedText.resolve(language, "tamework.ui.linkedLocation.copy"));
            commandBuilder.set(inlineLocationSelector + " #CopyHint.Text",
                    LocalizedText.resolve(language, "tamework.ui.linkedLocation.copyHint"));
            commandBuilder.set(inlineLocationCoordinatesSelector + ".Value", location.coordinates());
            commandBuilder.set(inlineLocationCoordinatesSelector + ".MaxLength",
                    Math.max(64, location.coordinates().length() + 16));
            int inlineLocationWidth = showRecall || showReturnHome || showSetHome
                    ? INLINE_LOCATION_WIDTH_BESIDE_ACTIONS : ACTION_SECTION_WIDTH;
            int statusLines = inlineStatusLines(location.status(), inlineLocationWidth);
            int locationRow = showInlineStatus ? 14 + statusLines * 14 : 14;
            // The label is always two lines tall, so a status that wraps unexpectedly is not clipped.
            commandBuilder.setObject(inlineLocationStatusSelector + ".Anchor",
                    fixedAnchor(14, 0, inlineLocationWidth, 28));
            commandBuilder.setObject(inlineLocationWorldSelector + ".Anchor",
                    fixedAnchor(locationRow, 0, inlineLocationWidth, 14));
            locationRow += showInlineWorld ? 14 : 0;
            commandBuilder.setObject(inlineLocationCoordinatesSelector + ".Anchor",
                    fixedAnchor(locationRow, 24, inlineLocationWidth - 24, 18));
            commandBuilder.setObject(inlineLocationSelector + " #CoordinateLabel.Anchor",
                    fixedAnchor(locationRow, 24, inlineLocationWidth - 24, 18));
            commandBuilder.setObject(inlineLocationSelector + " #CopyButton.Anchor",
                    fixedAnchor(locationRow, 0, 20, 18));
            commandBuilder.setObject(inlineLocationSelector + " #CopyGlyph.Anchor",
                    fixedAnchor(locationRow + 2, 3, 14, 14));
            commandBuilder.setObject(inlineLocationSelector + " #CopyHint.Anchor",
                    fixedAnchor(locationRow + 18, 24, inlineLocationWidth - 24, 14));
            commandBuilder.setObject(inlineLocationSelector + " #RelativeDistance.Anchor",
                    fixedAnchor(locationRow + 18, 0, inlineLocationWidth, 14));
            if (showInlineCoordinates) {
                eventBuilder.addEventBinding(CustomUIEventBindingType.Activating,
                        inlineLocationSelector + " #CopyButton",
                        EventData.of(config.eventCommandId(), LinkedNpcLocationCopyControl.PREFIX + entry.npcUuid()), false);
            }
            int inlineBottom = !showInlineCoordinates ? locationRow
                    : locationRow + (location.relativeDistance().isBlank() ? 18 : 32);
            int inlineHeight = Math.max(74, inlineBottom);
            Anchor inlineAnchor = fixedAnchor(32, 432, inlineLocationWidth, inlineHeight);
            commandBuilder.setObject(inlineLocationSelector + ".Anchor", inlineAnchor);
            if (inlineHeight > 74) {
                // A two-line status above world, coordinates and distance pushes the meters down.
                commandBuilder.setObject(entrySelector + " #CooldownRow.Anchor",
                        fixedAnchor(32 + inlineHeight + 3, 432, ACTION_SECTION_WIDTH, COOLDOWN_ROW_HEIGHT));
            }
            commandBuilder.setObject(recallCountdownSelector + ".Anchor",
                    fixedAnchor(88, 730, 116, 20));
            commandBuilder.set(recallCountdownSelector + ".Style",
                    Value.ref("TameworkLinkedNpcPanelCard.ui", "InlineRecallCountdown"));
        }
        commandBuilder.set(flightToggleSelector + "Caption.Text", LocalizedText.resolve(language,
                "tamework.ui.linkedPanel.action." + (entry.flightToggleAirborne() ? "flightAirborne" : "flightGrounded")));
        commandBuilder.set(shoulderRideSelector + "Caption.Text", LocalizedText.resolve(language,
                "tamework.ui.linkedPanel.action." + (entry.shoulderRideMounted() ? "shoulderOff" : "shoulderOn")));
        commandBuilder.set(respawnSelector + "Caption.Text", LocalizedText.resolve(language,
                "tamework.ui.linkedPanel.action." + (entry.recoverable() ? "recover" : "revive")));
        LinkedNpcPanelIconStyles.visible(commandBuilder, locateSelector, showLocate);
        LinkedNpcPanelIconStyles.visible(commandBuilder, recallSelector, showRecall);
        if (showInlineLocation && showRecallCountdown) {
            commandBuilder.set(recallSelector + "Caption.Visible", false);
        }
        LinkedNpcPanelIconStyles.visible(commandBuilder, setHomeSelector, showSetHome);
        LinkedNpcPanelIconStyles.visible(commandBuilder, returnHomeSelector, showReturnHome);
        if (showInlineLocation && showRecallCountdown) {
            commandBuilder.set(returnHomeSelector + "Caption.Visible", false);
        }
        LinkedNpcPanelIconStyles.visible(commandBuilder, releaseSelector, showRelease);
        LinkedNpcPanelIconStyles.visible(commandBuilder, releaseDisabledSelector, showReleaseDisabled);
        // Cards are reused, so the disabled Release says why for a shared row and is reset otherwise.
        commandBuilder.set(releaseDisabledSelector + ".TooltipText", LocalizedText.resolve(language, ownerOnly
                ? "tamework.ui.linkedPanel.card.tooltip.release"
                : "tamework.ui.linkedPanel.action.unavailable.notOwner"));
        commandBuilder.set(releaseSelector + ".Text", LocalizedText.resolve(language, canForget
                ? "tamework.ui.linkedPanel.card.button.forget" : "tamework.ui.linkedPanel.card.button.release"));
        commandBuilder.set(releaseSelector + ".TooltipText", LocalizedText.resolve(language, canForget
                ? "tamework.ui.linkedPanel.card.tooltip.forget" : "tamework.ui.linkedPanel.card.tooltip.release"));
        LinkedNpcPanelIconStyles.visible(commandBuilder, cullSelector, showCull);
        LinkedNpcTraitIndicatorBinder.bind(commandBuilder, entrySelector, entry.traitIndicators());

        if (showLink) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    linkSelector,
                    EventData.of(config.eventCommandId(), config.linkCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (removalMenuAvailable) {
            LinkedNpcPanelIconStyles.style(commandBuilder, removeSelector,
                    showRemovalMenu ? "Back" : "Remove");
            commandBuilder.set(removeSelector + ".Text", "");
            commandBuilder.set(removeSelector + "Glyph.Visible", true);
            commandBuilder.set(removeSelector + ".TooltipText", LocalizedText.resolve(language,
                    showRemovalMenu ? "tamework.ui.shared.button.back"
                            : "tamework.ui.linkedPanel.card.tooltip.removalMenu"));
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    removeSelector,
                    EventData.of(config.eventCommandId(), config.removalMenuCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showUnlink) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    unlinkSelector,
                    EventData.of(config.eventCommandId(), config.unlinkCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showActiveToggleActive) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    activeToggleActiveSelector,
                    EventData.of(config.eventCommandId(), config.toggleActiveCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showActiveToggleInactive) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    activeToggleInactiveSelector,
                    EventData.of(config.eventCommandId(), config.toggleActiveCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showBreedingToggleEnabled) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    breedingToggleEnabledSelector,
                    EventData.of(config.eventCommandId(), config.toggleBreedingCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showBreedingToggleDisabled) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    breedingToggleDisabledSelector,
                    EventData.of(config.eventCommandId(), config.toggleBreedingCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showRespawn) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    respawnSelector,
                    EventData.of(config.eventCommandId(), config.respawnCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showLocate) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    locateSelector,
                    EventData.of(config.eventCommandId(), config.locateCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showRecall) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    recallSelector,
                    EventData.of(config.eventCommandId(), config.recallCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showSetHome) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    setHomeSelector,
                    EventData.of(config.eventCommandId(), config.setHomeCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showReturnHome) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    returnHomeSelector,
                    EventData.of(config.eventCommandId(), config.returnHomeCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showRelease) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    releaseSelector,
                    EventData.of(config.eventCommandId(), config.releaseCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showCull) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    cullSelector,
                    EventData.of(config.eventCommandId(), config.cullCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (showFlightToggle) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    flightToggleSelector,
                    EventData.of(config.eventCommandId(),
                            CommandSelectionPageEventBinder
                                    .LINKED_FLIGHT_TOGGLE_COMMAND_PREFIX
                                    + entry.npcUuid()),
                    false
            );
        }
        if (showShoulderRide) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    shoulderRideSelector,
                    EventData.of(config.eventCommandId(),
                            CommandSelectionPageEventBinder
                                    .LINKED_SHOULDER_RIDE_COMMAND_PREFIX
                                    + entry.npcUuid()),
                    false
            );
        }
        if (canOpenTalentsFromLevelIndicator) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    xpTooltipSelector,
                    EventData.of(config.eventCommandId(), config.openTalentsCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
        if (canOpenTalentPoints) {
            eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    talentPointButtonSelector,
                    EventData.of(config.eventCommandId(), config.openTalentsCommandPrefix() + entry.npcUuid()),
                    false
            );
        }
    }

    /** Keep unavailable cards concise and reset geometry when a reused row becomes live again. */
    static void bindCardLayout(UICommandBuilder commands, String card, LinkedNpcEntry entry,
                               boolean managedRoster, boolean showActiveToggle,
                               boolean showInlineLocation) {
        boolean compact = !managedRoster && !entry.hasKnownCardDetails() && !showInlineLocation
                && (entry.dead() || entry.lost());
        Anchor cardAnchor = buildCardAnchor(compact);
        commands.setObject(card + ".Anchor", cardAnchor);
        Anchor cooldownAnchor = fixedAnchor(109, 432, 414, COOLDOWN_ROW_HEIGHT);
        commands.setObject(card + " #CooldownRow.Anchor", cooldownAnchor);
        bindPortrait(commands, card, entry, compact);
        boolean showDetails = !compact && entry.hasKnownCardDetails();
        commands.set(card + " #NeedRingRow.Visible", showDetails);
        commands.set(card + " #TraitStrip.Visible", showDetails);
        commands.set(card + " #HealthTextShadow.Visible", entry.hasHealth() || entry.dead());
        commands.set(card + " #StatusDivider.Visible", true);
        commands.setObject(card + " #StatusUnloaded.Anchor",
                fixedAnchor(compact ? 48 : 74, compact ? 568 : 432, compact ? 278 : 270, 20));
        commands.setObject(card + " #GroupSelector.Anchor", fixedAnchor(compact ? 80 : 137, 2, 142, 24));
        commands.setObject(card + " #GroupSelectorLabel.Anchor", fixedAnchor(compact ? 80 : 137, 28, 94, 24));
        commands.setObject(card + " #GroupSelectorMarker.Anchor", fixedAnchor(compact ? 86 : 143, 10, 12, 12));
        commands.set(card + " #PortraitFrame.Visible", !compact);
        commands.setObject(card + " #HealthFrame.Anchor", fixedAnchor(68, 172, 234, 22));
        // Runtime string patches accept opaque hex colors; alpha syntax is parsed as a texture path.
        commands.set(card + " #HealthFrame.Background", "#090e14");
        commands.setObject(card + " #HealthText.Anchor", fixedAnchor(0, 0, 232, 20));
        commands.setObject(card + " #HealthTextShadow.Anchor", fixedAnchor(1, 1, 232, 20));
        commands.setObject(card + " #HealthTooltip.Anchor", fixedAnchor(0, 0, 234, 22));
        // Keep the talent-point control first, then right-align the level control
        // so its width can shrink and grow with the displayed level digits.
        // The level sits on the portrait's lower-left corner; talent points keep the stats row's right end.
        commands.setObject(card + " #XpProgressRing.Anchor", fixedAnchor(LinkedNpcPanelProgressionBinder.LEVEL_TOP,
                LinkedNpcPanelProgressionBinder.LEVEL_LEFT, 48, 24));
        commands.setObject(card + " #TalentPointAction.Anchor", fixedAnchor(38, 372, 34, 24));
        int nameLeft = entry.isMale() || entry.isFemale() ? 28 : 0;
        commands.setObject(card + " #GenderMaleIcon.Anchor", fixedAnchor(1, 0, 22, 22));
        commands.setObject(card + " #GenderFemaleIcon.Anchor", fixedAnchor(1, 0, 22, 22));
        Anchor nameAnchor = fixedAnchor(0, nameLeft, 0, 24);
        nameAnchor.setWidth(null);
        // Leaves room for the role subtitle, the state pill, the select switch and the removal button.
        nameAnchor.setRight(Value.of(374));
        commands.setObject(card + " #Name.Anchor", nameAnchor);
    }

    /**
     * Lines to reserve for the inline status text. The server has no font metrics, so this assumes
     * about 6 px per character of the bold 11 px status font, which errs toward reserving two lines.
     */
    static int inlineStatusLines(String status, int width) {
        return status != null && status.length() * 6 > width ? 2 : 1;
    }

    static LifecycleDisplay resolveLifecycleDisplay(LinkedNpcEntry entry, String language) {
        LinkedNpcEntry.AnimalLifecycle lifecycle = entry == null
                ? LinkedNpcEntry.AnimalLifecycle.NONE : entry.animalLifecycle();
        if (!lifecycle.active()) return LifecycleDisplay.NONE;
        String stage = LocalizedText.resolve(language,
                "tamework.commandmenu.lifecycle.stage." + lifecycle.stage().toLowerCase(java.util.Locale.ROOT));
        String yieldTooltip = LocalizedText.resolve(language, lifecycle.yieldMultiplier() >= 1.0
                ? "tamework.commandmenu.lifecycle.yield.maximumTooltip"
                : "tamework.commandmenu.lifecycle.yield.reducedTooltip");
        String countdown = "";
        if (!entry.captured() && lifecycle.frozen() && !lifecycle.prime()) {
            countdown = LocalizedText.resolve(language, "tamework.commandmenu.lifecycle.status.paused");
        } else if (lifecycle.frozen() && (!entry.captured() || lifecycle.remainingMs() == Long.MAX_VALUE)) {
            countdown = LocalizedText.resolve(language, "tamework.commandmenu.lifecycle.status.frozen");
        } else if (lifecycle.remainingMs() >= 0L && lifecycle.remainingMs() != Long.MAX_VALUE) {
            String remaining = LinkedNpcPanelStatusTextService.formatRemainingTime(lifecycle.remainingMs(), language);
            if (lifecycle.nextDeath()) {
                countdown = LocalizedText.format(language,
                        "tamework.commandmenu.lifecycle.oldAgeDeath", remaining);
            } else {
                String nextStage = lifecycle.nextStage().isBlank() ? resolveNextLifecycleStage(lifecycle.stage(), language)
                        : LocalizedText.resolve(language, "tamework.commandmenu.lifecycle.stage."
                                + lifecycle.nextStage().toLowerCase(java.util.Locale.ROOT));
                countdown = nextStage.isBlank()
                        ? LocalizedText.format(language, "tamework.commandmenu.lifecycle.remaining", remaining)
                        : LocalizedText.format(language, "tamework.commandmenu.lifecycle.nextStage", nextStage, remaining);
            }
        }
        return new LifecycleDisplay(true, stage, countdown, yieldTooltip);
    }

    /** Refreshes the existing lifecycle countdown and meter without card event bindings. */
    static void bindLifecycle(UICommandBuilder commands, String card,
                              LinkedNpcEntry entry, String language) {
        LinkedNpcEntry.AnimalLifecycle lifecycle = entry.animalLifecycle();
        bindLifecycleProgress(commands, card, lifecycle,
                resolveLifecycleDisplay(entry, language), language,
                entry.captured() || entry.dead());
    }

    private static String resolveNextLifecycleStage(String stage, String language) {
        String nextStage = switch (stage.toLowerCase(java.util.Locale.ROOT)) {
            case "adolescent" -> "adult";
            case "adult" -> "prime";
            case "prime" -> "senior";
            default -> "";
        };
        return nextStage.isEmpty() ? "" : LocalizedText.resolve(language,
                "tamework.commandmenu.lifecycle.stage." + nextStage);
    }

    /**
     * Names the card's state for its atlas art: {@code Tamework/Slate/Card_<State>.png} (a 9-patch) and
     * {@code Portrait_<State>.png}, generated by the TameworkUiKit repo. These stay in the atlas because a
     * list rebinds dozens of cards at once; a large off-atlas picture per card made the client stutter.
     */
    static String slateState(LinkedNpcEntry entry) {
        if (entry.dead()) {
            return "dead";
        }
        if (entry.lost() && !entry.inCoop()) {
            return "lost";
        }
        if (entry.captured() || entry.inCoop() || entry.stored()) {
            return "stored";
        }
        return entry.loaded() ? "world" : "rest";
    }

    /** The pill beside the name says the state in words and takes that state's colour. */
    private static void bindStatePill(UICommandBuilder commands, String card, LinkedNpcEntry entry,
                                      String slateState, String language) {
        // A recovery hold explains itself in the status area with a sentence that does not fit a pill.
        commands.set(card + " #StatePill.Visible", !entry.recoveryHeld());
        if (entry.recoveryHeld()) {
            return;
        }
        String color = switch (slateState) {
            case "dead" -> "#e5786d";
            case "lost" -> "#f0b45a";
            case "stored" -> "#7fa8ee";
            case "rest" -> "#8fa2b8";
            default -> "#7a9cc6";
        };
        commands.setObject(card + " #StatePill.Background",
                new PatchStyle(Value.of("Tamework/Slate/Pill.png"), Value.of(7)).setColor(Value.of(color)));
        commands.set(card + " #StatePillText.Text", "world".equals(slateState)
                ? LocalizedText.resolve(language, "tamework.ui.companions.inWorld")
                // The pill is short; the status area gives the mod's reason.
                : entry.reservation() != null ? CompanionReservationText.text(language, null)
                : LinkedNpcPanelStatusTextService.resolveAvailabilityStatusText(entry, language));
    }

    private static void bindLifecycleProgress(UICommandBuilder commands, String card,
                                              LinkedNpcEntry.AnimalLifecycle lifecycle,
                                              LifecycleDisplay display, String language, boolean muted) {
        String selector = card + " #LifecycleProgress";
        commands.set(selector + ".Visible", display.visible());
        String color = muted ? "#586d8a" : lifecycleColor(lifecycle);
        commands.setObject(selector + " #AgeIcon.Background", lifecycleIcon(lifecycle).setColor(Value.of(color)));
        commands.set(selector + " #CooldownLabel.Text", display.visible()
                ? LocalizedText.format(language, "tamework.commandmenu.lifecycle.ageStage", display.stageText())
                : "");
        commands.set(selector + " #CooldownText.Text", display.countdownText());
        commands.set(selector + " #CooldownLabel.Style", Value.ref("TameworkLinkedNpcPanelCard.ui",
                muted ? "CooldownTextMuted" : lifecycle.prime() ? "LifecyclePrimeLabel"
                        : "Senior".equalsIgnoreCase(lifecycle.stage())
                        ? "LifecycleSeniorLabel" : "LifecycleAdultLabel"));
        commands.set(selector + " #LifecycleProgressTooltip.TooltipText", display.yieldTooltip());
        commands.set(selector + " #CooldownText.Style", Value.ref("TameworkLinkedNpcPanelCard.ui",
                muted ? "CooldownTextMuted" : "CooldownTextNormal"));
        commands.set(selector + " #MeterFill.Background", color);
        commands.setObject(selector + " #MeterFill.Anchor",
                LinkedNpcPanelStatusMeter.buildFillAnchor(lifecycle.stageProgress()));
    }

    static String lifecycleColor(LinkedNpcEntry.AnimalLifecycle lifecycle) {
        return lifecycle.prime() ? "#f2c66d"
                : "Senior".equalsIgnoreCase(lifecycle.stage()) ? "#f0b45a" : "#78bfc1";
    }

    static PatchStyle lifecycleIcon(LinkedNpcEntry.AnimalLifecycle lifecycle) {
        String stage = switch (lifecycle.stage().toLowerCase(java.util.Locale.ROOT)) {
            case "baby" -> "Baby";
            case "adolescent" -> "Adolescent";
            case "prime" -> "Prime";
            case "senior" -> "Senior";
            default -> "Adult";
        };
        return new PatchStyle(
                Value.of("Tamework/LinkedPanelIcons/LifeStage_" + stage + ".png"))
                .setColor(Value.of(lifecycleColor(lifecycle)));
    }

    record LifecycleDisplay(boolean visible, String stageText, String countdownText, String yieldTooltip) {
        static final LifecycleDisplay NONE = new LifecycleDisplay(false, "", "", "");
    }

    static void bindPortrait(UICommandBuilder commands, String card, LinkedNpcEntry entry, boolean compact) {
        LinkedNpcPanelPortraitBinder.bind(commands, card, entry);
        commands.set(card + " #Portrait.Style", Value.ref("TameworkLinkedNpcPanelCard.ui", compact ? "PortraitCompactStyle" : "PortraitStyle"));
        Anchor portraitAnchor = fixedAnchor(compact ? 30 : 39, compact ? 96 : 27, compact ? 48 : 92, compact ? 48 : 92);
        commands.setObject(card + " #Portrait.Anchor", portraitAnchor);
        commands.setObject(card + " #PortraitArt.Anchor", portraitAnchor);
        int activeTop = compact ? 56 : 96;
        boolean portrait = !entry.portraitIcon().isBlank();
        commands.setObject(card + " #StatusInactive.Anchor", fixedAnchor(
                activeTop, 48, portrait && compact ? 56 : 96, 20));
    }

    static Anchor fixedAnchor(int top, int left, int width, int height) {
        Anchor anchor = new Anchor();
        anchor.setTop(Value.of(top));
        anchor.setLeft(Value.of(left));
        anchor.setWidth(Value.of(width));
        anchor.setHeight(Value.of(height));
        return anchor;
    }

    private static Anchor buildCardAnchor(boolean compact) {
        Anchor anchor = new Anchor();
        anchor.setTop(Value.of(3));
        anchor.setLeft(Value.of(0));
        anchor.setRight(Value.of(0));
        anchor.setHeight(Value.of(compact ? 124 : NORMAL_CARD_HEIGHT));
        return anchor;
    }

    record CardBindingConfig(String linkedPanelCardUiPath,
                              String eventCommandId,
                              String linkCommandPrefix,
                              String unlinkCommandPrefix,
                              String removalMenuCommandPrefix,
                              String openGroupPickerCommandPrefix,
                             String toggleActiveCommandPrefix,
                             String toggleBreedingCommandPrefix,
                             String releaseCommandPrefix,
                             String cullCommandPrefix,
                             String respawnCommandPrefix,
                             String summonCommandPrefix,
                             String dismissCommandPrefix,
                             String locateCommandPrefix,
                             String recallCommandPrefix,
                             String setHomeCommandPrefix,
                             String returnHomeCommandPrefix,
                             String openTalentsCommandPrefix,
                             String bondedFlightToggleCommandPrefix,
                             boolean recallActionEnabled,
                             boolean ownerCommandFamilyRoster) {
        CardBindingConfig(String linkedPanelCardUiPath,
                           String eventCommandId,
                           String linkCommandPrefix,
                           String unlinkCommandPrefix,
                          String openGroupPickerCommandPrefix,
                          String toggleActiveCommandPrefix,
                          String toggleBreedingCommandPrefix,
                          String releaseCommandPrefix,
                          String cullCommandPrefix,
                          String respawnCommandPrefix,
                          String summonCommandPrefix,
                          String dismissCommandPrefix,
                          String locateCommandPrefix,
                          String recallCommandPrefix,
                          String setHomeCommandPrefix,
                          String returnHomeCommandPrefix,
                          String openTalentsCommandPrefix,
                          boolean recallActionEnabled,
                          boolean ownerCommandFamilyRoster) {
            this(linkedPanelCardUiPath, eventCommandId, linkCommandPrefix,
                    unlinkCommandPrefix,
                    CommandSelectionPageEventBinder.OPEN_REMOVAL_MENU_COMMAND_PREFIX,
                    openGroupPickerCommandPrefix,
                    toggleActiveCommandPrefix, toggleBreedingCommandPrefix,
                    releaseCommandPrefix, cullCommandPrefix, respawnCommandPrefix,
                    summonCommandPrefix, dismissCommandPrefix, locateCommandPrefix,
                    recallCommandPrefix, setHomeCommandPrefix,
                    returnHomeCommandPrefix, openTalentsCommandPrefix,
                    CommandSelectionPageEventBinder.BONDED_FLIGHT_TOGGLE_COMMAND_PREFIX,
                    recallActionEnabled, ownerCommandFamilyRoster);
        }
    }
}
