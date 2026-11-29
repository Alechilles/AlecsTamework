package com.alechilles.alecstamework.ui;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnedCompanionAbandonPresentationTest {
    /** Owned unlinked cards expose offscreen actions without pretending to be linked. */
    @Test void ownedAnimalsOfferLocateIncludingCapturedAndCoopedWithoutLinkControls() {
        var owned = entry(false).withOwnedActions();
        var commands = render(owned, false);
        assertValue(commands, "RecallButton.Visible", "true");
        assertValue(commands, "LocateButton.Visible", "true");
        assertValue(commands, "SetHomeButton.Visible", "false");
        assertValue(render(entry(false), false), "RecallButton.Visible", "false");
        // An owned captured companion is recalled from its snapshot (spec 8.14).
        assertValue(render(entry(true).withOwnedActions(), false), "RecallButton.Visible", "true");
        assertValue(render(entry(true).withOwnedActions(), false), "LocateButton.Visible", "true");
        var cooped = render(entry(false, false, false, 0L, true).withOwnedActions(), false);
        assertValue(cooped, "LocateButton.Visible", "true");
        // Its coop may be gone, so it is recalled and released like a companion that is nowhere.
        assertValue(cooped, "RecallButton.Visible", "true");
        var coopedMenu = render(entry(false, false, false, 0L, true).withOwnedActions(), true);
        assertValue(coopedMenu, "ReleaseButton.Visible", "true");
        assertValue(coopedMenu, "ReleaseButton.Text", "Release");
        assertValue(coopedMenu, "CullButton.Visible", "false");
    }

    @Test void ownedRevivalAndRecoveryRespectCooldownAndManagedAuthority() {
        assertValue(render(entry(false, true, false, 0).withOwnedActions(), false),
                "RespawnButton.Visible", "true");
        assertValue(render(entry(false, false, true, 0).withOwnedActions(), false),
                "RespawnButton.Visible", "true");
        assertValue(render(entry(false, true, false, 1000).withOwnedActions(), false),
                "RespawnButton.Visible", "false");
        UICommandBuilder commands = new UICommandBuilder();
        LinkedNpcPanelCardBinder.bind(commands, new UIEventBuilder(), 0,
                entry(false, true, false, 0).withOwnedActions(), false, false,
                LinkedNpcPanelCardBindingFactory.create(true, false), "en-US",
                CommandPanelFeaturePresentation.readOnlyManaged());
        assertValue(commands, "RespawnButton.Visible", "false");
    }
    /** The removal menu exposes ownership-safe actions without inventing a link. */
    @Test
    void unloadedUnlinkedAnimalShowsReleaseAndDisabledUnlinkAfterOpeningRemovalMenu() {
        var entry = entry(false);
        var initial = render(entry, false);
        assertValue(initial, "RemoveButton.Visible", "true");
        assertValue(initial, "ReleaseButton.Visible", "false");
        var menu = render(entry, true);
        assertValue(menu, "ReleaseButton.Visible", "true");
        assertValue(menu, "ReleaseButton.Text", "Release");
        assertValue(menu, "ReleaseButtonDisabled.Visible", "false");
        assertValue(menu, "UnlinkButton.Visible", "false");
        assertValue(menu, "UnlinkButtonDisabled.Visible", "true");
        assertValue(menu, "CullButton.Visible", "false");
        assertValue(menu, "LinkButton.Visible", "false");
    }

    /** Capture storage must be released through its own lifecycle before owner release. */
    @Test
    void capturedUnlinkedAnimalShowsDisabledRelease() {
        UICommandBuilder commands = render(entry(true), true);
        assertValue(commands, "ReleaseButton.Visible", "false");
        assertValue(commands, "ReleaseButtonDisabled.Visible", "true");
    }

    /** An owned companion in a capture item is forgotten through the release slot (spec 8.14). */
    @Test
    void ownedCapturedAnimalOffersForgetInTheRemovalMenu() {
        UICommandBuilder commands = render(entry(true).withOwnedActions(), true);
        assertValue(commands, "ReleaseButton.Visible", "true");
        assertValue(commands, "ReleaseButton.Text", "Forget");
        assertValue(commands, "ReleaseButtonDisabled.Visible", "false");
    }

    /** Generic items must not release a companion governed by a managed roster. */
    @Test
    void managedAnimalDoesNotOfferGenericAbandon() {
        UICommandBuilder commands = new UICommandBuilder();
        LinkedNpcPanelCardBinder.bind(commands, new UIEventBuilder(), 0, entry(false),
                false, true, LinkedNpcPanelCardBindingFactory.create(true, false), "en-US",
                CommandPanelFeaturePresentation.readOnlyManaged());
        assertValue(commands, "RemoveButton.Visible", "false");
        assertValue(commands, "ReleaseButton.Visible", "false");
        assertValue(commands, "RosterSummonButton.Visible", "false");
    }

    @Test
    void loadedLinkedAnimalOffersEveryEligibleRemovalActionFromTheMenu() {
        LinkedNpcEntry entry = new LinkedNpcEntry(UUID.randomUUID(), "Cow", 0, 0,
                0, 0, null, 0, 0, 0, 0, true, false, false, false, false,
                false, 0L, LinkedNpcTraitIndicator.EMPTY);
        UICommandBuilder commands = new UICommandBuilder();
        UIEventBuilder events = new UIEventBuilder();

        LinkedNpcPanelCardBinder.bind(commands, events, 0, entry, false, true,
                LinkedNpcPanelCardBindingFactory.create(true, false), "en-US");

        assertValue(commands, "ReleaseButton.Visible", "true");
        assertValue(commands, "UnlinkButton.Visible", "true");
        assertValue(commands, "CullButton.Visible", "true");
        assertTrue(Arrays.stream(events.getEvents()).anyMatch(event ->
                "#TameworkLinkedPanelList[0] #RemoveButton".equals(event.selector)
                        && event.data.contains("__removal_menu__:" + entry.npcUuid())));
        assertTrue(Arrays.stream(events.getEvents()).noneMatch(event ->
                "#TameworkLinkedPanelList[0] #RemoveButton".equals(event.selector)
                        && event.data.contains("__unlink__:")));
    }

    private static LinkedNpcEntry entry(boolean captured) {
        return entry(captured, false, false, 0L);
    }

    private static LinkedNpcEntry entry(boolean captured, boolean dead, boolean lost, long cooldown) {
        return entry(captured, dead, lost, cooldown, false);
    }

    private static LinkedNpcEntry entry(boolean captured, boolean dead, boolean lost, long cooldown, boolean cooped) {
        return new LinkedNpcEntry(UUID.randomUUID(), "Cow", 0, 0, 0, 0, 0, null,
                0, 0, 0, 0, false, false, dead, captured, cooped, lost, cooldown,
                null, null, null, LinkedNpcTraitIndicator.EMPTY,
                false, false, false, false, false, true,
                "Cow", "Cow", null, null, null, false, false, 0L, 0.0, false);
    }

    private static UICommandBuilder render(LinkedNpcEntry entry, boolean confirm) {
        UICommandBuilder commands = new UICommandBuilder();
        var snapshot = LinkedNpcEntrySnapshotMapper.build(java.util.List.of(entry))[0];
        LinkedNpcPanelCardBinder.bind(commands, new UIEventBuilder(), 0, snapshot,
                false, confirm, LinkedNpcPanelCardBindingFactory.create(true, false), "en-US");
        return commands;
    }

    private static void assertValue(UICommandBuilder commands, String suffix, String value) {
        String selector = "#TameworkLinkedPanelList[0] #" + suffix;
        assertTrue(Arrays.stream(commands.getCommands()).anyMatch(command ->
                selector.equals(command.selector) && command.data.contains(value)), selector);
    }
}
