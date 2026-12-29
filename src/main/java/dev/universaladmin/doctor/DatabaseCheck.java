package dev.universaladmin.doctor;

import dev.universaladmin.health.HealthResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

/**
 * Whether the database answers right now, and how fast.
 *
 * @param file the SQLite file, {@code null} for a database server
 */
record DatabaseCheck(DataSource dataSource, Path file) implements DoctorCheck.Body {

    static final HealthResult UNANSWERED = HealthResult.fail("doctor.database.no-answer");

    /** Every menu that reads something waits at least this long. */
    private static final long SLOW_MILLIS = 500;

    @Override
    public List<HealthResult> run() throws IOException {
        long started = System.nanoTime();
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("SELECT 1");
        } catch (SQLException e) {
            return List.of(HealthResult.fail("doctor.database.error", ErrorText.of(e)));
        }
        return List.of(answered(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)));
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
