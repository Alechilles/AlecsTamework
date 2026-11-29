package com.alechilles.alecstamework.items;

import com.alechilles.alecstamework.companion.bonded.BondedCompanionNames;
import com.alechilles.alecstamework.companion.flow.ReleaseFlow;
import com.alechilles.alecstamework.companion.identity.ProfileId;
import com.alechilles.alecstamework.companion.index.LocationKind;
import com.alechilles.alecstamework.companion.item.CaptureItemFlows;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.companion.runtime.CompanionQueries;
import com.alechilles.alecstamework.config.assets.TwCommandItemConfig;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * Releases a companion through the companion index, then removes its loaded body on the body's
 * world thread. Runs on the releasing player's world thread.
 */
final class CommandOwnerReleaseService {
    private final CommandFeedbackService feedbackService;
    @Nullable private final ReleaseFlow releaseFlow;
    @Nullable private final CompanionQueries companions;
    @Nullable private final CommandPersistenceView persistenceView;
    private final CommandToolInventoryService inventory;
    private final CommandLinkMutationService links;
    private final CommandNpcNameResolver npcNames = new CommandNpcNameResolver();
    @Nullable private final CommandLinkedNpcInventoryRepairService inventoryRepair;
    /** Forgets a companion in a capture item; null until configured or without a ready index. */
    @Nullable private volatile CaptureItemFlows captureItemFlows;

    /**
     * A null flow or null queries means companion saving is paused (the module is not READY);
     * release is then refused, never done without a record (spec 10, 12.3).
     */
    CommandOwnerReleaseService(
            CommandFeedbackService feedbackService,
            @Nullable ReleaseFlow releaseFlow,
            @Nullable CompanionQueries companions,
            @Nullable CommandPersistenceView persistenceView,
            CommandToolInventoryService inventory,
            CommandLinkMutationService links,
            @Nullable CommandLinkedNpcInventoryRepairService inventoryRepair
    ) {
        this.feedbackService = feedbackService;
        this.releaseFlow = releaseFlow;
        this.companions = companions;
        this.persistenceView = persistenceView;
        this.inventory = inventory;
        this.links = links;
        this.inventoryRepair = inventoryRepair;
    }

    void useCaptureItemFlows(@Nullable CaptureItemFlows flows) {
        captureItemFlows = flows;
    }

    void release(Player player,
                 String toolId,
                 TwCommandItemConfig config,
                 UUID npcUuid) {
        release(player, toolId, config, npcUuid, false);
    }

    /**
     * Release, or with {@code forget} the panel's Forget for a companion in a capture item (spec
     * 8.14). Each refuses the other's records, so a stale confirmation never does the other action.
     */
    void release(Player player,
                 String toolId,
                 TwCommandItemConfig config,
                 UUID npcUuid,
                 boolean forget) {
        if (player == null || toolId == null || toolId.isBlank() || npcUuid == null) {
            return;
        }
        UUID ownerUuid = player.getUuid();
        if (ownerUuid == null) {
            return;
        }
        if (releaseFlow == null || companions == null) {
            warn(player, "tamework.ui.notifications.command.release.unavailable");
            return;
        }
        releaseRecord(player, ownerUuid, resolve(player, toolId, ownerUuid, npcUuid), forget);
    }

    /**
     * Releases a loaded companion from the companion card, which has no command item: the row is the body's uuid
     * and the record is found through the index. The caller has checked the viewer owns the live companion; the
     * release flow checks ownership again.
     */
    void releaseLoaded(Player player, UUID npcUuid) {
        if (player == null || npcUuid == null || player.getUuid() == null) {
            return;
        }
        if (releaseFlow == null || companions == null) {
            warn(player, "tamework.ui.notifications.command.release.unavailable");
            return;
        }
        UUID ownerUuid = player.getUuid();
        CompanionRecord record = new CommandOwnedPanelRecordSource(companions)
                .profileForRow(ownerUuid, npcUuid, List.of()).map(ProfileId::value)
                .map(companions::get).orElse(null);
        releaseRecord(player, ownerUuid, record, false);
    }

