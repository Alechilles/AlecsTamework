package com.alechilles.alecstamework.api.itemchange;

import java.util.Objects;
import javax.annotation.Nonnull;

/**
 * Tells another mod why Tamework changes items. Advertised by
 * {@code TameworkApiCapability.ITEM_CHANGE_REASONS}.
 */
public interface ItemChangeApi {
    /** Whether a listener can be registered. False for the unavailable facade and after shutdown. */
    boolean available();

    /**
     * Registers the one listener and returns an idempotent handle that removes it. Safe from any thread.
     *
     * @throws IllegalStateException if a listener is registered already, or this facade is unavailable
     */
    @Nonnull
    AutoCloseable register(@Nonnull ItemChangeListener listener);

    /** Returns a shared facade that accepts no listener, for older and degraded API compositions. */
    @Nonnull
    static ItemChangeApi unavailable() {
        return UnavailableHolder.INSTANCE;
    }

    /** Shared facade without item changes. */
    final class UnavailableHolder {
        private static final ItemChangeApi INSTANCE = new ItemChangeApi() {
            @Override
            public boolean available() {
                return false;
            }

            @Override
            public AutoCloseable register(ItemChangeListener listener) {
                Objects.requireNonNull(listener, "listener");
                throw new IllegalStateException("item change reasons are not available");
            }
        };

        private UnavailableHolder() {
        }
    }
}
