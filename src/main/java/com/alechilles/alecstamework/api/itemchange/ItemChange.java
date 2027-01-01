package com.alechilles.alecstamework.api.itemchange;

import java.util.Objects;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * One item change Tamework makes.
 *
 * @param reason    why the items change
 * @param detail    a role or item id, as {@link ItemChangeReason} says; null when unknown
 * @param givenBack true when what a player gets in this change is what an earlier change with the same reason and
 *                  detail took, such as the cost of a revive that failed
 */
public record ItemChange(@Nonnull ItemChangeReason reason, @Nullable String detail, boolean givenBack) {
    public ItemChange {
        Objects.requireNonNull(reason, "reason");
    }
}
