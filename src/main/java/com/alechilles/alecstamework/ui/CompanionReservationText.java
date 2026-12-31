package com.alechilles.alecstamework.ui;

import com.alechilles.alecstamework.localization.LocalizedText;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/** What the owner of a companion reserved by a mod reads on its card. */
final class CompanionReservationText {
    private CompanionReservationText() {
    }

    /** "Reserved: On an expedition", or "Reserved" when the mod gave no reason or its key does not resolve. */
    @Nonnull
    static String text(@Nullable String language, @Nullable String reasonKey) {
        String reason = reasonKey == null ? "" : LocalizedText.resolve(language, reasonKey);
        return reason.isBlank() || reason.equals(reasonKey)
                ? LocalizedText.resolve(language, "tamework.ui.companions.reserved")
                : LocalizedText.format(language, "tamework.ui.companions.reservedReason", reason);
    }
}
