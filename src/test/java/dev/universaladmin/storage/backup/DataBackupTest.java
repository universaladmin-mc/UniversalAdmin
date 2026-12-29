package dev.universaladmin.storage.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.jdbc.JdbcStorageService;
import java.io.IOException;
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

            BackupResult result = new DataBackup(data, Clock.fixed(now, ZoneOffset.UTC), Logger.getLogger("test")).create();

            assertTrue(result.withDatabase());
            assertTrue(result.bytes() > 0);
            try (Stream<Path> files = Files.list(result.folder())) {
                assertEquals(List.of("config.yml", "data.db", "lang"),
                        files.map(path -> path.getFileName().toString()).sorted().toList());
            }
            assertEquals("Griefer", firstBan(result.folder()));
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
        BackupResult manual = new DataBackup(data, Clock.fixed(now.minusSeconds(600), ZoneOffset.UTC), Logger.getLogger("test")).create();
        Path own = Files.createDirectories(data.resolve("backups/my own copy"));

        start("2.0.0");
        start("2.1.0");
        start("2.2.0");

        assertEquals(List.of("2026-12-29_05-00-33_manual", "2026-12-29_05-11-33_before-2.1.0", "2026-12-29_05-12-33_before-2.2.0",
                "my own copy"), copies());
        assertTrue(Files.exists(manual.folder()) && Files.exists(own));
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

    @Test
    void aDatabaseServerIsLeftToItsOwnBackup() throws IOException {
        Files.writeString(data.resolve("config.yml"), "database:\n  type: mysql\n");

        assertFalse(new DataBackup(data, Clock.fixed(now, ZoneOffset.UTC), Logger.getLogger("test")).create().withDatabase());
    }
}
