package dev.universaladmin.modules.moderation.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNote;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNotesMigration;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/** A real SQLite file with the real migration. */
class JdbcPunishmentNoteRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");

    @TempDir
    private Path dir;
    private DataSource dataSource;
    private JdbcPunishmentNoteRepository notes;

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("notes.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        migrations.register(new PunishmentNotesMigration());
        migrations.runPending();
        notes = new JdbcPunishmentNoteRepository(dataSource, new ImmediateScheduler());
    }

    @AfterEach
    void tearDown() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private static Punishment punishment(long number) {
        return new Punishment(number, PunishmentType.BAN, UUID.randomUUID(), "Steve", null, null, "Admin", "x", NOW, null, true, null, null,
                Map.of(), null);
    }

    @Test
    void returnsWhatWasSavedNewestFirstAndOnlyOfThatPunishment() {
        UUID admin = UUID.randomUUID();
        PunishmentNote first = notes.save(new PunishmentNote(0, 12, admin, "Admin", "Clip: https://example.com \uD83D\uDE00", NOW)).join();
        PunishmentNote other = notes.save(new PunishmentNote(0, 13, admin, "Admin", "another one", NOW)).join();
        // The clocks of two servers differ: what was written later still comes first.
        PunishmentNote second = notes.save(new PunishmentNote(0, 12, null, "CONSOLE", "x".repeat(512), NOW.minusSeconds(5))).join();

        assertTrue(first.id() > 0);
        assertEquals(List.of(second, first), notes.newest(punishment(12), 10).join());
        assertEquals(List.of(second), notes.newest(punishment(12), 1).join());
        assertEquals(List.of(other), notes.newest(punishment(13), 10).join());
        assertEquals(List.of(), notes.newest(punishment(14), 10).join());
    }

    /** MySQL commits the table before the version is written down: a server killed in between starts it once more. */
    @Test
    void theMigrationCanRunAgain() throws SQLException {
        notes.save(new PunishmentNote(0, 12, null, "CONSOLE", "kept", NOW)).join();

        try (Connection connection = dataSource.getConnection()) {
            new PunishmentNotesMigration().migrate(connection);
        }

        assertEquals(1, notes.newest(punishment(12), 10).join().size());
    }

    /** There is no database server here - so at least nothing in the statement that one of the two refuses. */
    @ParameterizedTest
    @ValueSource(strings = {"MySQL", "MariaDB"})
    void onMySqlTheTableComesWithItsIndexAndTakesEmojis(String product) throws SQLException {
        Connection connection = mock(Connection.class);
        DatabaseMetaData database = mock(DatabaseMetaData.class);
        when(database.getDatabaseProductName()).thenReturn(product);
        when(connection.getMetaData()).thenReturn(database);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);

        new PunishmentNotesMigration().migrate(connection);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement).execute(sql.capture());
        assertEquals("CREATE TABLE IF NOT EXISTS ua_punishment_notes ( id BIGINT AUTO_INCREMENT PRIMARY KEY, punishment_id BIGINT NOT NULL, "
                + "author_id VARCHAR(36), author_name VARCHAR(255) NOT NULL, note VARCHAR(512) NOT NULL, created_at BIGINT NOT NULL, "
                + "INDEX ua_punishment_notes_punishment (punishment_id) ) CHARACTER SET utf8mb4", sql.getValue().strip().replaceAll("\\s+", " "));
    }

    /** After a TRUNCATE MySQL gives a new punishment the number of an old one, whose notes are about somebody else. */
    @Test
    void notesFromLongBeforeThePunishmentAreNotIts() {
        notes.save(new PunishmentNote(0, 12, null, "CONSOLE", "somebody else", NOW.minus(Duration.ofDays(3)))).join();
        // Written on a server whose clock is late.
        PunishmentNote own = notes.save(new PunishmentNote(0, 12, null, "CONSOLE", "Steve", NOW.minus(Duration.ofMinutes(4)))).join();

        assertEquals(List.of(own), notes.newest(punishment(12), 10).join());
    }
}