    private void releaseRecord(Player player, UUID ownerUuid, @Nullable CompanionRecord record, boolean forget) {
        // Bonded companions are released through their own flow, never by a generic tool.
        if (record == null || record.bonded()) {
            warn(player, "tamework.ui.notifications.command.release.unavailable");
            return;
        }
        if (forget != (record.location().kind() == LocationKind.ITEM)) {
            warn(player, "tamework.ui.notifications.command.release.unavailable");
            return;
        }
        if (forget) {
            forget(player, ownerUuid, record);
            return;
        }
        UUID bodyUuid = record.currentNpcUuid();
        ReleaseFlow.Outcome outcome = releaseFlow.release(record.profileId(), ownerUuid);
        switch (outcome.result()) {
            case NOT_OWNER -> warn(player, "tamework.ui.notifications.command.release.ownedNearbyOnly");
            case NOT_FOUND, NOT_RELEASABLE -> warn(player, "tamework.ui.notifications.command.release.unavailable");
            case RELEASED -> {
                if (outcome.body() != null && bodyUuid != null) {
                    ReleasedBodyRemoval.removeOnBodyWorld(outcome.body(), bodyUuid);
                }
                if (inventoryRepair != null) {
                    inventoryRepair.canonicalize(player);
                }
                feedbackService.showSuccessKey(player, "tamework.ui.notifications.command.release.success",
                        displayName(player, record));
            }
        }
    }

    /**
     * The panel's Forget for a companion in a capture item (spec 8.14): the record becomes a
     * FORGOTTEN tombstone, the owner's slot is freed and any surviving copy of the item turns empty.
     */
    private void forget(Player player, UUID ownerUuid, CompanionRecord record) {
        CaptureItemFlows flows = captureItemFlows;
        if (flows == null) {
            warn(player, "tamework.ui.notifications.command.release.unavailable");
            return;
        }
        switch (flows.forget(record.profileId(), ownerUuid)) {
            case FORGOTTEN -> feedbackService.showSuccessKey(player,
                    "tamework.ui.notifications.command.forget.success", displayName(player, record));
            case NOT_OWNER -> warn(player, "tamework.ui.notifications.command.release.ownedNearbyOnly");
            case NOT_FOUND, NOT_IN_ITEM -> warn(player, "tamework.ui.notifications.command.release.unavailable");
        }
    }

    /** The companion's name, else its species in the player's language, as its panel card shows it. */
    private String displayName(Player player, CompanionRecord record) {
        String nameKey = record.summary().nameKey();
        String species = npcNames.resolveRoleDisplayName(record.roleId(), nameKey);
        String language = player.getPlayerRef() == null ? null : player.getPlayerRef().getLanguage();
        return BondedCompanionNames.displayName(record.displayName(), species, nameKey, record.roleId(), language);
    }

    /**
     * Resolves a panel row as owned actions do. Rows carry the loaded NPC uuid, a derived
     * presentation uuid or an old NPC uuid for a companion without a body; the item's link
     * records then the view's profile and alias lookup cover the rest.
     */
    @Nullable
    private CompanionRecord resolve(Player player, String toolId, UUID ownerUuid, UUID rowId) {
        ItemStack stack = inventory.findToolStack(player, toolId);
        List<LinkedNpcRecord> linked = stack == null ? List.of() : links.readLinkedNpcRecords(stack);
        Optional<UUID> profileId = new CommandOwnedPanelRecordSource(companions)
                .profileForRow(ownerUuid, rowId, linked).map(ProfileId::value);
        if (profileId.isEmpty() && persistenceView != null) {
            LinkedNpcRecord row = linked.stream().filter(r -> rowId.equals(r.npcUuid)).findFirst()
                    .orElseGet(() -> new LinkedNpcRecord(rowId, null, null, null, null, null));
            profileId = persistenceView.find(row).map(profile -> profile.profileId().value());
        }
        return profileId.map(companions::get).orElse(null);
    }

    private void warn(Player player, String key) {
        feedbackService.showWarningKey(player, key);
    }
}
