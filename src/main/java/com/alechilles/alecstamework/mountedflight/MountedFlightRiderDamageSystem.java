package com.alechilles.alecstamework.mountedflight;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemGroupDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Makes the rider the attacker for damage dealt by the NPC they are flying.
 *
 * <p>A flight ability runs as the NPC's own attack, so its damage names the NPC. The rider chose
 * the attack, so the rules for player damage have to apply to it: the world's PvP setting, owner
 * and claim protection, and kill credit. This runs between the gather and filter phases, before
 * any filter reads the source. Damage the mount would deal to its own rider is cancelled.</p>
 */
public final class MountedFlightRiderDamageSystem extends DamageEventSystem {
    private final ComponentType<EntityStore, MountedFlightSourceComponent> sourceType;
    private final Set<Dependency<EntityStore>> dependencies;

    public MountedFlightRiderDamageSystem(@Nonnull ComponentType<EntityStore, MountedFlightSourceComponent> sourceType) {
        this.sourceType = sourceType;
        this.dependencies = Set.of(
                new SystemGroupDependency<>(Order.AFTER, DamageModule.get().getGatherDamageGroup()),
                new SystemGroupDependency<>(Order.BEFORE, DamageModule.get().getFilterDamageGroup()));
    }

    @Nonnull
    @Override
    public Set<Dependency<EntityStore>> getDependencies() {
        return dependencies;
    }

    @Nonnull
    @Override
    public Query<EntityStore> getQuery() {
        return Query.any();
    }

    @Override
    public void handle(int index,
                       @Nonnull ArchetypeChunk<EntityStore> chunk,
                       @Nonnull Store<EntityStore> store,
                       @Nonnull CommandBuffer<EntityStore> commandBuffer,
                       @Nonnull Damage damage) {
        if (damage.isCancelled() || !(damage.getSource() instanceof Damage.EntitySource attacker)) {
            return;
        }
        Ref<EntityStore> mountRef = attacker.getRef();
        // An effect's source can outlive a world change and point into another world's store.
        // Only a mount in this world can be flying here, so skip it instead of crashing the world.
        if (mountRef == null || !mountRef.isValid() || mountRef.getStore() != store) {
            return;
        }
        MountedFlightSourceComponent source = commandBuffer.getComponent(mountRef, sourceType);
        if (source == null || source.getPhase() != MountedFlightMountPhase.ACTIVE
                || !source.getFlightBody().mounted) {
            return;
        }
        Ref<EntityStore> riderRef = resolveRider(source, store);
        if (riderRef == null) {
            return;
        }
        if (riderRef.equals(chunk.getReferenceTo(index))) {
            damage.setCancelled(true);
            return;
        }
        Damage.Source credited = withAttacker(attacker, riderRef);
        if (credited != null) {
            damage.setSource(credited);
        }
    }

    /**
     * The same kind of source with {@code attacker} as the entity that dealt it, or null for a
     * kind this does not know how to copy.
     */
    @Nullable
    static Damage.Source withAttacker(@Nonnull Damage.EntitySource source, @Nonnull Ref<EntityStore> attacker) {
        if (source.getClass() == Damage.EntitySource.class) {
            return new Damage.EntitySource(attacker);
        }
        if (source.getClass() == Damage.ProjectileSource.class) {
            return new Damage.ProjectileSource(attacker, ((Damage.ProjectileSource) source).getProjectile());
        }
        if (source.getClass() == Damage.EntityEffectSource.class) {
            return new Damage.EntityEffectSource(attacker, ((Damage.EntityEffectSource) source).getEffect());
        }
        return null;
    }

    @Nullable
    private static Ref<EntityStore> resolveRider(@Nonnull MountedFlightSourceComponent source,
                                                 @Nonnull Store<EntityStore> store) {
        World world = store.getExternalData() == null ? null : store.getExternalData().getWorld();
        String riderUuid = source.getRiderUuid();
        if (world == null || riderUuid.isBlank()) {
            return null;
        }
        try {
            Ref<EntityStore> riderRef = world.getEntityRef(UUID.fromString(riderUuid));
            return riderRef != null && riderRef.isValid() ? riderRef : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
