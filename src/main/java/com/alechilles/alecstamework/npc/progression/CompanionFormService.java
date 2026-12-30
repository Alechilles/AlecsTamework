package com.alechilles.alecstamework.npc.progression;

import com.alechilles.alecstamework.npc.components.TameworkAttachmentsComponent;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Finishes the body of a companion that came back in another role. World thread, between ticks. */
public final class CompanionFormService {
    private CompanionFormService() {
    }

    /**
     * Gives a body that was added with its old model the model of its role. The engine does this itself for a
     * loaded NPC ({@code RoleChangeSystem}), but not for one that is loaded with another role than it was saved in.
     */
    public static void show(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store) {
        NPCComponent npc = store.getComponent(ref, NPCComponent.getComponentType());
        String appearance = npc == null || npc.getRole() == null ? null : npc.getRole().getAppearanceName();
        if (appearance == null || appearance.isEmpty() || !NPCComponent.setAppearance(ref, appearance, store)) {
            throw new IllegalStateException("Role " + (npc == null ? null : npc.getRoleName()) + " has no usable model");
        }
    }

    /**
     * Fits what the companion carries to the new model and role.
     *
     * @param saved         {@link #savedAttachments} from before the body was added; the load has already filtered
     *                      the component by what the old model supports
     * @param healthPercent the health to give it, or null to leave its health alone
     */
    public static void settle(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store,
                              @Nullable TameworkAttachmentsComponent saved, @Nullable Double healthPercent) {
        ComponentType<EntityStore, TameworkAttachmentsComponent> type = TameworkAttachmentsComponent.getComponentType();
        if (saved != null) {
            store.putComponent(ref, type, saved);
        }
        if (store.getComponent(ref, type) != null) {
            CompanionAttachmentStateService.seedStoredAttachmentsOnLoad(ref, store, false);
        }
        CompanionStatModifierService.applyTraitModifiers(ref, store);
        CompanionHealthStateService.applyStoredHealthPercent(ref, store, healthPercent);
    }

    /** A copy of the look the companion was saved with, or null when it has none. */
    @Nullable
    public static TameworkAttachmentsComponent savedAttachments(@Nullable TameworkAttachmentsComponent component) {
        return component == null ? null : (TameworkAttachmentsComponent) component.clone();
    }
}
