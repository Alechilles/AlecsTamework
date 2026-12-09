package com.alechilles.alecstamework.npc.actions;

import com.alechilles.alecstamework.companion.index.CompanionLocation;
import com.alechilles.alecstamework.companion.index.CompanionRecord;
import com.alechilles.alecstamework.config.assets.TwBreedingConfig;
import com.alechilles.alecstamework.ownership.OwnerPopulationCapService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import org.joml.Vector3d;

/**
 * Checks a planned litter against its owners' owned, deployed and population-group caps, and the
 * admission provider of a managed role, as a whole (spec 8.11). Pairing checks it before the
 * parents walk together, and the birth checks it again before any child spawns. Only children
 * that will be tamed with an owner count, as only they get a companion record.
 */
final class BreedingLitterOwnerAdmission {
    private BreedingLitterOwnerAdmission() {
    }

    /** The first owner's refusal for the first {@code count} children, or null when all are admitted. */
    @Nullable
    static Refusal refusal(
            @Nullable String worldName,
            @Nonnull Vector3d at,
            @Nullable TwBreedingConfig config,
            @Nonnull BreedingPairContext context,
            @Nonnull List<BreedingResolvedSpawnRole> roles,
            int count
    ) {
        if (count <= 0 || worldName == null || worldName.isBlank()) {
            return null;
        }
        Map<UUID, List<CompanionRecord>> candidatesByOwner = new LinkedHashMap<>();
        for (int index = 0; index < Math.min(count, roles.size()); index++) {
            BreedingResolvedSpawnRole role = roles.get(index);
            UUID owner = role == null ? null : litterOwner(config, role, context);
            if (owner == null) {
                continue;
            }
            candidatesByOwner.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(
                    CompanionRecord.builder(
                                    UUID.randomUUID(), role.roleId(),
                                    CompanionLocation.live(worldName, at.x, at.y, at.z))
                            .ownerUuid(owner).homeWorld(worldName).build()
            );
        }
        for (Map.Entry<UUID, List<CompanionRecord>> entry : candidatesByOwner.entrySet()) {
            OwnerPopulationCapService.Decision decision =
                    OwnerPopulationCapService.evaluateBatch(entry.getKey(), entry.getValue());
            if (!decision.allowed()) {
                return new Refusal(entry.getKey(), decision);
            }
        }
        return null;
    }

    /** The owner a child of {@code role} will be tamed for, or null when it will get no companion record. */
    @Nullable
    private static UUID litterOwner(
            @Nullable TwBreedingConfig config,
            @Nonnull BreedingResolvedSpawnRole role,
            @Nonnull BreedingPairContext context
    ) {
        TwBreedingConfig.InheritanceSettings inheritance = config == null
                ? null
                : config.resolveInheritance(role.roleId());
        boolean tamed = (inheritance == null || inheritance.isInheritTamed())
                && (context.parentATamed() || context.parentBTamed());
        return tamed
                ? BreedingInheritedOwnerResolver.resolve(
                        config, role.roleId(), context.parentAOwner(), context.parentBOwner()).ownerId()
                : null;
    }

    record Refusal(@Nonnull UUID ownerId, @Nonnull OwnerPopulationCapService.Decision decision) {
    }
}
