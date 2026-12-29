package dev.universaladmin.storage.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.jdbc.JdbcStorageService;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataBackupTest {

    @TempDir
    private Path data;
    private Instant now = Instant.parse("2026-12-29T05:10:33Z");

    @BeforeEach
    void installed() throws IOException {
        Files.writeString(data.resolve("config.yml"), "general:\n  language: de_DE\n");
        Files.createDirectories(data.resolve("lang"));
        Files.writeString(data.resolve("lang/de_DE.yml"), "chat:\n  prefix: mine\n");
    }

    private void start(String version) {
        new DataBackup(data, Clock.fixed(now, ZoneOffset.UTC), Logger.getLogger("test")).beforeUpdate(version);
        now = now.plusSeconds(60);
    }

    private List<String> copies() throws IOException {
        if (!Files.exists(data.resolve("backups"))) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(data.resolve("backups"))) {
            return entries.filter(Files::isDirectory).map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void anotherVersionCopiesSettingsAndTextsFirstTheSameOneDoesNot() throws IOException {
        start("2.0.0");
        start("2.0.0");
        start("2.1.0");

        assertEquals(List.of("2026-12-29_05-10-33_before-2.0.0", "2026-12-29_05-12-33_before-2.1.0"), copies());
        Path copy = data.resolve("backups").resolve("2026-12-29_05-12-33_before-2.1.0");
        assertEquals("general:\n  language: de_DE\n", Files.readString(copy.resolve("config.yml")));
        assertEquals("chat:\n  prefix: mine\n", Files.readString(copy.resolve("lang/de_DE.yml")));
        assertFalse(Files.exists(copy.resolve("backups")), "copies are not copied again");
    }

    @Test
    void aNewInstallationHasNothingToCopy() throws IOException {
        Files.delete(data.resolve("config.yml"));

        start("2.1.0");
        assertEquals(List.of(), copies());

        installed();
        start("2.1.0");
        assertEquals(List.of(), copies(), "the version that made these files is the one that runs");
    }

    @Test
    void theDatabaseIsCopiedWhileItIsInUse() throws Exception {
        JdbcStorageService storage = new JdbcStorageService(DatabaseConfig.sqlite("data.db"), data, Logger.getLogger("test"));
        try (Connection connection = storage.dataSource().getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE bans (name TEXT)");
            statement.execute("INSERT INTO bans VALUES ('Griefer')");

            start("2.1.0");

            Path copy = data.resolve("backups").resolve(copies().getFirst());
            try (Stream<Path> files = Files.list(copy)) {
                assertEquals(List.of("config.yml", "data.db", "lang"),
                        files.map(path -> path.getFileName().toString()).sorted().toList());
            }
            assertEquals("Griefer", firstBan(copy));
        } finally {
            storage.close();
        }
    }

    private static String firstBan(Path folder) throws Exception {
        JdbcStorageService copy = new JdbcStorageService(DatabaseConfig.sqlite("data.db"), folder, Logger.getLogger("test"));
        try (Connection connection = copy.dataSource().getConnection();
                Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("SELECT name FROM bans")) {
            return result.next() ? result.getString(1) : null;
        } finally {
            copy.close();
        }
    }

    @Test
    void onlyTheNewestOnesBeforeUpdatesAreKept() throws IOException {
        Files.writeString(data.resolve("config.yml"), "update:\n  backups: 2\n");
        Files.createDirectories(data.resolve("backups/my own copy"));

        start("2.0.0");
        start("2.1.0");
        start("2.2.0");

        assertEquals(List.of("2026-12-29_05-11-33_before-2.1.0", "2026-12-29_05-12-33_before-2.2.0", "my own copy"), copies());
    }

    @Test
    void zeroMakesNone() throws IOException {
        Files.writeString(data.resolve("config.yml"), "update:\n  backups: 0\n");

        start("2.1.0");

        assertEquals(List.of(), copies());
    }

    /** The next start must try again: this one did not copy anything. */
    @Test
    void aFailedCopyNeitherStopsTheStartNorCountsAsDone() throws IOException {
        Files.writeString(data.resolve("data.db"), "this is not a database, but long enough to be taken for one".repeat(50));

        start("2.1.0");
        assertEquals(List.of(), copies(), "nothing half finished is left");

        Files.delete(data.resolve("data.db"));
        start("2.1.0");
        assertEquals(List.of("2026-12-29_05-11-33_before-2.1.0"), copies());
    }

    /** A host that kills a slow start would otherwise fill the disk, one start after the other. */
    @Test
    void whatAStartThatWasCutOffLeftBehindIsRemoved() throws IOException {
        Files.createDirectories(data.resolve("backups/2026-12-29_04-00-00_before-2.1.0.unfinished/lang"));
        Files.writeString(data.resolve("backups/2026-12-29_04-00-00_before-2.1.0.unfinished/data.db"), "half");

        start("2.1.0");

        assertEquals(List.of("2026-12-29_05-10-33_before-2.1.0"), copies());
    }

    /** The migrations run on such a start, too. */
    @Test
    void aConfigWithAMistakeInItIsNoReasonToSkipTheCopy() throws IOException {
        Files.writeString(data.resolve("config.yml"), "general:\n\tlanguage: de_DE\n");
        Files.writeString(data.resolve("bans.db"), "somebody's own file name");

        start("2.1.0");

        Path copy = data.resolve("backups").resolve(copies().getFirst());
        assertEquals("general:\n\tlanguage: de_DE\n", Files.readString(copy.resolve("config.yml")));
        assertTrue(Files.exists(copy.resolve("bans.db")));
    }

    @Test
    void aConfigFromAnOldWindowsEditorIsUnderstood() throws IOException {
        Files.writeString(data.resolve("config.yml"), "# für später\nupdate:\n  backups: 0\n", Charset.forName("windows-1252"));

        start("2.1.0");

        assertEquals(List.of(), copies());
    }

    @Test
    void anOldCopyThatCannotBeDeletedDoesNotCauseANewOneAtEveryStart() throws IOException {
        Files.writeString(data.resolve("config.yml"), "update:\n  backups: 1\n");
        start("2.0.0");
        // Windows does not delete it then - elsewhere there is nothing to see here.
        assertTrue(data.resolve("backups").resolve(copies().getFirst()).resolve("config.yml").toFile().setWritable(false));

        start("2.1.0");
        int afterTheUpdate = copies().size();
        start("2.1.0");

        assertEquals(afterTheUpdate, copies().size());
        try (Stream<Path> files = Files.walk(data.resolve("backups"))) {
            files.forEach(file -> file.toFile().setWritable(true));
        }
    }

    @Test
    void whatALinkLeadsToIsCopied(@TempDir Path elsewhere) throws IOException {
        Files.writeString(elsewhere.resolve("shared.yml"), "general:\n  language: en_US\n");
        Files.delete(data.resolve("config.yml"));
        try {
            Files.createSymbolicLink(data.resolve("config.yml"), elsewhere.resolve("shared.yml"));
            Files.createSymbolicLink(data.resolve("lang/loop"), data);
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "no right to create links here");
        }

        start("2.1.0");

        Path copy = data.resolve("backups").resolve(copies().getFirst()).resolve("config.yml");
        assertFalse(Files.isSymbolicLink(copy));
        assertEquals("general:\n  language: en_US\n", Files.readString(copy));
    }

    @Test
    void aDatabaseServerIsLeftToItsOwnBackupButTheSettingsAreCopied() throws IOException {
        Files.writeString(data.resolve("config.yml"), "database:\n  type: mysql\n");

        start("2.1.0");

        assertTrue(Files.exists(data.resolve("backups").resolve(copies().getFirst()).resolve("config.yml")));
    }
}
