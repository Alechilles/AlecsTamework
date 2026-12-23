package com.alechilles.alecstamework.config.assets;

import com.alechilles.alecstamework.config.assets.TwAttachmentEffectConfig.EffectIndex;
import com.hypixel.hytale.codec.ExtraInfo;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bson.BsonDocument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TwAttachmentEffectConfigTest {
    @Test
    void configsFromSeparatePacksAllContributeToTheSameSlot() {
        EffectIndex index = EffectIndex.build(List.of(
                decode("{\"Slot\":\"Barding\",\"Effects\":{\"Iron\":\"Iron_Armor\"}}"),
                decode("{\"Slot\":\" barding \",\"Effects\":{\"iron\":\"Iron_Shine\",\"Steel\":\"Steel_Armor\"}}"),
                decode("{\"Slot\":\"Saddle\",\"Effects\":{\"Yes\":\"Saddle_Grip\"}}"),
                decode("{\"Enabled\":false,\"Slot\":\"Barding\",\"Effects\":{\"Iron\":\"Disabled\"}}")
        ), null);

        assertEquals(Set.of("Iron_Armor", "Iron_Shine", "Saddle_Grip"),
                index.resolve(Map.of("Barding", "Iron", "Saddle", "Yes")));
        assertEquals(Set.of(), index.resolve(Map.of("Barding", "None")));
    }

    @Test
    void effectOfRemovedConfigStaysManagedSoItCanBeTakenOff() {
        EffectIndex before = EffectIndex.build(
                List.of(decode("{\"Slot\":\"Barding\",\"Effects\":{\"Iron\":\"Iron_Armor\"}}")), null);

        EffectIndex after = EffectIndex.build(List.of(), before);

        assertEquals(Set.of(), after.resolve(Map.of("Barding", "Iron")));
        assertEquals(Set.of("Iron_Armor"), after.managedEffectIds());
    }

    @Test
    void childKeepsItsEffectsAndInheritsTheSlot() {
        TwAttachmentEffectConfig parent =
                decode("{\"Slot\":\"Barding\",\"Effects\":{\"Iron\":\"Iron_Armor\"}}");
        TwAttachmentEffectConfig child = decode("{\"Effects\":{\"Steel\":\"Steel_Armor\"}}");

        child.inheritMissingTopLevelFrom(parent, Set.of("Effects"));

        EffectIndex index = EffectIndex.build(List.of(child), null);
        assertEquals(Set.of("Steel_Armor"), index.resolve(Map.of("Barding", "Steel")));
        assertEquals(Set.of(), index.resolve(Map.of("Barding", "Iron")));
    }

    private static TwAttachmentEffectConfig decode(String json) {
        return TwAttachmentEffectConfig.CODEC.decode(BsonDocument.parse(json), new ExtraInfo());
    }
}
