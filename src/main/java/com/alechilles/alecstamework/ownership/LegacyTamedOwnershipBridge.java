package com.alechilles.alecstamework.ownership;

import com.alechilles.alecstamework.npc.progression.CompanionRoleIdResolver;
import com.alechilles.alecstamework.activity.ActivityRuntime;
import com.alechilles.alecstamework.npc.TamedStateResolver;
import com.alechilles.alecstamework.npc.components.TameworkOwnerComponent;
import com.alechilles.alecstamework.npc.components.TameworkTamedComponent;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.entity.UUIDComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Bridges legacy vanilla-tamed NPCs into Tamework ownership when mods are added mid-playthrough.
 *
 * <p>Callers invoke this bridge on the owning world thread. Adoption applies the released live
 * cap and owner component directly; no durable reservation or cross-world lookup participates.
 * A claim happens only when a player actually interacts with the NPC (an interaction action or a
 * command-item link); showing the interaction prompt never claims.
 */
public final class LegacyTamedOwnershipBridge {
    private LegacyTamedOwnershipBridge() {
    }

    /**
     * Claims ownership without a dependent continuation.
     */
    public static ClaimResult claimForPlayerIfEligible(Ref<EntityStore> npcRef,
                                                        Store<EntityStore> store,
                                                        Player player) {
        return claimForPlayerIfEligible(npcRef, store, player, null);
    }

    /**
     * Applies eligible legacy adoption and then invokes the optional continuation synchronously.
     */
    public static ClaimResult claimForPlayerIfEligible(Ref<EntityStore> npcRef,
                                                        Store<EntityStore> store,
                                                        Player player,
                                                        @Nullable ClaimContinuation continuation) {
        if (npcRef == null || store == null || !npcRef.isValid() || player == null) {
            return ClaimResult.none();
        }
        UUID playerId = player.getUuid();
        if (playerId == null || resolveNpcUuid(npcRef, store) == null) {
            return ClaimResult.none();
        }
        ComponentType<EntityStore, TameworkOwnerComponent> ownerType = TameworkOwnerComponent.getComponentType();
        if (ownerType == null) {
            return ClaimResult.none();
        }
        TameworkOwnerComponent existingOwner = store.getComponent(npcRef, ownerType);
        UUID existingOwnerId = existingOwner == null ? null : existingOwner.getOwnerId();
        String existingOwnerName = existingOwner == null ? null : existingOwner.getOwnerName();
        if (existingOwnerId != null) {
            return ClaimResult.resolved(existingOwnerId, existingOwnerName);
        }
        if (!TamedStateResolver.isTamed(npcRef, store)) {
            return ClaimResult.none();
        }
        OwnerPopulationCapService.Decision cap =
                OwnerPopulationCapService.evaluateAcquisition(store, playerId,
                        CompanionRoleIdResolver.resolveRoleId(npcRef, store));
        if (!cap.allowed()) {
            OwnerMessageUtil.sendAcquisitionDenied(player, cap);
            return ClaimResult.denied(cap.reason());
        }
        String ownerName = OwnerNameUtil.resolve(player);
        store.putComponent(
                npcRef,
                ownerType,
                new TameworkOwnerComponent(playerId, ownerName)
        );
        ensureTamedComponent(store, npcRef);
        ClaimResult result = ClaimResult.claimed(playerId, ownerName);
        publishClaimedTame(npcRef, store, playerId);
        invokeContinuation(continuation, npcRef, store, player, result);
        return result;
    }

    /**
     * Whether an interaction by a player would attempt a claim: a tamed NPC with an identity and
     * no owner. Read-only: it assigns nothing, checks no owner cap and sends nothing, so prompt
     * evaluation can call it for every nearby player. The cap is checked, and a refusal reported,
     * only by {@link #claimForPlayerIfEligible} on an actual interaction.
     */
    public static boolean isClaimableByInteraction(Ref<EntityStore> npcRef, Store<EntityStore> store) {
        if (npcRef == null || store == null || !npcRef.isValid() || resolveNpcUuid(npcRef, store) == null) {
            return false;
        }
        ComponentType<EntityStore, TameworkOwnerComponent> ownerType = TameworkOwnerComponent.getComponentType();
        if (ownerType == null) {
            return false;
        }
        TameworkOwnerComponent owner = store.getComponent(npcRef, ownerType);
        return (owner == null || owner.getOwnerId() == null) && TamedStateResolver.isTamed(npcRef, store);
    }

