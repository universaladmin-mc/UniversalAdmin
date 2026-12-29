package dev.universaladmin.modules.reports.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportStatus;
import dev.universaladmin.modules.reports.ReportsMigration;
import dev.universaladmin.modules.reports.ReportsServerMigration;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JdbcReportRepositoryTest {

    private static final TaskScheduler IMMEDIATE = new TaskScheduler() {
        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.completedFuture(task.get());
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    };

    /** Two staff members read the same open report: whoever closes it first decides. */
    @Test
    void aClosedReportIsNotOverwritten(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("reports.db"), dir);
        try {
            MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
            migrations.register(new ReportsMigration());
            migrations.register(new ReportsServerMigration());
            migrations.runPending();
            JdbcReportRepository repository = new JdbcReportRepository(dataSource, IMMEDIATE);
            Instant now = Instant.ofEpochMilli(1_000);
            Report open = repository.save(Report.open(UUID.randomUUID(), "Steve", UUID.randomUUID(), "Griefer", "griefing",
                    "world", 1.0, 64.0, 1.0, null, now)).join();

            assertTrue(repository.updateIfOpen(open.claim(UUID.randomUUID(), "Alex", now)).join());
            assertTrue(repository.updateIfOpen(open.close(ReportStatus.RESOLVED, UUID.randomUUID(), "Alex", "banned", now)).join());
            assertFalse(repository.updateIfOpen(open.claim(UUID.randomUUID(), "Mod", now)).join());

            Report stored = repository.findById(open.id()).join().orElseThrow();
            assertEquals(ReportStatus.RESOLVED, stored.status());
            assertEquals("banned", stored.resolution());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }
}
