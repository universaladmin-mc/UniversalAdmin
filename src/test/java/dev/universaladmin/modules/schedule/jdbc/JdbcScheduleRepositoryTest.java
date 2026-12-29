package dev.universaladmin.modules.schedule.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.schedule.ScheduleMigration;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskState;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A real SQLite database: tasks with their options, and one state per task and server. */
class JdbcScheduleRepositoryTest {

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
    private JdbcScheduleRepository repository;

    @BeforeEach
    void open() throws Exception {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("schedule.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
        migrations.register(new ScheduleMigration());
        migrations.runPending();
        Logger logger = Logger.getLogger("schedule-repository-test");
        logger.setLevel(Level.OFF);
        repository = new JdbcScheduleRepository(dataSource, IMMEDIATE, logger);
    }

    @AfterEach
    void close() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    @Test
    void storesChangesAndDeletesTasks() {
        ScheduledTask created = repository.save(task("Nightly restart", null)).join();
        assertTrue(created.id() > 0);
        assertEquals(created, repository.findById(created.id()).join().orElseThrow());

        ScheduledTask changed = new ScheduledTask(created.id(), "Wartung", "survival", false, new SchedulePlan.Every(90),
                Key.core("maintenance"), TaskOptions.NONE.with("reason", "Grüße \"x\"\nzwei").with("kick", false), "Admin", created.createdAt(), created.updatedAt().plusSeconds(5));
        assertTrue(repository.update(changed).join());
        assertEquals(List.of(changed), repository.findAll().join());
        assertTrue(repository.update(changed).join(), "nothing new is not nothing there");

        repository.deleteById(created.id()).join();
        assertTrue(repository.findAll().join().isEmpty());
        assertFalse(repository.update(changed).join(), "deleted on another server");
        assertTrue(repository.findAll().join().isEmpty());
    }

    @Test
    void everyServerHasItsOwnState() {
        Instant planned = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        TaskState lobby = new TaskState(1, "server:lobby", "daily 04:00", planned, null, planned.plusSeconds(1800), planned.minusSeconds(900),
                TaskOutcome.done(MessageKey.of("server.task.restart.started"), "04:00", "Grüße, \"x\""), 2);
        TaskState survival = TaskState.fresh(1, "server:survival");
        repository.saveState(lobby).join();
        repository.saveState(survival).join();

        assertEquals(List.of(lobby), repository.findStates("server:lobby").join());
        assertEquals(List.of(survival), repository.findStates("server:survival").join());

        TaskState next = new TaskState(1, "server:lobby", "daily 04:00", planned, planned.plusSeconds(60), null, planned,
                TaskOutcome.failed(MessageKey.of("schedule.result.error")), 0);
        repository.saveState(next).join();
        assertEquals(List.of(next), repository.findStates("server:lobby").join());

        repository.deleteById(1L).join();
        assertTrue(repository.findStates("server:lobby").join().isEmpty());
    }

    @Test
    void aTaskOfAnExtensionThatIsGoneIsKept() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        ScheduledTask backup = repository.save(new ScheduledTask(0, "Backup", null, true, new SchedulePlan.Every(60),
                Key.of("my-backup", "world.create"), TaskOptions.NONE.with("world", "world"), "Admin", now, now)).join();

        assertEquals(List.of(backup), repository.findAll().join());
    }

    @Test
    void aRowOfANewerVersionIsLeftOut() throws Exception {
        ScheduledTask known = repository.save(task("Restart", null)).join();
        ScheduledTask unknown = repository.save(task("Something new", null)).join();
        ScheduledTask broken = repository.save(task("Edited by hand", null)).join();
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE ua_schedule_tasks SET time_plan = 'lunar 3' WHERE id = " + unknown.id());
            statement.executeUpdate("UPDATE ua_schedule_tasks SET task_options = 'not json' WHERE id = " + broken.id());
        }

        assertEquals(List.of(known), repository.findAll().join());
    }

    private static ScheduledTask task(String name, String server) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        return new ScheduledTask(0, name, server, true, new SchedulePlan.Daily(List.of(LocalTime.of(4, 0))),
                Key.core("restart"), TaskOptions.NONE.with("warnings", "15m, 1m"), "Admin", now, now);
    }
}
