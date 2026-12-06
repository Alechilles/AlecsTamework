package com.alechilles.alecstamework.config.assets;

import javax.annotation.Nullable;

/** Named combat-ability slots available while mounted flight is active. */
public enum MountedFlightCombatAbilitySlot {
    ABILITY_2("Ability2"),
    ABILITY_3("Ability3");

    private final String serializedKey;

    MountedFlightCombatAbilitySlot(String serializedKey) {
        this.serializedKey = serializedKey;
    }

    public String getSerializedKey() {
        return serializedKey;
    }

}
