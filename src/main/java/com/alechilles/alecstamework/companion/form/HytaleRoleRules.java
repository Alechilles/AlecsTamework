package com.alechilles.alecstamework.companion.form;

import com.alechilles.alecstamework.companion.leveling.CompanionLevelingUpdates;
import com.alechilles.alecstamework.config.assets.TwDynamicIconConfig;
import com.alechilles.alecstamework.config.assets.TwLevelingConfig;
import com.alechilles.alecstamework.config.assets.TwTalentConfig;
import com.alechilles.alecstamework.localization.RoleNameResolver;
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.asset.builder.Builder;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.util.expression.ExecutionContext;
import com.hypixel.hytale.server.npc.util.expression.Scope;
import com.hypixel.hytale.server.spawning.ISpawnableWithModel;
import java.util.Map;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** Reads roles from the loaded role builders and Tamework configs, without a body. Any thread. */
public final class HytaleRoleRules implements CompanionRoleUpdates.Rules {
    /**
     * A stored companion with a role the engine cannot load would never come back, so a role passes only when it is
     * loaded, valid and spawnable, and names a model that exists.
     */
    @Override
    @Nullable
    public CompanionRoleUpdates.Form form(@Nonnull String roleId) {
        NPCPlugin plugin = NPCPlugin.get();
        int index = plugin == null ? -1 : plugin.getIndex(roleId);
        Builder<Role> builder = index < 0 ? null : plugin.tryGetCachedValidRole(index);
        if (builder == null || !builder.isSpawnable() || !(builder instanceof ISpawnableWithModel spawnable)) {
            return null;
        }
        String modelId;
        String nameKey;
        try {
            ExecutionContext context = new ExecutionContext(spawnable.createExecutionScope());
            Scope modifiers = spawnable.createModifierScope(context);
            modelId = spawnable.getSpawnModelName(context, modifiers);
            nameKey = spawnable.getNameTranslationKey(context, modifiers);
        } catch (RuntimeException unreadable) {
            return null;
        }
        ModelAsset model = modelId == null || modelId.isBlank() ? null : ModelAsset.getAssetMap().getAsset(modelId);
        if (model == null) {
            return null;
        }
        String icon = TwDynamicIconConfig.resolveIcon(roleId, Map.of());
        return new CompanionRoleUpdates.Form(plugin.getName(index),
                nameKey == null || nameKey.isBlank() ? RoleNameResolver.defaultRoleNameKey(roleId) : nameKey,
                icon != null ? icon : model.getIcon());
    }

    @Override
    @Nullable
    public TwLevelingConfig leveling(@Nonnull String roleId) {
        return CompanionLevelingUpdates.enabledConfig(roleId);
    }

    @Override
    @Nullable
    public TwTalentConfig talents(@Nonnull String roleId) {
        return CompanionLevelingUpdates.enabledTree(roleId);
    }
}
