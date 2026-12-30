package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.audit.DefaultAuditService.FailedSave;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** On real SQLite files. "It answers" is not enough: a database that cannot keep anything answers, too. */
class DatabaseCheckTest {

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    Path folder;

    private DataSource dataSource;

    @BeforeEach
    void open() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("data.db"), folder);
    }

    @AfterEach
    void close() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private void sql(String... statements) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    private int number(String query) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(query)) {
            return result.next() ? result.getInt(1) : -1;
        }
    }

    /** The table as the real runner makes it, with one migration in it. */
    private void setUp() throws SQLException {
        new MigrationRunner(dataSource, Logger.getAnonymousLogger()).runPending();
        sql("INSERT INTO schema_version (version, description, applied_at) VALUES (1, 'first', 0)");
    }

    private DatabaseCheck check(DataSource source, Path file, FailedSave failed) {
        return new DatabaseCheck(source, file, () -> Optional.ofNullable(failed), CLOCK);
    }

    private HealthResult run() throws IOException {
        List<HealthResult> lines = check(dataSource, folder.resolve("data.db"), null).run();
        assertEquals(1, lines.size());
        return lines.getFirst();
    }

    private static String summary(HealthResult result) {
        return result.status() + " " + result.message();
    }

    @Test
    void aDatabaseThatWorksIsGreenAndNothingInItChanges() throws Exception {
        setUp();
        int patience = number("PRAGMA busy_timeout");

        HealthResult result = run();

        assertTrue(List.of("doctor.database.ok-file", "doctor.database.slow-file").contains(result.message().value()),
                () -> "slow only if this machine is busy right now: " + result);
        assertEquals(1, number("SELECT COUNT(*) FROM schema_version"));
        assertEquals(patience, number("PRAGMA busy_timeout"), "the others still wait as long as before");
        sql("INSERT INTO schema_version (version, description, applied_at) VALUES (2, 'second', 0)");
    }

    @Test
    void theGreenLineHasTheTimeAndTheSize() throws Exception {
        setUp();

        HealthResult result = check(dataSource, folder.resolve("data.db"), null).answered(12);

        assertEquals("OK doctor.database.ok-file", summary(result));
        assertEquals(List.of(12L, "1 MB"), result.arguments(), "less than one is still shown as one");
    }

    @Test
    void aSlowDatabaseIsAHint() throws IOException {
        DatabaseCheck file = check(dataSource, folder.resolve("data.db"), null);
        DatabaseCheck server = check(dataSource, null, null);

        assertEquals(HealthStatus.OK, file.answered(499).status());
        assertEquals("WARN doctor.database.slow-file", summary(file.answered(500)));
        assertEquals("WARN doctor.database.slow-server", summary(server.answered(500)));
        assertEquals("OK doctor.database.ok-server", summary(server.answered(3)));
    }

    /** Somebody put another file there, or it was created anew because the old one was gone. */
    @Test
    void aDatabaseWithoutOurTablesIsRed() throws Exception {
        assertEquals("FAIL doctor.database.no-tables", summary(run()));

        new MigrationRunner(dataSource, Logger.getAnonymousLogger()).runPending();
        assertEquals("FAIL doctor.database.no-tables", summary(run()), "the list is there, but no migration ever ran");
    }

    /**
     * SQLite has reached a size limit of its own. A full disk is something else: SQLite would only notice it when it
     * writes the row into the file, and the check takes it back before. {@link DiskCheck} tries that instead.
     */
    @Test
    void aDatabaseThatCannotGrowIsRed() throws Exception {
        setUp();
        sql("PRAGMA max_page_count = " + number("PRAGMA page_count"));

        HealthResult result = run();

        assertEquals("FAIL doctor.database.no-write", summary(result));
        assertTrue(((PrivateText) result.arguments().getFirst()).shown().contains("full"), result::toString);

        sql("PRAGMA max_page_count = 1000000");
        assertEquals(1, number("SELECT COUNT(*) FROM schema_version"));
        assertTrue(run().message().value().contains("-file"), "and it works again as soon as there is room");
    }

    /** A backup tool, a database editor, a second server in the same folder. */
    @Test
    void aFileThatAnotherProgramHoldsIsRed() throws Exception {
        setUp();
        DataSource other = DataSourceFactory.create(DatabaseConfig.sqlite("data.db"), folder);
        try (Connection connection = other.getConnection(); Statement hold = connection.createStatement()) {
            hold.execute("BEGIN IMMEDIATE");

            assertEquals("FAIL doctor.database.locked", summary(run()));

            hold.execute("ROLLBACK");
        } finally {
            ((AutoCloseable) other).close();
        }
        assertTrue(run().message().value().contains("-file"));
    }

    @Test
    void anEntryThatCouldNotBeSavedIsRememberedOnceTheDatabaseWorksAgain() throws Exception {
        setUp();
        FailedSave failed = new FailedSave(NOW.minus(Duration.ofSeconds(150)), new SQLException("host 10.0.0.5 is gone", "08S01", 3));

        HealthResult result = check(dataSource, folder.resolve("data.db"), failed).run().getFirst();

        assertEquals("WARN doctor.database.failed-save", summary(result));
        assertEquals("2m", result.arguments().getFirst());
        assertEquals("SQLException 08S01/3", ((PrivateText) result.arguments().get(1)).inReport());
    }

    @Test
    void aDatabaseWithAnErrorIsRedAndItsMessageStaysOutOfTheReport() throws Exception {
        DataSource broken = mock(DataSource.class);
        when(broken.getConnection()).thenThrow(new SQLException("Access denied for user 'admin'@'10.0.0.5'", "28000", 1045));

        HealthResult result = check(broken, null, null).run().getFirst();

        assertEquals("FAIL doctor.database.error", summary(result));
        PrivateText error = (PrivateText) result.arguments().getFirst();
        assertTrue(error.shown().contains("Access denied"));
        assertEquals("SQLException 28000/1045", error.inReport());
    }

    /** There is no database server in the tests, so this plays the answers of one. */
    private static DataSource server(SQLException onRead, SQLException onWrite) throws SQLException {
        ResultSet applied = mock(ResultSet.class);
        when(applied.next()).thenReturn(true);
        when(applied.getInt(1)).thenReturn(12);
        Statement statement = mock(Statement.class);
        if (onRead == null) {
            when(statement.executeQuery(anyString())).thenReturn(applied);
        } else {
            when(statement.executeQuery(anyString())).thenThrow(onRead);
        }
        if (onWrite != null) {
            when(statement.executeUpdate(startsWith("UPDATE schema_version"))).thenThrow(onWrite);
        }
        Connection connection = mock(Connection.class);
        when(connection.createStatement()).thenReturn(statement);
        DataSource source = mock(DataSource.class);
        when(source.getConnection()).thenReturn(connection);
        return source;
    }

    @Test
    void aDatabaseServerThatOnlyLetsUsReadIsRed() throws Exception {
        DataSource readOnly = server(null, new SQLException("The MySQL server is running with the --read-only option", "HY000", 1290));
        DataSource otherDatabase = server(new SQLException("Table 'x.schema_version' doesn't exist", "42S02", 1146), null);

        assertEquals("FAIL doctor.database.no-write", summary(check(readOnly, null, null).run().getFirst()));
        assertEquals("FAIL doctor.database.no-tables", summary(check(otherDatabase, null, null).run().getFirst()));
        assertTrue(check(server(null, null), null, null).run().getFirst().message().value().endsWith("-server"));
    }

    /** Whatever goes wrong here: an open transaction would swallow every ban from then on. */
    @Test
    void theAttemptNeverLeavesATransactionBehind() throws Exception {
        DataSource source = server(null, null);
        Connection connection = source.getConnection();
        Connection real = mock(Connection.class);
        when(connection.unwrap(Connection.class)).thenReturn(real);
        when(connection.createStatement().execute("ROLLBACK")).thenThrow(new SQLException("disk I/O error", null, 10));

        assertEquals("FAIL doctor.database.no-write", summary(check(source, folder.resolve("data.db"), null).run().getFirst()));

        verify(real).close();
    }

    /** A long job on the only connection: red, but green again right after it, and nothing is left behind. */
    @Test
    void aDatabaseThatIsBusyWithALongJobIsRedOnlyThatLong() throws Exception {
        setUp();
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setUseParentHandlers(false);
        List<DoctorCheck> checks = List.of(DoctorCheck.core("database", check(dataSource, folder.resolve("data.db"), null),
                DatabaseCheck.UNANSWERED));
        try (Connection job = dataSource.getConnection()) {
            assertEquals("FAIL doctor.database.no-answer",
                    summary(new DoctorService(() -> checks, Duration.ofMillis(500), () -> false, quiet).examine().lines().getFirst().result()));
        }
        assertTrue(new DoctorService(() -> checks, Duration.ofSeconds(30), () -> false, quiet).examine().lines().getFirst().result()
                .message().value().contains("-file"));
    }
}
