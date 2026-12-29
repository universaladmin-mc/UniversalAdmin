package dev.universaladmin.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.modules.schedule.Kinds;
import dev.universaladmin.modules.schedule.ScheduleMigration;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.ScheduleService;
import dev.universaladmin.modules.schedule.TaskDraft;
import dev.universaladmin.modules.schedule.TaskHost;
import dev.universaladmin.modules.schedule.jdbc.JdbcScheduleRepository;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A server of a network without {@code network.server-name}, over several
 * starts, with a real database and a real data folder; only the proxy is
 * played by the test. What it did - here with a scheduled restart - has to be found
 * again when it starts and nobody has joined yet, as every server does at
 * night.
 */
class UnnamedServerTest {

    private static final Logger LOGGER = Logger.getLogger("test");
    private static final Key RESTART = Key.of("test", "restart");
    private static final Instant EVENING = Instant.parse("2026-06-10T19:00:00Z");

    @TempDir
    private Path folder;
    private final Plugin plugin = mock(Plugin.class, RETURNS_DEEP_STUBS);
    private final NetworkRepository servers = mock(NetworkRepository.class);
    private final TaskScheduler scheduler = mock(TaskScheduler.class);
    private DataSource database;

    private record Started(DefaultNetworkService network, ScheduleService schedule) {
    }

    @BeforeEach
    void setUp() throws Exception {
        when(plugin.getDataFolder()).thenReturn(folder.toFile());
        when(plugin.getServer().getPort()).thenReturn(25566);
        when(scheduler.runAsync(any())).thenAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return CompletableFuture.completedFuture(null);
        });
        when(scheduler.supplyAsync(any())).thenAnswer(call ->
                CompletableFuture.completedFuture(call.<Supplier<?>>getArgument(0).get()));
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(scheduler).runOnMainThread(any());
        when(servers.publish(any(), any(), any(), any(), any())).thenReturn(CompletableFuture.completedFuture(null));
        when(servers.latestMessageId()).thenReturn(CompletableFuture.completedFuture(0L));
        database = DataSourceFactory.create(DatabaseConfig.sqlite("network.db"), folder);
        MigrationRunner migrations = new MigrationRunner(database, LOGGER);
        migrations.register(new ScheduleMigration());
        migrations.runPending();
    }

    @AfterEach
    void close() throws Exception {
        ((AutoCloseable) database).close();
    }

    private Started start(Instant now) {
        DefaultNetworkService network = new DefaultNetworkService(plugin, servers, scheduler, LOGGER, "2.4.0", true, "",
                Duration.ofSeconds(1), () -> true, player -> false);
        TaskKindRegistry registry = new TaskKindRegistry();
        TaskKind restart = mock(TaskKind.class);
        when(restart.id()).thenReturn(RESTART);
        when(restart.lead(any())).thenReturn(Duration.ZERO);
        when(restart.unavailable()).thenReturn(Optional.empty());
        registry.register(restart);
        ScheduleService schedule = new ScheduleService(new JdbcScheduleRepository(database, scheduler, LOGGER), new Kinds(registry, LOGGER),
                mock(TaskHost.class), network, scheduler, Clock.fixed(now, ZoneOffset.UTC), () -> ZoneOffset.UTC, LOGGER);
        schedule.reload().join();
        return new Started(network, schedule);
    }

    @Test
    void aSkippedNightIsStillSkippedAfterARestartWithoutPlayers() {
        Started first = start(EVENING);
        assertEquals("server-25566", first.network().serverName());
        long id = first.schedule().create(new TaskDraft("Restart", null, new SchedulePlan.Daily(List.of(LocalTime.of(20, 0))),
                RESTART, TaskOptions.NONE), "Admin").join().id();

        first.network().adoptProxyName("lobby");
        first.schedule().tick();
        first.schedule().skip(id, "Admin");

        Started again = start(EVENING.plusSeconds(600));
        assertEquals("lobby", again.network().serverName(), "before anybody has joined");
        assertEquals(Instant.parse("2026-06-11T20:00:00Z"), again.schedule().task(id).orElseThrow().next());
    }

    @Test
    void aTaskOfThisServerWaitsOnlyUntilTheNameWasKnownOnce() {
        Started first = start(EVENING);
        long id = first.schedule().create(new TaskDraft("Restart", "lobby", new SchedulePlan.Daily(List.of(LocalTime.of(20, 0))),
                RESTART, TaskOptions.NONE), "Admin").join().id();
        assertFalse(first.schedule().task(id).orElseThrow().here());
        assertFalse(first.network().serverNameKnown(), "why the menu says it waits");

        first.network().adoptProxyName("lobby");
        first.schedule().tick();
        assertEquals(Instant.parse("2026-06-10T20:00:00Z"), first.schedule().task(id).orElseThrow().next());

        assertEquals(Instant.parse("2026-06-10T20:00:00Z"), start(EVENING.plusSeconds(600)).schedule().task(id).orElseThrow().next());
    }
}
