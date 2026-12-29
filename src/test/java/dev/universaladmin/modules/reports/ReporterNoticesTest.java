package dev.universaladmin.modules.reports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.reports.jdbc.JdbcReportRepository;
import dev.universaladmin.notice.PlayerNotices;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What a reporter who was gone by then is told about their report. */
class ReporterNoticesTest {

    @TempDir
    Path dir;

    private final UUID mia = UUID.randomUUID();
    private final ServiceRegistry services = new ServiceRegistry();
    private final PlayerNotices waiting = mock(PlayerNotices.class);
    private final SettingsService settings = mock(SettingsService.class);
    private DataSource dataSource;
    private ReportRepository repository;
    private ReporterNotices notices;

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("reports.db"), dir);
        MigrationRunner runner = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        runner.register(new ReportsMigration());
        runner.register(new ReportsServerMigration());
        runner.runPending();
        repository = new JdbcReportRepository(dataSource, new ImmediateScheduler());
        services.register(PlayerNotices.class, waiting);
        notices = new ReporterNotices(services, new ReportService(repository, Clock.systemUTC(), id -> false), settings, RealMessages.load("en_US"));
        when(settings.get(ReportsSettings.NOTIFY_REPORTER)).thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private Report report(String reason) {
        return repository.save(Report.open(mia, "Mia", UUID.randomUUID(), "RealNameOfTheNick", reason,
                null, null, null, null, null, Instant.now())).join();
    }

    private Report closed(Report report, ReportStatus status) {
        Report closed = report.close(status, UUID.randomUUID(), "SecretMod", "secret note", Instant.now());
        repository.updateIfOpen(closed).join();
        return closed;
    }

    @Test
    void theTextQuotesTheReasonAndGivesNothingAway() {
        Report resolved = closed(report("flies at spawn"), ReportStatus.RESOLVED);
        Report rejected = closed(report("x".repeat(100)), ReportStatus.REJECTED);
        Report open = report("still open");
        Map<Long, UnaryOperator<String>> texts = notices.texts(mia, List.of(resolved.id(), rejected.id(), open.id(), 999L)).join();

        assertEquals(java.util.Set.of(resolved.id(), rejected.id()), texts.keySet());
        assertEquals("<green>Your report \"<white>flies at spawn</white>\" was handled by the staff team an hour ago. Thank you!",
                texts.get(resolved.id()).apply("an hour ago"));
        assertEquals("<gray>Your report \"<white>" + "x".repeat(60) + "...</white>\" was reviewed an hour ago"
                + " - no action was needed this time. Thanks for helping!", texts.get(rejected.id()).apply("an hour ago"));
    }

    /** One server of a network that tells nobody neither keeps an answer from the others nor settles it. */
    @Test
    void whereReportersAreNotToldTheAnswerWaits() {
        when(settings.get(ReportsSettings.NOTIFY_REPORTER)).thenReturn(false);
        Report resolved = closed(report("flies at spawn"), ReportStatus.RESOLVED);
        notices.closed(resolved);

        verify(waiting).happened("report", resolved.id(), mia, resolved.updatedAt());
        assertFalse(notices.tellsHere());
        assertEquals(java.util.Set.of(resolved.id()), notices.texts(mia, List.of(resolved.id())).join().keySet());

        when(settings.get(ReportsSettings.NOTIFY_REPORTER)).thenReturn(true);
        assertTrue(notices.tellsHere());
    }
}
