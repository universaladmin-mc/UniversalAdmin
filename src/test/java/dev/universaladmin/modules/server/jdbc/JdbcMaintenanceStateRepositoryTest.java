package dev.universaladmin.modules.server.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.server.MaintenanceScopeMigration;
import dev.universaladmin.modules.server.MaintenanceState;
import dev.universaladmin.modules.server.ServerMaintenanceMigration;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A real SQLite database, changed by several servers at once. */
class JdbcMaintenanceStateRepositoryTest {

    private static final String NETWORK = "network";

    private final ExecutorService threads = Executors.newFixedThreadPool(4);
    @TempDir
    private Path dir;
    private DataSource dataSource;
    private JdbcMaintenanceStateRepository repository;
    private DataSource dataSourceOfAnother;
    private JdbcMaintenanceStateRepository anotherServer;

    @BeforeEach
    void open() throws Exception {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("maintenance.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
        migrations.register(new ServerMaintenanceMigration());
        migrations.register(new MaintenanceScopeMigration());
        migrations.runPending();
        repository = new JdbcMaintenanceStateRepository(dataSource, new Threads());
        dataSourceOfAnother = DataSourceFactory.create(DatabaseConfig.sqlite("maintenance.db"), dir);
        anotherServer = new JdbcMaintenanceStateRepository(dataSourceOfAnother, new Threads());
    }

    @AfterEach
    void close() throws Exception {
        threads.shutdown();
        ((AutoCloseable) dataSource).close();
        ((AutoCloseable) dataSourceOfAnother).close();
    }

    @Test
    void theFirstChangeMakesARowAndTheNextOnesStartFromIt() {
        MaintenanceState on = new MaintenanceState(true, "Grüße", "<red>Bald", Set.of("alex", "ben"), Instant.ofEpochMilli(5), "Nora");

        assertEquals(Optional.of(on), repository.change(NETWORK, stored -> {
            assertEquals(null, stored);
            return on;
        }).join());
        assertEquals(Map.of(NETWORK, on), repository.load(Set.of(NETWORK, "server:lobby")).join());

        assertEquals(Optional.empty(), repository.change(NETWORK, stored -> null).join(), "left as it is");
        assertEquals(Map.of(NETWORK, on), repository.load(Set.of(NETWORK)).join());
    }

    /** Between reading and writing, another server does the same. */
    @Test
    void ifAnotherServerIsFasterTheChangeIsMadeToWhatItLeft() {
        for (String scope : List.of("first row", "row that is there")) {
            if (scope.startsWith("row")) {
                repository.change(scope, stored -> allowing(1, "alex")).join();
            }
            List<Set<String>> asked = new ArrayList<>();
            repository.change(scope, stored -> {
                asked.add(stored == null ? Set.of() : stored.allowedPlayers());
                if (asked.size() == 1) {
                    anotherServer.change(scope, adding("ben")).join();
                }
                return adding("carl").apply(stored);
            }).join();

            assertEquals(2, asked.size(), scope);
            assertTrue(asked.getLast().contains("ben"), scope);
            Set<String> stored = repository.load(Set.of(scope)).join().get(scope).allowedPlayers();
            assertTrue(stored.containsAll(Set.of("ben", "carl")), scope + ": " + stored);
        }
    }

    @Test
    void nothingIsLostHoweverManyChangeIt() {
        List<CompletableFuture<?>> changes = new ArrayList<>();
        IntStream.range(0, 40).forEach(number -> changes.add(
                (number % 2 == 0 ? repository : anotherServer).change(NETWORK, adding("player" + number))));
        changes.forEach(CompletableFuture::join);

        assertEquals(IntStream.range(0, 40).mapToObj(number -> "player" + number).collect(Collectors.toSet()),
                repository.load(Set.of(NETWORK)).join().get(NETWORK).allowedPlayers());
    }

    private static UnaryOperator<MaintenanceState> adding(String name) {
        return stored -> {
            Set<String> names = new TreeSet<>(stored == null ? Set.of() : stored.allowedPlayers());
            names.add(name);
            return allowing(stored == null ? 1 : stored.updatedAt().toEpochMilli() + 1, names.toArray(String[]::new));
        };
    }

    private static MaintenanceState allowing(long updatedAt, String... names) {
        return new MaintenanceState(true, null, null, Set.of(names), Instant.ofEpochMilli(updatedAt), "Nora");
    }

    private final class Threads implements TaskScheduler {
        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.supplyAsync(task, threads);
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            return CompletableFuture.runAsync(task, threads);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            throw new UnsupportedOperationException("not expected in this test");
        }

        @Override
        public void close() {
        }
    }
}
