package com.alechilles.alecstamework.config.overrides;

import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies backup, rollback and retention for override snapshots. */
class TwConfigOverrideManagerBackupTest {

    @TempDir
    Path tempDir;

    @Test
    void pruneSnapshotBackupsRetainsNewestDirectoriesByName() throws Exception {
        Path snapshotsRoot = tempDir.resolve("snapshots");
        Files.createDirectories(snapshotsRoot);
        for (int i = 1; i <= 12; i++) {
            Files.createDirectories(snapshotsRoot.resolve(String.format("20260101-1200%02d-%02d", i, i)));
        }

        TwConfigOverrideManager.pruneSnapshotBackups(snapshotsRoot, 10);

        List<String> names = Files.list(snapshotsRoot)
                .filter(Files::isDirectory)
                .map(path -> path.getFileName().toString())
                .sorted()
                .toList();

        assertEquals(10, names.size());
        assertFalse(names.contains("20260101-120001-01"));
        assertFalse(names.contains("20260101-120002-02"));
        assertTrue(names.contains("20260101-120012-12"));
    }

    /** A changed modified time makes the editor reject the next apply as stale. Only fails on Linux and macOS. */
    @Test
    void rollbackRestoresOverrideContentAndModifiedTime() throws Exception {
        Path overrideRoot = tempDir.resolve("overrides");
        Path override = overrideRoot.resolve("Pack").resolve("Needs").resolve("Cow.json");
        Files.createDirectories(override.getParent());
        Files.writeString(override, "{\"A\":1}");
        FileTime original = FileTime.fromMillis(1_700_000_000_000L);
        Files.setLastModifiedTime(override, original);

        Path backup = TwConfigOverrideManager.createBackupSnapshot(overrideRoot);
        Files.writeString(override, "{\"A\":2}");
        TwConfigOverrideManager.restoreBackupSnapshot(overrideRoot, backup);

        assertEquals("{\"A\":1}", Files.readString(override));
        assertEquals(original.toMillis(), Files.getLastModifiedTime(override).toMillis());
    }

    /** An old backup that another program has open must not stop new applies. Only fails on Windows. */
    @Test
    void backupSucceedsWhenAnExpiredBackupCannotBeDeleted() throws Exception {
        Path overrideRoot = tempDir.resolve("overrides");
        Path override = overrideRoot.resolve("Pack").resolve("Cow.json");
        Files.createDirectories(override.getParent());
        Files.writeString(override, "{\"A\":1}");
        Path snapshotsRoot = overrideRoot.resolve("_snapshots");
        for (int i = 1; i <= 10; i++) {
            Files.createDirectories(snapshotsRoot.resolve(String.format("20260101-1200%02d-%02d", i, i)));
        }
        Path openFile = snapshotsRoot.resolve("20260101-120001-01").resolve("Cow.json");
        Files.writeString(openFile, "{}");

        // FileInputStream, unlike NIO streams, blocks deletion on Windows while it is open.
        try (FileInputStream ignored = new FileInputStream(openFile.toFile())) {
            Path backup = TwConfigOverrideManager.createBackupSnapshot(overrideRoot);
            assertEquals("{\"A\":1}", Files.readString(backup.resolve("Pack").resolve("Cow.json")));
        }
    }
}
