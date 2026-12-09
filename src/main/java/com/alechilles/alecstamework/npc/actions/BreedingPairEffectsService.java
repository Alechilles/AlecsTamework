package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.npc.compat.NpcSupportAccess;
import com.alechilles.alecstamework.Tamework;
import com.alechilles.alecstamework.npc.components.TameworkBreedingComponent;
import com.alechilles.alecstamework.npc.components.TameworkHookComponent;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.npc.role.Role;
import com.hypixel.hytale.server.npc.role.support.MarkedEntitySupport;
import com.hypixel.hytale.server.npc.role.support.StateSupport;
import java.util.UUID;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;

/**
 * Applies the parent cooldowns and the approach movement for a live pairing. A pairing that will
 * birth a litter only moves the parents; their cooldowns start once a baby is born.
 */
final class BreedingPairEffectsService {
    private static final String PAIR_HOOK_ID = "Tamework.Breeding.Pair.Start";
    private static final String PAIR_STATE = "BreedPair";
    private static final String LOCKED_TARGET_SLOT = "LockedTarget";
    private static final double APPROACH_SPACING = 0.45;

    private final BreedingCooldownService cooldownService = new BreedingCooldownService();

    boolean apply(@Nonnull EffectContext context) {
        applyCooldowns(context);
        moveParents(context.sourceRef(), context.sourceNpc(), context.partnerRef(), context.partnerNpc(),
                context.store(), context.commandBuffer());
        return true;
    }

    void applyCooldowns(@Nonnull EffectContext context) {
        cooldownService.applyParentCooldown(
                context.sourceRef(), context.sourceBreeding(), context.sourceNpc(),
                npcUuid(context.partnerRef(), context.store()), context.sourceCooldown().durationMs(), context.nowMs(),
                context.happinessUpdatedAtMs(), context.store(), context.commandBuffer()
        );
        cooldownService.applyParentCooldown(
                context.partnerRef(), context.partnerBreeding(), context.partnerNpc(),
                npcUuid(context.sourceRef(), context.store()), context.partnerCooldown().durationMs(), context.nowMs(),
                context.happinessUpdatedAtMs(), context.store(), context.commandBuffer()
        );
        logCooldown(npcUuid(context.sourceRef(), context.store()), context.sourceOwner(), context.sourceCooldown());
        logCooldown(npcUuid(context.partnerRef(), context.store()), context.partnerOwner(), context.partnerCooldown());
    }

    void moveParents(@Nonnull Ref<EntityStore> sourceRef,
                     @Nonnull NPCComponent sourceNpc,
                     @Nonnull Ref<EntityStore> partnerRef,
                     @Nonnull NPCComponent partnerNpc,
                     @Nonnull Store<EntityStore> store,
                     @Nullable CommandBuffer<EntityStore> commandBuffer) {
        TransformComponent sourceTransform = transform(sourceRef, store);
        TransformComponent partnerTransform = transform(partnerRef, store);
        if (sourceTransform == null || partnerTransform == null) {
            return;
        }
        PairingTargets targets = pairingTargets(sourceTransform, partnerTransform);
        setLookTarget(sourceNpc, sourceRef, partnerRef, store);
        setLookTarget(partnerNpc, partnerRef, sourceRef, store);
        moveParent(sourceNpc, sourceRef, targets.source(), store, commandBuffer);
        moveParent(partnerNpc, partnerRef, targets.partner(), store, commandBuffer);
    }

    private void setLookTarget(NPCComponent npc,
                               Ref<EntityStore> npcRef,
                               Ref<EntityStore> target,
                               Store<EntityStore> store) {
        Role role = npc.getRole();
        MarkedEntitySupport markedEntitySupport = NpcSupportAccess.markedEntity(role, npcRef, store);
        if (role != null && markedEntitySupport != null) {
            markedEntitySupport.setMarkedEntity(LOCKED_TARGET_SLOT, target);
        }
    }

    private void moveParent(NPCComponent npc,
                            Ref<EntityStore> ref,
                            Vector3d target,
                            Store<EntityStore> store,
                            @Nullable CommandBuffer<EntityStore> commandBuffer) {
        if (!applyPairHook(npc, ref, target, store, commandBuffer)) {
            npc.moveTo(ref, target.x, target.y, target.z, store);
        }
    }

