package dev.universaladmin.doctor;

import dev.universaladmin.audit.DefaultAuditService.FailedSave;
import dev.universaladmin.health.HealthResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;

/**
 * Whether the database answers right now and how fast, whether our tables
 * are there, and whether something can be saved. Nothing in it is changed.
 *
 * <p>A database server is only asked whether we may write: that its disk is
 * full it notices with a real entry, and one is not worth the risk that it
 * stays - see {@link FailedSave} for the last one that did not get through.
 *
 * @param file       the SQLite file, {@code null} for a database server
 * @param failedSave the last entry of the audit log, if it could not be saved
 */
record DatabaseCheck(DataSource dataSource, Path file, Supplier<Optional<FailedSave>> failedSave, Clock clock) implements DoctorCheck.Body {

    static final HealthResult UNANSWERED = HealthResult.fail("doctor.database.no-answer");

    /** Every menu that reads something waits at least this long. */
    private static final long SLOW_MILLIS = 500;
    /** For the other program that holds the file. Shorter than the time a check has. */
    private static final int SQLITE_PATIENCE_MILLIS = 1000;
    private static final int SQLITE_BUSY = 5;
    private static final int SQLITE_LOCKED = 6;
    /** The one table every UniversalAdmin has: which migrations ran. */
    private static final String TABLE = "schema_version";

    @Override
    public List<HealthResult> run() throws IOException {
        long started = System.nanoTime();
        long millis;
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            boolean empty;
            try (ResultSet applied = statement.executeQuery("SELECT COUNT(*) FROM " + TABLE)) {
                empty = !applied.next() || applied.getInt(1) == 0;
            }
            millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            if (empty) {
                return List.of(HealthResult.fail("doctor.database.no-tables"));
            }
            try {
                tryWriting(connection, statement);
            } catch (SQLException e) {
                return List.of(locked(e) ? HealthResult.fail("doctor.database.locked")
                        : HealthResult.fail("doctor.database.no-write", ErrorText.of(e)));
            }
        } catch (SQLException e) {
            return List.of(tableMissing(e) ? HealthResult.fail("doctor.database.no-tables")
                    : locked(e) ? HealthResult.fail("doctor.database.locked")
                    : HealthResult.fail("doctor.database.error", ErrorText.of(e)));
        }
        Optional<FailedSave> failed = failedSave.get();
        return List.of(failed.isPresent()
                ? HealthResult.warn("doctor.database.failed-save", DoctorTexts.ago(failed.get().when(), clock), ErrorText.of(failed.get().error()))
                : answered(millis));
    }

    private void tryWriting(Connection connection, Statement statement) throws SQLException {
        if (file == null) {
            // Refused for a read-only server or a user without the right to, and there is no such row.
            statement.executeUpdate("UPDATE " + TABLE + " SET description = description WHERE version = -1");
            return;
        }
        int patience = patience(statement);
        statement.execute("PRAGMA busy_timeout = " + SQLITE_PATIENCE_MILLIS);
        try {
            // The only connection of this server: nobody else can come in between.
            statement.execute("BEGIN IMMEDIATE");
            try {
                // Too big for the space that is left in a page, so that SQLite needs new ones.
                statement.executeUpdate("INSERT INTO " + TABLE + " (version, description, applied_at) VALUES (-1, zeroblob(65536), 0)");
            } finally {
                undo(connection, statement);
            }
        } finally {
            statement.execute("PRAGMA busy_timeout = " + patience);
        }
    }

    private static int patience(Statement statement) throws SQLException {
        try (ResultSet timeout = statement.executeQuery("PRAGMA busy_timeout")) {
            return timeout.next() ? timeout.getInt(1) : 0;
        }
    }

    private static void undo(Connection connection, Statement statement) throws SQLException {
        try {
            statement.execute("ROLLBACK");
        } catch (SQLException e) {
            // After some errors SQLite has taken everything back by itself, and what counts is the error from before.
            if (!String.valueOf(e.getMessage()).contains("no transaction is active")) {
                // Still open, everything the server saves from now on would be part of it and lost at the next
                // stop. Closing the real connection ends it, and the pool opens a new one.
                connection.unwrap(Connection.class).close();
                throw e;
            }
        }
    }

    private boolean locked(SQLException e) {
        return file != null && (e.getErrorCode() == SQLITE_BUSY || e.getErrorCode() == SQLITE_LOCKED);
    }

    private static boolean tableMissing(SQLException e) {
        return "42S02".equals(e.getSQLState()) || String.valueOf(e.getMessage()).contains("no such table");
    }

    HealthResult answered(long millis) throws IOException {
        if (millis >= SLOW_MILLIS) {
            return HealthResult.warn(file != null ? "doctor.database.slow-file" : "doctor.database.slow-server", millis);
        }
        return file != null
                ? HealthResult.ok("doctor.database.ok-file", millis, Sizes.text(size()))
                : HealthResult.ok("doctor.database.ok-server", millis);
    }

    /** With what is written already but not moved into the file yet. */
    private long size() throws IOException {
        Path recent = file.resolveSibling(file.getFileName() + "-wal");
        return (Files.exists(file) ? Files.size(file) : 0) + (Files.exists(recent) ? Files.size(recent) : 0);
    }
}
