package com.alechilles.alecstamework.compat;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.entities.NPCEntity;
import java.util.UUID;
import javax.annotation.Nullable;

public final class HytaleNpcIdentity {
    private HytaleNpcIdentity() {
    }

    @Nullable
    public static UUID getUuid(@Nullable Ref<EntityStore> ref) {
        NPCEntity npc = entity(ref);
        return npc == null ? null : npc.getUuid();
    }

    @Nullable
    public static String getLegacyDisplayName(@Nullable Ref<EntityStore> ref) {
        NPCEntity npc = entity(ref);
        return npc == null ? null : npc.getLegacyDisplayName();
    }

    public static void setLegacyUuid(Holder<EntityStore> holder, UUID uuid) {
        NPCEntity npc = holder.getComponent(NPCEntity.getComponentType());
        if (npc != null) {
            npc.setLegacyUUID(uuid);
        }
    }

    @Nullable
    private static NPCEntity entity(@Nullable Ref<EntityStore> ref) {
        return ref == null || !ref.isValid() ? null
                : ref.getStore().getComponent(ref, NPCEntity.getComponentType());
    }
}
