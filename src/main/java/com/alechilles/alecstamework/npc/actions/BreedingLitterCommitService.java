package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.alechilles.alecstamework.npc.components.TameworkBreedingComponent;
import com.alechilles.alecstamework.npc.progression.BreedingTimeService;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Applies the pairing effects and cooldowns to both parents of a litter. Parents of a litter that
 * will be born only approach each other at pairing; their cooldowns start once a baby is born, so
 * a birth blocked by a population cap costs them nothing.
 */
final class BreedingLitterCommitService {
    private final BreedingParentCooldownResolver cooldowns =
            new BreedingParentCooldownResolver();
    private final BreedingPairEffectsService effects =
            new BreedingPairEffectsService();

    /** Cooldowns and approach for a pairing that rolled no offspring. */
    boolean applyPairEffects(
            BreedingPairCandidate candidate,
            @Nullable TwBreedingConfig config,
            @Nullable CommandBuffer<EntityStore> commandBuffer
    ) {
        long now = BreedingTimeService.resolveCurrentTimeMs(
                candidate.store()
        );
        BreedingParentCooldownResolver.ResolvedCooldown source =
                cooldowns.resolve(
                        config,
                        candidate.sourceRef(),
                        candidate.store()
                );
        BreedingParentCooldownResolver.ResolvedCooldown partner =
                cooldowns.resolve(
                        config,
                        candidate.partnerRef(),
                        candidate.store()
                );
        return effects.apply(new BreedingPairEffectsService.EffectContext(
                candidate.sourceRef(),
                candidate.sourceNpc(),
                candidate.sourceBreeding(),
                candidate.partnerRef(),
                candidate.partnerNpc(),
                candidate.partnerBreeding(),
                source,
                partner,
                candidate.sourceOwner(),
                candidate.partnerOwner(),
                now,
                System.currentTimeMillis(),
                candidate.store(),
                commandBuffer
        ));
    }

    /** Moves both parents together for a litter that will be born after the pairing animation. */
    void startPairing(
            BreedingPairCandidate candidate,
            @Nullable CommandBuffer<EntityStore> commandBuffer
    ) {
        effects.moveParents(
                candidate.sourceRef(),
                candidate.sourceNpc(),
                candidate.partnerRef(),
                candidate.partnerNpc(),
                candidate.store(),
                commandBuffer
        );
    }

    /**
     * Starts both parents' cooldowns once their litter has at least one live baby. Runs in the
     * world task that spawned the litter, so it writes to the store directly.
     */
    void applyBirthCooldowns(
            @Nonnull Ref<EntityStore> parentA,
            @Nonnull Ref<EntityStore> parentB,
            @Nonnull Store<EntityStore> store,
            @Nullable TwBreedingConfig config,
            @Nonnull BreedingOffspringProgressionService.OwnerSnapshot parentAOwner,
            @Nonnull BreedingOffspringProgressionService.OwnerSnapshot parentBOwner
    ) {
        ComponentType<EntityStore, TameworkBreedingComponent> type =
                TameworkBreedingComponent.getComponentType();
        if (type == null || !parentA.isValid() || !parentB.isValid()) {
            return;
        }
        NPCComponent npcA = store.getComponent(parentA, NPCComponent.getComponentType());
        NPCComponent npcB = store.getComponent(parentB, NPCComponent.getComponentType());
        TameworkBreedingComponent breedingA = store.getComponent(parentA, type);
        TameworkBreedingComponent breedingB = store.getComponent(parentB, type);
        if (npcA == null || npcB == null || breedingA == null || breedingB == null) {
            return;
        }
        effects.applyCooldowns(new BreedingPairEffectsService.EffectContext(
                parentA,
                npcA,
                breedingA,
                parentB,
                npcB,
                breedingB,
                cooldowns.resolve(config, parentA, store),
                cooldowns.resolve(config, parentB, store),
                parentAOwner,
                parentBOwner,
                BreedingTimeService.resolveCurrentTimeMs(store),
                System.currentTimeMillis(),
                store,
                null
        ));
    }
}
