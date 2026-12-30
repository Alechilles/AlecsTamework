package com.alechilles.alecstamework.config.overrides;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies merge/path utility behavior for local override editing. */
class TwConfigJsonUtilTest {

    @Test
    void readObjectReturnsNullWhenZipFileSystemIsClosed(@TempDir Path tempDir) throws IOException {
        Path archive = tempDir.resolve("config-assets.zip");
        Path jsonPath;
        try (FileSystem zipFileSystem = FileSystems.newFileSystem(
                URI.create("jar:" + archive.toUri()),
                Map.of("create", "true")
        )) {
            jsonPath = zipFileSystem.getPath("/TwGlobalConfig.json");
            Files.writeString(jsonPath, "{}");
        }

        assertNull(TwConfigJsonUtil.readObject(jsonPath));
    }

    @Test
    void mergeUsesNestedObjectFallbackAndArrayReplacement() {
        JsonObject base = JsonParser.parseString("""
                {
                  "General": { "Enabled": true, "Priority": 10 },
                  "AllowedRoles": ["Role_A", "Role_B"],
                  "CooldownSeconds": 4
                }
                """).getAsJsonObject();
        JsonObject override = JsonParser.parseString("""
                {
                  "General": { "Priority": 3 },
                  "AllowedRoles": ["Role_C"],
                  "CooldownSeconds": 1
                }
                """).getAsJsonObject();

        JsonObject merged = TwConfigJsonUtil.merge(base, override);

        JsonObject mergedGeneral = merged.getAsJsonObject("General");
        assertNotNull(mergedGeneral);
        assertTrue(mergedGeneral.get("Enabled").getAsBoolean());
        assertEquals(3, mergedGeneral.get("Priority").getAsInt());
        assertEquals(1, merged.getAsJsonArray("AllowedRoles").size());
        assertEquals("Role_C", merged.getAsJsonArray("AllowedRoles").get(0).getAsString());
        assertEquals(1, merged.get("CooldownSeconds").getAsInt());
    }

    @Test
    void setAndRemovePathPrunesNowEmptyParentContainers() {
        JsonObject root = new JsonObject();

        TwConfigJsonUtil.setPath(root, "OwnershipProtection.BlockOwnerDamage", JsonParser.parseString("true"));
        assertTrue(TwConfigJsonUtil.hasPath(root, "OwnershipProtection.BlockOwnerDamage"));

        boolean removed = TwConfigJsonUtil.removePath(root, "OwnershipProtection.BlockOwnerDamage");
        assertTrue(removed);
        assertFalse(TwConfigJsonUtil.hasPath(root, "OwnershipProtection.BlockOwnerDamage"));
        assertTrue(root.entrySet().isEmpty());
    }

    @Test
    void setPathReplacesNonObjectIntermediatesWithObjects() {
        JsonObject root = JsonParser.parseString("""
                { "A": 5 }
                """).getAsJsonObject();

        TwConfigJsonUtil.setPath(root, "A.B.C", JsonParser.parseString("9"));

        assertEquals(9, TwConfigJsonUtil.getPath(root, "A.B.C").getAsInt());
    }

    @Test
    void setGetAndRemovePathSupportArrayObjectIndexSegments() {
        JsonObject root = new JsonObject();

        TwConfigJsonUtil.setPath(
                root,
                "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].AdultRoleId",
                JsonParser.parseString("\"Tamed_Bison\"")
        );
        TwConfigJsonUtil.setPath(
                root,
                "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].BabyRoleId",
                JsonParser.parseString("\"Tamed_Bison_Calf\"")
        );

        assertEquals(
                "Tamed_Bison",
                TwConfigJsonUtil.getPath(
                        root,
                        "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].AdultRoleId"
                ).getAsString()
        );
        assertEquals(
                "Tamed_Bison_Calf",
                TwConfigJsonUtil.getPath(
                        root,
                        "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].BabyRoleId"
                ).getAsString()
        );

        assertTrue(TwConfigJsonUtil.removePath(root, "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].AdultRoleId"));
        assertFalse(TwConfigJsonUtil.hasPath(root, "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].AdultRoleId"));
        assertTrue(TwConfigJsonUtil.hasPath(root, "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].BabyRoleId"));

        assertTrue(TwConfigJsonUtil.removePath(root, "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].BabyRoleId"));
        assertFalse(TwConfigJsonUtil.hasPath(root, "RoleOverrides.Tamed_Bison.OffspringLifecycle.Families[0].BabyRoleId"));
        assertTrue(root.entrySet().isEmpty());
    }

    @Test
    void editingOneListEntryKeepsTheOthersAndResettingRemovesTheOverride() {
        JsonObject inherited = JsonParser.parseString(
                "{\"Interactions\":[{\"Type\":\"Harvest\"},{\"Type\":\"Feed\",\"Heal\":10,\"Steps\":[{\"Id\":\"A\"}]}]}")
                .getAsJsonObject();
        JsonObject override = new JsonObject();

        TwConfigJsonUtil.setOverrideValue(
                override, inherited, "Interactions[0].CooldownSeconds", new JsonPrimitive(30));
        TwConfigJsonUtil.setOverrideValue(override, inherited, "Interactions[1].Heal", new JsonPrimitive(5));

        assertEquals(JsonParser.parseString("{\"Interactions\":[{\"Type\":\"Harvest\",\"CooldownSeconds\":30},"
                + "{\"Type\":\"Feed\",\"Heal\":5,\"Steps\":[{\"Id\":\"A\"}]}]}"), TwConfigJsonUtil.merge(inherited, override));
        JsonObject changed = TwConfigJsonUtil.changedValues(override, inherited);
        assertTrue(TwConfigJsonUtil.hasPath(changed, "Interactions[0].CooldownSeconds"));
        assertFalse(TwConfigJsonUtil.hasPath(changed, "Interactions[0].Type"));
        assertFalse(TwConfigJsonUtil.hasPath(changed, "Interactions[1].Steps"));

        TwConfigJsonUtil.resetOverrideValue(override, inherited, "Interactions[1].Heal");
        assertFalse(TwConfigJsonUtil.hasPath(
                TwConfigJsonUtil.changedValues(override, inherited), "Interactions[1].Heal"));
        assertTrue(TwConfigJsonUtil.hasPath(override, "Interactions[0].CooldownSeconds"));

        TwConfigJsonUtil.resetOverrideValue(override, inherited, "Interactions[0].CooldownSeconds");
        assertTrue(TwConfigJsonUtil.isEmptyObject(override));
    }
}