    /** Resolves owner metadata without mutating NPC state. */
    public static ClaimResult resolveOwner(Ref<EntityStore> npcRef, Store<EntityStore> store) {
        if (npcRef == null || store == null || !npcRef.isValid()) {
            return ClaimResult.none();
        }
        ComponentType<EntityStore, TameworkOwnerComponent> ownerType = TameworkOwnerComponent.getComponentType();
        if (ownerType == null) {
            return ClaimResult.none();
        }
        TameworkOwnerComponent owner = store.getComponent(npcRef, ownerType);
        return owner == null
                ? ClaimResult.none()
                : ClaimResult.resolved(owner.getOwnerId(), owner.getOwnerName());
    }

    @Nullable
    private static UUID resolveNpcUuid(Ref<EntityStore> npcRef, Store<EntityStore> store) {
        ComponentType<EntityStore, UUIDComponent> type = UUIDComponent.getComponentType();
        UUIDComponent uuid = type == null ? null : store.getComponent(npcRef, type);
        return uuid == null ? null : uuid.getUuid();
    }

    private static void ensureTamedComponent(Store<EntityStore> store, Ref<EntityStore> npcRef) {
        ComponentType<EntityStore, TameworkTamedComponent> tamedType = TameworkTamedComponent.getComponentType();
        if (tamedType == null) {
            return;
        }
        TameworkTamedComponent tamed = store.getComponent(npcRef, tamedType);
        if (tamed == null || !tamed.isTamed()) {
            store.putComponent(npcRef, tamedType, new TameworkTamedComponent(true));
        }
    }

    private static void publishClaimedTame(
            Ref<EntityStore> npcRef,
            Store<EntityStore> store,
            UUID ownerId
    ) {
        NPCComponent npc = NPCComponent.getComponentType() == null
                ? null
                : store.getComponent(npcRef, NPCComponent.getComponentType());
        publishClaimedTame(
                ownerId,
                resolveNpcUuid(npcRef, store),
                resolveRoleId(npc)
        );
    }

    @Nullable
    private static String resolveRoleId(@Nullable NPCComponent npc) {
        if (npc == null) {
            return null;
        }
        String roleId = npc.getRoleName();
        if (roleId != null && !roleId.isBlank()) {
            return roleId;
        }
        return npc.getRole() == null ? null : npc.getRole().getRoleName();
    }

    static void publishClaimedTame(
            UUID ownerId,
            UUID companionId,
            String roleId
    ) {
        ActivityRuntime.publishTame(
                UUID.randomUUID(), roleId, ownerId, companionId);
    }

    private static void invokeContinuation(
            @Nullable ClaimContinuation continuation,
            @Nonnull Ref<EntityStore> npcRef,
            @Nonnull Store<EntityStore> store,
            @Nonnull Player player,
            @Nonnull ClaimResult result
    ) {
        if (continuation == null) {
            return;
        }
        try {
            continuation.onApplied(new ClaimContext(npcRef, store, player, result));
        } catch (RuntimeException | LinkageError ignored) {
            // Optional consumers cannot roll back a completed owner assignment.
        }
    }

    /** Continuation invoked on the owning world thread after ownership applies. */
    @FunctionalInterface
    public interface ClaimContinuation {
        void onApplied(@Nonnull ClaimContext context);
    }

    /** Live world-thread context for ownership-dependent work. */
    public record ClaimContext(@Nonnull Ref<EntityStore> npcRef,
                               @Nonnull Store<EntityStore> store,
                               @Nullable Player player,
                               @Nonnull ClaimResult result) {
    }

    /** Owner resolution/adoption state. */
    public static final class ClaimResult {
        private final UUID ownerId;
        private final String ownerName;
        private final Status status;
        private final String reason;

        private ClaimResult(UUID ownerId, String ownerName, Status status, String reason) {
            this.ownerId = ownerId;
            this.ownerName = ownerName;
            this.status = status;
            this.reason = reason;
        }

        public UUID getOwnerId() {
            return ownerId;
        }

        public String getOwnerName() {
            return ownerName;
        }

        public boolean isClaimed() {
            return status == Status.CLAIMED;
        }

        public boolean isScheduled() {
            return status == Status.SCHEDULED;
        }

        public boolean isDenied() {
            return status == Status.DENIED;
        }

        public String getReason() {
            return reason;
        }

        public static ClaimResult none() {
            return new ClaimResult(null, null, Status.NONE, "legacy-adoption-not-applicable");
        }

        static ClaimResult resolved(UUID ownerId, String ownerName) {
            return new ClaimResult(ownerId, ownerName, Status.RESOLVED, "legacy-owner-resolved");
        }

        static ClaimResult claimed(UUID ownerId, String ownerName) {
            return new ClaimResult(ownerId, ownerName, Status.CLAIMED, "legacy-adoption-applied");
        }

        static ClaimResult denied(String reason) {
            return new ClaimResult(null, null, Status.DENIED, reason);
        }

        private enum Status {
            NONE,
            RESOLVED,
            SCHEDULED,
            CLAIMED,
            DENIED
        }
    }

}