    private boolean applyPairHook(NPCComponent npc,
                                  Ref<EntityStore> ref,
                                  Vector3d target,
                                  Store<EntityStore> store,
                                  @Nullable CommandBuffer<EntityStore> commandBuffer) {
        Role role = npc.getRole();
        StateSupport stateSupport = NpcSupportAccess.state(role, ref, store);
        if (role == null || stateSupport == null || stateSupport.getStateHelper() == null
                || stateSupport.getStateHelper().getStateIndex(PAIR_STATE) == StateSupport.NO_STATE) {
            return false;
        }
        ComponentType<EntityStore, TameworkHookComponent> type = TameworkHookComponent.getComponentType();
        if (type == null) {
            return false;
        }
        putComponent(ref, store, commandBuffer, type, new TameworkHookComponent(
                PAIR_HOOK_ID, null, null, null, System.currentTimeMillis(), true, target
        ));
        return true;
    }

    private PairingTargets pairingTargets(TransformComponent source, TransformComponent partner) {
        Vector3d a = source.getPosition();
        Vector3d b = partner.getPosition();
        double y = Math.max(a.y, b.y);
        Vector3d midpoint = new Vector3d((a.x + b.x) * 0.5, y, (a.z + b.z) * 0.5);
        Vector3d axis = new Vector3d(b).sub(a);
        if (axis.lengthSquared() <= 0.00001) {
            return new PairingTargets(
                    new Vector3d(midpoint.x - APPROACH_SPACING, y, midpoint.z),
                    new Vector3d(midpoint.x + APPROACH_SPACING, y, midpoint.z)
            );
        }
        axis.normalize();
        return new PairingTargets(
                new Vector3d(midpoint.x - axis.x * APPROACH_SPACING, y, midpoint.z - axis.z * APPROACH_SPACING),
                new Vector3d(midpoint.x + axis.x * APPROACH_SPACING, y, midpoint.z + axis.z * APPROACH_SPACING)
        );
    }

    @Nullable
    private TransformComponent transform(Ref<EntityStore> ref, Store<EntityStore> store) {
        return ref != null && ref.isValid()
                ? store.getComponent(ref, TransformComponent.getComponentType())
                : null;
    }

    private <T extends Component<EntityStore>> void putComponent(
            Ref<EntityStore> ref,
            Store<EntityStore> store,
            @Nullable CommandBuffer<EntityStore> commandBuffer,
            ComponentType<EntityStore, T> type,
            T value) {
        if (commandBuffer != null) {
            commandBuffer.putComponent(ref, type, value);
        } else {
            store.putComponent(ref, type, value);
        }
    }

    private void logCooldown(@Nullable UUID npcUuid,
                             BreedingOffspringProgressionService.OwnerSnapshot owner,
                             BreedingParentCooldownResolver.ResolvedCooldown cooldown) {
        Tamework plugin = Tamework.getInstance();
        if (plugin == null || plugin.getLogger() == null || !plugin.isDebugBreedingEnabled()) {
            return;
        }
        plugin.getLogger().at(Level.INFO).log(String.format(
                "Breeding cooldown applied: npc=%s owner=%s basis=%s base=%ds random=%ds traitMult=%.3f gameMs=%d.",
                npcUuid, owner.ownerId(), cooldown.basis(), cooldown.baseSeconds(),
                cooldown.randomDelaySeconds(), cooldown.traitMultiplier(), cooldown.durationMs()
        ));
    }

    @Nullable
    private static UUID npcUuid(@Nullable Ref<EntityStore> ref, @Nonnull Store<EntityStore> store) {
        if (ref == null || !ref.isValid()) {
            return null;
        }
        UUIDComponent component = store.getComponent(ref, UUIDComponent.getComponentType());
        return component == null ? null : component.getUuid();
    }

    record EffectContext(
            Ref<EntityStore> sourceRef,
            NPCComponent sourceNpc,
            TameworkBreedingComponent sourceBreeding,
            Ref<EntityStore> partnerRef,
            NPCComponent partnerNpc,
            TameworkBreedingComponent partnerBreeding,
            BreedingParentCooldownResolver.ResolvedCooldown sourceCooldown,
            BreedingParentCooldownResolver.ResolvedCooldown partnerCooldown,
            BreedingOffspringProgressionService.OwnerSnapshot sourceOwner,
            BreedingOffspringProgressionService.OwnerSnapshot partnerOwner,
            long nowMs,
            long happinessUpdatedAtMs,
            Store<EntityStore> store,
            @Nullable CommandBuffer<EntityStore> commandBuffer) {
    }

    private record PairingTargets(Vector3d source, Vector3d partner) {
    }
}
