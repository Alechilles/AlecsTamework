package com.alechilles.alecstamework.npc.progression;

import com.alechilles.alecstamework.npc.progression.CompanionAttachmentEffectService.Changes;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanionAttachmentEffectServiceTest {
    private static final Set<String> LOADED = Set.of("Iron", "Steel");

    @Test
    void swappingEquipmentReplacesTheOldEffect() {
        Changes changes = CompanionAttachmentEffectService.planChanges(Set.of("Steel"), LOADED, Set.of("Iron"));

        assertEquals(Set.of("Steel"), changes.toAdd());
        assertEquals(Set.of("Iron"), changes.toRemove());
    }

    @Test
    void removingEquipmentTakesTheEffectOff() {
        Changes changes = CompanionAttachmentEffectService.planChanges(Set.of(), LOADED, Set.of("Iron"));

        assertEquals(Set.of("Iron"), changes.toRemove());
        assertTrue(changes.toAdd().isEmpty());
    }

    @Test
    void unloadedEffectIsSkippedInsteadOfRetriedForever() {
        assertTrue(CompanionAttachmentEffectService.planChanges(Set.of("Missing"), LOADED, Set.of()).isEmpty());
    }
}
