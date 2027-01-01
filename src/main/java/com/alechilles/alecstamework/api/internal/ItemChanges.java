package com.alechilles.alecstamework.api.internal;

import com.alechilles.alecstamework.api.itemchange.ItemChange;
import com.alechilles.alecstamework.api.itemchange.ItemChangeApi;
import com.alechilles.alecstamework.api.itemchange.ItemChangeListener;
import com.alechilles.alecstamework.api.itemchange.ItemChangeReason;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Holds the registered {@link ItemChangeListener} and tells it about Tamework's item changes. Wrap the call that
 * changes the inventory, and nothing else:
 *
 * <pre>{@code
 * try (ItemChanges.Scope change = ItemChanges.starting(ItemChangeReason.ANIMAL_CARE, roleId)) {
 *     container.removeItemStackFromSlot(slot, 1);
 * }
 * }</pre>
 *
 * <p>Without a listener each call reads one field and allocates nothing.</p>
 */
public final class ItemChanges implements ItemChangeApi, AutoCloseable {
    /** An item change in progress. */
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }

    private static final Scope NOTHING = () -> { };
    @Nullable
    private static volatile Registration active;

    private final AtomicBoolean closed = new AtomicBoolean();

    /** Whether anyone listens. Only for a caller that would otherwise look up a detail nobody needs. */
    public static boolean listening() {
        return active != null;
    }

    /** The inventory changes this thread makes until the result is closed have this reason. */
    @Nonnull
    public static Scope starting(@Nonnull ItemChangeReason reason, @Nullable String detail) {
        Registration current = active;
        return current == null ? NOTHING : current.start(new ItemChange(reason, detail, false));
    }

    /** As {@link #starting}, for items that return from an earlier change with this reason and detail. */
    @Nonnull
    public static Scope givingBack(@Nonnull ItemChangeReason reason, @Nullable String detail) {
        Registration current = active;
        return current == null ? NOTHING : current.start(new ItemChange(reason, detail, true));
    }

    /** Call right before {@code stack}, this very instance, is dropped on the ground. */
    public static void dropping(@Nonnull ItemChangeReason reason, @Nullable String detail, @Nullable ItemStack stack) {
        Registration current = active;
        if (current == null || stack == null) {
            return;
        }
        try {
            current.listener.dropping(new ItemChange(reason, detail, false), stack);
        } catch (Throwable failure) {
            current.failed(failure);
        }
    }

    /** Call after items went into (positive) or out of (negative) a container that no player holds. */
    public static void changedInContainer(@Nonnull ItemChangeReason reason, @Nullable String detail,
                                          @Nullable UUID ownerUuid, @Nullable ItemStack stack, int quantity) {
        Registration current = active;
        if (current == null || stack == null || quantity == 0) {
            return;
        }
        try {
            current.listener.changedInContainer(new ItemChange(reason, detail, false), ownerUuid, stack, quantity);
        } catch (Throwable failure) {
            current.failed(failure);
        }
    }

    @Override
    public boolean available() {
        return !closed.get();
    }

    @Override
    @Nonnull
    public AutoCloseable register(@Nonnull ItemChangeListener listener) {
        Objects.requireNonNull(listener, "listener");
        synchronized (ItemChanges.class) {
            if (closed.get()) {
                throw new IllegalStateException("item change reasons are not available");
            }
            if (active != null) {
                throw new IllegalStateException("An item change listener is already registered");
            }
            Registration registration = new Registration(this, listener);
            active = registration;
            return registration;
        }
    }

    /** Removes the listener registered here and accepts no other. */
    @Override
    public void close() {
        synchronized (ItemChanges.class) {
            closed.set(true);
            Registration current = active;
            if (current != null && current.registry == this) {
                active = null;
            }
        }
    }

    private static final class Registration implements AutoCloseable {
        private final ItemChanges registry;
        private final ItemChangeListener listener;
        private final AtomicBoolean failureLogged = new AtomicBoolean();

        private Registration(ItemChanges registry, ItemChangeListener listener) {
            this.registry = registry;
            this.listener = listener;
        }

        private Scope start(ItemChange change) {
            try {
                listener.starting(change);
            } catch (Throwable failure) {
                failed(failure);
                return NOTHING;
            }
            return new Running(this, change);
        }

        private void failed(Throwable failure) {
            if (failureLogged.compareAndSet(false, true)) {
                HytaleLogger.forEnclosingClass().at(Level.WARNING).withCause(failure).log(
                        "The item change listener %s failed. The game action went on. Later failures are not logged.",
                        listener.getClass().getName());
            }
        }

        @Override
        public void close() {
            synchronized (ItemChanges.class) {
                if (active == this) {
                    active = null;
                }
            }
        }
    }

    /** One change the listener has heard about. Finishes once, with the listener that heard it start. */
    private static final class Running implements Scope {
        private final Registration registration;
        private final ItemChange change;
        private boolean finished;

        private Running(Registration registration, ItemChange change) {
            this.registration = registration;
            this.change = change;
        }

        @Override
        public void close() {
            if (finished) {
                return;
            }
            finished = true;
            try {
                registration.listener.finished(change);
            } catch (Throwable failure) {
                registration.failed(failure);
            }
        }
    }
}
