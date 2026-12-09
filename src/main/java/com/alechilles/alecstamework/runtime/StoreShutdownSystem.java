package com.alechilles.alecstamework.runtime;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.system.StoreSystem;
import java.util.Objects;
import java.util.function.Consumer;
import javax.annotation.Nonnull;

/**
 * Runs a cleanup callback when a store unregisters its systems.
 *
 * <p>A removed world shuts its stores down without calling {@code onEntityRemove} on ref
 * systems, so caches keyed by refs or stores of that world must be dropped here or they keep
 * the whole world reachable. The store also unregisters its systems when Tamework's runtime
 * unloads, which drops the same state.</p>
 *
 * <p>A registry accepts one system per class, so each cache declares its own subclass.</p>
 */
public abstract class StoreShutdownSystem<ECS_TYPE> extends StoreSystem<ECS_TYPE> {
    private final Consumer<Store<ECS_TYPE>> onStoreRemoved;

    protected StoreShutdownSystem(@Nonnull Consumer<Store<ECS_TYPE>> onStoreRemoved) {
        this.onStoreRemoved = Objects.requireNonNull(onStoreRemoved, "onStoreRemoved");
    }

    @Override
    public final void onSystemAddedToStore(@Nonnull Store<ECS_TYPE> store) {
    }

    @Override
    public final void onSystemRemovedFromStore(@Nonnull Store<ECS_TYPE> store) {
        onStoreRemoved.accept(store);
    }
}
