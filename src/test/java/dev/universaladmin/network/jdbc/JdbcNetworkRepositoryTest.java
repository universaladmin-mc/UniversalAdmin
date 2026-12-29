package dev.universaladmin.network.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.network.NetworkRepository.MessageRow;
import dev.universaladmin.network.NetworkRepository.PlayerRow;
import dev.universaladmin.network.NetworkRepository.ServerRow;
import dev.universaladmin.network.NetworkSchemaMigration;
import dev.universaladmin.network.NetworkVanishMigration;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.DatabaseOutage;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransactionRollbackException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The network tables against a real SQLite file - same portable SQL that runs against MySQL. */
class JdbcNetworkRepositoryTest {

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

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @TempDir
    Path dir;

    private DataSource dataSource;
    private JdbcNetworkRepository repository;

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("network.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
        migrations.register(new NetworkSchemaMigration());
        migrations.register(new NetworkVanishMigration());
        migrations.runPending();
        repository = new JdbcNetworkRepository(dataSource, IMMEDIATE);
    }

    @Test
    void readsTheDatabaseClock() {
        // SQLite runs on this machine: the same clock.
        assertTrue(repository.clockOffset().join().abs().toMillis() < 2000);
    }

    @AfterEach
    void closeDatabase() throws Exception {
        // Windows cannot delete the temp directory while the file is open.
        if (dataSource instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }

    private static ServerRow server(String name, int players) {
        return new ServerRow(name, players, 100, 19.9, "1.1.0", NOW, NOW);
    }

    @Test
    void heartbeatInsertsThenUpdatesTheServerAndReplacesItsPlayers() {
        UUID steve = UUID.randomUUID();
        UUID alex = UUID.randomUUID();
        repository.heartbeat(server("lobby", 2), List.of(
                new PlayerRow(steve, "Steve", "lobby", NOW), new PlayerRow(alex, "Alex", "lobby", NOW))).join();
        repository.heartbeat(server("lobby", 1), List.of(new PlayerRow(steve, "Steve", "lobby", NOW))).join();

        List<ServerRow> servers = repository.servers().join();
        assertEquals(1, servers.size());
        assertEquals(1, servers.get(0).onlinePlayers());
        assertEquals(List.of("Steve"), repository.players().join().stream().map(PlayerRow::name).toList());
    }

    @Test
    void storesWhetherAPlayerIsVanished() {
        UUID steve = UUID.randomUUID();
        UUID alex = UUID.randomUUID();
        repository.heartbeat(server("lobby", 1), List.of(
                new PlayerRow(steve, "Steve", "lobby", NOW, true), new PlayerRow(alex, "Alex", "lobby", NOW))).join();

        List<PlayerRow> players = repository.players().join();
        assertEquals(List.of(false, true), players.stream().map(PlayerRow::vanished).toList()); // ordered by name
    }

    private String whereIs(UUID player) {
        List<PlayerRow> rows = repository.players().join().stream().filter(row -> row.playerId().equals(player)).toList();
        assertTrue(rows.size() <= 1);
        return rows.isEmpty() ? "nowhere" : rows.getFirst().server();
    }

    @Test
    void aPlayerIsOnTheServerTheyJoinedLastWhoeverReportsLast() {
        UUID steve = UUID.randomUUID();
        List<PlayerRow> onLobby = List.of(new PlayerRow(steve, "Steve", "lobby", NOW.minusSeconds(3)));
        List<PlayerRow> onSurvival = List.of(new PlayerRow(steve, "Steve", "survival", NOW.minusSeconds(1)));
        repository.heartbeat(server("lobby", 1), onLobby).join();
        repository.heartbeat(server("survival", 1), onSurvival).join();
        assertEquals("survival", whereIs(steve));

        repository.heartbeat(server("lobby", 1), onLobby).join();
        assertEquals("survival", whereIs(steve), "the lobby has not noticed yet that they left");
        repository.heartbeat(server("lobby", 0), List.of()).join();
        assertEquals("survival", whereIs(steve));

        repository.heartbeat(server("survival", 0), List.of()).join();
        assertEquals("nowhere", whereIs(steve));
    }

    /** Servers before 2.6 write the time of their own clock. */
    @Test
    void aServerWhoseClockIsFarAheadDoesNotKeepSomebodyWhoMovedOn() {
        UUID steve = UUID.randomUUID();
        repository.heartbeat(server("survival", 1), List.of(new PlayerRow(steve, "Steve", "survival", NOW.plusSeconds(600)))).join();

        repository.heartbeat(server("lobby", 1), List.of(new PlayerRow(steve, "Steve", "lobby", NOW))).join();

        assertEquals("lobby", whereIs(steve));
    }

    /** Two servers wrote the same player at the same moment, and MySQL chose this one to give way. */
    @Test
    void aReportThatHadToGiveWayIsWrittenAgain() throws Exception {
        SQLException deadlock = new SQLTransactionRollbackException("Deadlock found when trying to get lock; try restarting transaction", "40001", 1213);
        DataSource busy = mock(DataSource.class);
        AtomicInteger refusals = new AtomicInteger(2);
        when(busy.getConnection()).thenAnswer(call -> {
            Connection real = dataSource.getConnection();
            Connection connection = mock(Connection.class, delegatesTo(real));
            doAnswer(commit -> {
                if (refusals.getAndDecrement() > 0) {
                    throw deadlock;
                }
                real.commit();
                return null;
            }).when(connection).commit();
            return connection;
        });
        UUID steve = UUID.randomUUID();
        List<PlayerRow> players = List.of(new PlayerRow(steve, "Steve", "lobby", NOW));

        new JdbcNetworkRepository(busy, IMMEDIATE).heartbeat(server("lobby", 1), players).join();
        assertEquals("lobby", whereIs(steve));

        refusals.set(Integer.MAX_VALUE);
        assertSame(deadlock, assertThrows(NetworkStorageException.class,
                () -> new JdbcNetworkRepository(busy, IMMEDIATE).heartbeat(server("lobby", 1), players)).getCause());
        assertTrue(Integer.MAX_VALUE - refusals.get() < 10, "not forever");
    }

    /** The pool then closes the connection, and undoing the rest fails with nothing but "Connection is closed". */
    @Test
    void aReportCutOffInTheMiddleIsAnOutage() throws Exception {
        DataSource cut = mock(DataSource.class);
        when(cut.getConnection()).thenAnswer(call -> {
            Connection connection = mock(Connection.class, delegatesTo(dataSource.getConnection()));
            doAnswer(commit -> {
                SQLException closed = new SQLException("Connection is closed");
                doThrow(closed).when(connection).rollback();
                doThrow(closed).when(connection).setAutoCommit(anyBoolean());
                throw new SQLNonTransientConnectionException("Socket error", "08000");
            }).when(connection).commit();
            return connection;
        });

        assertTrue(DatabaseOutage.isLostConnection(assertThrows(NetworkStorageException.class,
                () -> new JdbcNetworkRepository(cut, IMMEDIATE).heartbeat(server("lobby", 0), List.of()))));
    }

    @Test
    void whatChangesAboutAPlayerIsWritten() {
        UUID steve = UUID.randomUUID();
        repository.heartbeat(server("lobby", 1), List.of(new PlayerRow(steve, "Steve", "lobby", NOW))).join();

        PlayerRow vanished = new PlayerRow(steve, "Steve", "lobby", NOW, true);
        repository.heartbeat(server("lobby", 0), List.of(vanished)).join();
        assertEquals(List.of(vanished), repository.players().join());

        PlayerRow again = new PlayerRow(steve, "Steve2", "lobby", NOW.plusSeconds(5));
        repository.heartbeat(server("lobby", 1), List.of(again)).join();
        assertEquals(List.of(again), repository.players().join());
    }

    @Test
    void removeServerDropsItAndItsPlayers() {
        repository.heartbeat(server("lobby", 1), List.of(new PlayerRow(UUID.randomUUID(), "Steve", "lobby", NOW))).join();
        repository.heartbeat(server("survival", 0), List.of()).join();

        repository.removeServer("lobby").join();

        assertEquals(List.of("survival"), repository.servers().join().stream().map(ServerRow::name).toList());
        assertTrue(repository.players().join().isEmpty());
    }

    @Test
    void messagesReachEveryOtherServerOrJustTheAddressedOne() {
        assertEquals(0L, repository.latestMessageId().join());
        repository.publish("lobby", null, "chat.staff", "{\"m\":\"hi\"}", NOW).join();
        repository.publish("lobby", "survival", "core.arrival", "{}", NOW).join();
        repository.publish("survival", null, "chat.staff", "{\"m\":\"hey\"}", NOW).join();

        List<MessageRow> forSurvival = repository.messagesSince(0, "survival", 100).join();
        assertEquals(List.of("chat.staff", "core.arrival"), forSurvival.stream().map(MessageRow::topic).toList());

        List<MessageRow> forCreative = repository.messagesSince(0, "creative", 100).join();
        assertEquals(2, forCreative.size());

        long latest = repository.latestMessageId().join();
        assertTrue(repository.messagesSince(latest, "creative", 100).join().isEmpty());
    }

    @Test
    void pruneDeletesOldMessagesOnly() {
        repository.publish("lobby", null, "old", "{}", NOW.minusSeconds(600)).join();
        repository.publish("lobby", null, "new", "{}", NOW).join();

        assertEquals(1, repository.pruneMessages(NOW.minusSeconds(300)).join());
        assertEquals(List.of("new"), repository.messagesSince(0, "survival", 100).join().stream().map(MessageRow::topic).toList());
    }
}
