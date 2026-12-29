package dev.universaladmin.modules.reports.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.reports.Report;
import dev.universaladmin.modules.reports.ReportComment;
import dev.universaladmin.modules.reports.ReportCommentsMigration;
import dev.universaladmin.modules.reports.ReportService;
import dev.universaladmin.modules.reports.ReportStatus;
import dev.universaladmin.modules.reports.ReportTally;
import dev.universaladmin.modules.reports.ReportsMigration;
import dev.universaladmin.modules.reports.ReportsServerMigration;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

    @TempDir
    private Path dir;
    private DataSource dataSource;
    private JdbcReportRepository repository;

    @BeforeEach
    void open() throws Exception {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("reports.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
        migrations.register(new ReportsMigration());
        migrations.register(new ReportsServerMigration());
        migrations.register(new ReportCommentsMigration());
        migrations.runPending();
        repository = new JdbcReportRepository(dataSource, IMMEDIATE);
    }

    @AfterEach
    void close() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    @Test
    void theOneWaitingLongestComesFirst() {
        UUID alina = UUID.randomUUID();
        Instant now = Instant.ofEpochMilli(1_000_000);
        Report later = file(UUID.randomUUID(), alina, now.plusSeconds(60));
        Report earlier = file(UUID.randomUUID(), alina, now);
        Report closed = file(UUID.randomUUID(), alina, now.minusSeconds(60));
        repository.updateIfOpen(closed.close(ReportStatus.REJECTED, null, "Mod", null, now)).join();
        repository.updateIfOpen(later.claim(UUID.randomUUID(), "Mod", now)).join();

        assertEquals(List.of(earlier.id(), later.id()), repository.findWaiting(10).join().stream().map(Report::id).toList());
        assertEquals(1, repository.findWaiting(1).join().size());
    }

    @Test
    void commentsBelongToTheirReportInTheOrderTheyWereWritten() {
        JdbcReportCommentRepository comments = new JdbcReportCommentRepository(dataSource, IMMEDIATE);
        UUID mod = UUID.randomUUID();
        Instant now = Instant.ofEpochMilli(1_000_000);
        comments.add(new ReportComment(0, 9, mod, "Mod", "Waiting for his answer", now)).join();
        comments.add(new ReportComment(0, 9, null, "CONSOLE", "He has answered", now.plusSeconds(5))).join();
        comments.add(new ReportComment(0, 10, mod, "Mod", "Another one", now)).join();

        List<ReportComment> found = comments.of(9).join();

        assertEquals(List.of("Waiting for his answer", "He has answered"), found.stream().map(ReportComment::text).toList());
        assertEquals(mod, found.get(0).authorId());
        assertNull(found.get(1).authorId());
        assertEquals(now, found.get(0).createdAt());
    }

    /** Two staff members read the same open report: whoever closes it first decides. */
    @Test
    void aClosedReportIsNotOverwritten() {
        Instant now = Instant.ofEpochMilli(1_000);
        Report open = file(UUID.randomUUID(), UUID.randomUUID(), now);

        assertTrue(repository.updateIfOpen(open.claim(UUID.randomUUID(), "Alex", now)).join());
        assertTrue(repository.updateIfOpen(open.close(ReportStatus.RESOLVED, UUID.randomUUID(), "Alex", "banned", now)).join());
        assertFalse(repository.updateIfOpen(open.claim(UUID.randomUUID(), "Mod", now)).join());

        Report stored = repository.findById(open.id()).join().orElseThrow();
        assertEquals(ReportStatus.RESOLVED, stored.status());
        assertEquals("banned", stored.resolution());
    }

    @Test
    void countsWhatIsAboutSomebodyAndWhatTheyFiled() {
        UUID paula = UUID.randomUUID();
        UUID griefer = UUID.randomUUID();
        Instant now = Instant.ofEpochMilli(1_000);
        repository.save(file(paula, griefer, now).claim(UUID.randomUUID(), "Alex", now)).join();
        repository.save(file(paula, griefer, now).close(ReportStatus.RESOLVED, UUID.randomUUID(), "Alex", null, now)).join();
        repository.save(file(griefer, paula, now).close(ReportStatus.REJECTED, UUID.randomUUID(), "Alex", null, now)).join();
        file(UUID.randomUUID(), griefer, now);

        assertEquals(Map.of(ReportStatus.OPEN, 1, ReportStatus.CLAIMED, 1, ReportStatus.RESOLVED, 1), repository.countsAbout(griefer).join());
        assertEquals(new ReportTally(2, 1, 1), new ReportService(repository, Clock.systemUTC(), id -> false).tallyBy(paula).join());
        assertEquals(new ReportTally(1, 0, 0), new ReportService(repository, Clock.systemUTC(), id -> false).tallyAbout(paula).join());
        assertEquals(Map.of(), repository.countsAbout(UUID.randomUUID()).join());
    }

    private Report file(UUID reporter, UUID target, Instant at) {
        return repository.save(Report.open(reporter, "Steve", target, "Griefer", "griefing", "world", 1.0, 64.0, 1.0, null, at)).join();
    }
}
