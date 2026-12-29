package dev.universaladmin.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.network.NetworkRepository.PlayerRow;
import dev.universaladmin.network.jdbc.JdbcNetworkRepository;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/**
 * Who is on which server, with two servers on one real database: whatever they write runs in the background, and nothing
 * says which of it comes first. Each test plays every order there is, at the end of which the database has to be right.
 */
class NetworkPresenceTest {

    private static final long HEARTBEAT_DELAY = 1L;
    private static final UUID STEVE = UUID.randomUUID();
    private static final Instant START = Instant.parse("2026-12-29T20:00:00Z");

    private final Player steve = mock(Player.class);
    private Instant now = START;
    /** What is not done yet, of both servers. */
    private final List<Runnable> work = new ArrayList<>();
    /** Whoever is on the server that is acting. */
    private List<Player> online = List.of();
    @TempDir
    private Path folder;
    private DataSource dataSource;
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        when(steve.getUniqueId()).thenReturn(STEVE);
        when(steve.getName()).thenReturn("Steve");
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getTPS).thenReturn(new double[] {20});
        bukkit.when(Bukkit::getOnlinePlayers).thenAnswer(call -> List.copyOf(online));
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("network.db"), folder);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
        migrations.register(new NetworkSchemaMigration());
        migrations.register(new NetworkVanishMigration());
        migrations.runPending();
    }

    @AfterEach
    void closeDatabase() throws Exception {
        bukkit.close();
        if (dataSource instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }

    /** One server of the network; its clock is {@code skew} ahead of the database server's. */
    private final class TestServer {

        private final List<Player> players = new ArrayList<>();
        private final DefaultNetworkService network;
        private Runnable heartbeat;

        TestServer(String name, Duration skew) {
            Plugin plugin = mock(Plugin.class, RETURNS_DEEP_STUBS);
            when(plugin.getDataFolder()).thenReturn(folder.toFile());
            when(plugin.getServer().getScheduler().runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong())).thenAnswer(call -> {
                if (call.<Long>getArgument(2) == HEARTBEAT_DELAY) {
                    heartbeat = call.getArgument(1);
                }
                return mock(BukkitTask.class);
            });
            NetworkRepository repository = mock(NetworkRepository.class, delegatesTo(new JdbcNetworkRepository(dataSource, new Background())));
            doAnswer(call -> CompletableFuture.completedFuture(skew.negated())).when(repository).clockOffset();
            network = new DefaultNetworkService(plugin, repository, new Background(), Logger.getLogger("test"), "2.6.0", true, name,
                    Duration.ofSeconds(1), () -> false, player -> false, new Clock() {
                        @Override
                        public Instant instant() {
                            return now.plus(skew);
                        }

                        @Override
                        public ZoneOffset getZone() {
                            return ZoneOffset.UTC;
                        }

                        @Override
                        public Clock withZone(java.time.ZoneId zone) {
                            return this;
                        }
                    });
            network.start();
        }

        void joins() {
            players.add(steve);
            acts(() -> network.playerJoined(steve));
        }

        /** The server still lists somebody as online while it says that they leave. */
        void leaves() {
            acts(() -> network.playerLeft(steve));
            players.remove(steve);
        }

        void beats() {
            acts(heartbeat);
        }

        private void acts(Runnable what) {
            online = players;
            what.run();
        }
    }

    /** Work in the background: done whenever the test says so. */
    private final class Background implements TaskScheduler {

        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            CompletableFuture<T> future = new CompletableFuture<>();
            work.add(() -> future.complete(task.get()));
            return future;
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            return supplyAsync(() -> {
                task.run();
                return null;
            });
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    }

    /** Which of the things that can happen next does, one number for each step; the next way to do it comes from {@link #next}. */
    private static final class Order {

        private final List<Integer> chosen = new ArrayList<>();
        private final List<Integer> possible = new ArrayList<>();
        private int step;

        int choose(int choices) {
            if (step == chosen.size()) {
                chosen.add(0);
                possible.add(choices);
            }
            return chosen.get(step++);
        }

        boolean next() {
            step = 0;
            while (!chosen.isEmpty()) {
                int last = chosen.size() - 1;
                if (chosen.get(last) + 1 < possible.get(last)) {
                    chosen.set(last, chosen.get(last) + 1);
                    return true;
                }
                chosen.removeLast();
                possible.removeLast();
            }
            return false;
        }
    }

    /**
     * Plays {@code events}, a second apart, in every order with the work they leave behind, and checks who is where.
     *
     * @param before what has happened and is written down
     */
    private void inEveryOrder(String expected, Duration skew, Consumer<Map<String, TestServer>> before, List<Consumer<Map<String, TestServer>>> events) {
        Order order = new Order();
        List<String> wrong = new ArrayList<>();
        int played = 0;
        do {
            now = START;
            execute("DELETE FROM ua_network_players");
            Map<String, TestServer> servers = Map.of("lobby", new TestServer("lobby", skew), "survival", new TestServer("survival", Duration.ZERO));
            before.accept(servers);
            finishWork();
            List<Consumer<Map<String, TestServer>>> left = new ArrayList<>(events);
            while (!left.isEmpty() || !work.isEmpty()) {
                int choice = order.choose(work.size() + (left.isEmpty() ? 0 : 1));
                if (choice < work.size()) {
                    work.remove(choice).run();
                } else {
                    now = now.plusSeconds(1);
                    left.removeFirst().accept(servers);
                }
            }
            played++;
            String where = whereSteveIs();
            if (!where.equals(expected)) {
                wrong.add(order.chosen + ": " + where);
            }
        } while (order.next());
        assertTrue(played > 1);
        assertEquals(List.of(), wrong, wrong.size() + " of " + played + " orders are wrong");
    }

    private void finishWork() {
        while (!work.isEmpty()) {
            work.removeFirst().run();
        }
    }

    private String whereSteveIs() {
        CompletableFuture<List<PlayerRow>> players = new JdbcNetworkRepository(dataSource, new Background()).players();
        finishWork();
        return players.join().stream().map(PlayerRow::server).findFirst().orElse("nowhere");
    }

    private void execute(String sql) {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Consumer<Map<String, TestServer>> on(String server, Consumer<TestServer> what) {
        return servers -> what.accept(servers.get(server));
    }

    @Test
    void whoeverLogsInAgainIsThere() {
        inEveryOrder("lobby", Duration.ZERO, on("lobby", TestServer::joins), List.of(on("lobby", TestServer::leaves), on("lobby", TestServer::joins)));
    }

    @Test
    void aHeartbeatFromBeforeSomebodyJoinedDoesNotRemoveThem() {
        inEveryOrder("lobby", Duration.ZERO, on("lobby", TestServer::beats), List.of(on("lobby", TestServer::beats), on("lobby", TestServer::joins)));
    }

    @Test
    void whoeverChangesServersIsOnTheNewOne() {
        inEveryOrder("survival", Duration.ZERO, on("lobby", TestServer::joins),
                List.of(on("lobby", TestServer::beats), on("survival", TestServer::joins), on("lobby", TestServer::leaves)));
    }

    @Test
    void whoeverLeavesIsGone() {
        inEveryOrder("nowhere", Duration.ZERO, on("lobby", TestServer::beats),
                List.of(on("lobby", TestServer::joins), on("lobby", TestServer::beats), on("lobby", TestServer::leaves)));
    }

    @Test
    void whoeverGoesThereAndBackIsBack() {
        inEveryOrder("lobby", Duration.ZERO, on("lobby", TestServer::joins), List.of(
                on("survival", TestServer::joins), on("lobby", TestServer::leaves), on("lobby", TestServer::joins), on("survival", TestServer::leaves)));
    }

    /** The lobby's clock is wrong by more than somebody stays there. */
    @Test
    void clocksThatDifferChangeNothing() {
        for (Duration skew : List.of(Duration.ofSeconds(5), Duration.ofSeconds(-5), Duration.ofMinutes(-10))) {
            inEveryOrder("survival", skew, on("lobby", TestServer::joins),
                    List.of(on("lobby", TestServer::beats), on("survival", TestServer::joins), on("lobby", TestServer::leaves)));
            inEveryOrder("lobby", skew, on("survival", TestServer::joins),
                    List.of(on("survival", TestServer::beats), on("lobby", TestServer::joins), on("survival", TestServer::leaves)));
        }
    }

    /** The other server still runs 2.5: it writes who came and who left one by one, and takes everybody it has. */
    @Test
    void aServerBefore26InTheSameNetworkGoesOnWorking() {
        Consumer<Map<String, TestServer>> joinsOld = servers -> work.add(() -> oldServerHas(now));
        Consumer<Map<String, TestServer>> leavesOld = servers -> work.add(() ->
                execute("DELETE FROM ua_network_players WHERE player_id = '" + STEVE + "' AND server = 'old'"));

        inEveryOrder("old", Duration.ZERO, on("lobby", TestServer::joins), List.of(on("lobby", TestServer::beats), on("lobby", TestServer::leaves), joinsOld));
        inEveryOrder("lobby", Duration.ZERO, joinsOld, List.of(on("lobby", TestServer::beats), on("lobby", TestServer::joins), leavesOld));
    }

    /** The statements of 2.5, which adds up to: whoever wrote last has the player. */
    private void oldServerHas(Instant joined) {
        execute("DELETE FROM ua_network_players WHERE player_id = '" + STEVE + "'");
        execute("INSERT INTO ua_network_players (player_id, name, server, joined_at, vanished) VALUES ('" + STEVE + "', 'Steve', 'old', "
                + joined.toEpochMilli() + ", 0)");
    }
}
