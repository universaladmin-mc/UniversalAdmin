package dev.universaladmin.modules.moderation.jdbc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.modules.moderation.StaffModeSnapshot;
import dev.universaladmin.modules.moderation.StaffModeSnapshotMigration;
import dev.universaladmin.modules.moderation.StaffModeSnapshotScopeMigration;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.bukkit.GameMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Round-trips a real BLOB column through a real temp SQLite DB with a
 * <b>synthetic</b> byte[] payload, not real {@code ItemStack.serializeAsBytes()}
 * output - that call needs a live Paper server (same documented exclusion
 * {@code PlayerServiceTest} uses for {@code snapshot()}), so this test
 * proves the persistence layer (migration/dialect/column) works correctly,
 * independent of Bukkit item serialization itself.
 */
class JdbcStaffModeSnapshotRepositoryTest {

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

    @Test
    void savesFindsAndDeletesASnapshot(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("staff-mode.db"), dir);
        try {
            MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
            migrations.register(new StaffModeSnapshotMigration());
            migrations.register(new StaffModeSnapshotScopeMigration());
            migrations.runPending();

            JdbcStaffModeSnapshotRepository repository = new JdbcStaffModeSnapshotRepository(dataSource, IMMEDIATE, () -> "local");
            UUID playerId = UUID.randomUUID();
            byte[] syntheticInventoryData = "not-real-itemstack-bytes, just proving the BLOB round-trip".getBytes(StandardCharsets.UTF_8);
            Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
            StaffModeSnapshot snapshot = new StaffModeSnapshot(
                    playerId, syntheticInventoryData, GameMode.SURVIVAL, 0.5f, 12, true, false, createdAt);

            repository.save(snapshot).join();

            Optional<StaffModeSnapshot> loaded = repository.findById(playerId).join();
            assertTrue(loaded.isPresent());
            assertArrayEquals(syntheticInventoryData, loaded.get().inventoryData());
            assertEquals(GameMode.SURVIVAL, loaded.get().gameMode());
            assertEquals(12, loaded.get().level());
            assertTrue(loaded.get().allowFlight());
            assertFalse(loaded.get().flying());
            assertEquals(createdAt, loaded.get().createdAt());

            repository.deleteById(playerId).join();
            assertTrue(repository.findById(playerId).join().isEmpty());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    @Test
    void savingTwiceForTheSamePlayerUpdatesRatherThanDuplicates(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("staff-mode-upsert.db"), dir);
        try {
            MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
            migrations.register(new StaffModeSnapshotMigration());
            migrations.register(new StaffModeSnapshotScopeMigration());
            migrations.runPending();

            JdbcStaffModeSnapshotRepository repository = new JdbcStaffModeSnapshotRepository(dataSource, IMMEDIATE, () -> "local");
            UUID playerId = UUID.randomUUID();
            Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
            repository.save(new StaffModeSnapshot(playerId, "first".getBytes(StandardCharsets.UTF_8), GameMode.SURVIVAL, 0f, 0, false, false, now)).join();
            repository.save(new StaffModeSnapshot(playerId, "second".getBytes(StandardCharsets.UTF_8), GameMode.CREATIVE, 0f, 0, true, true, now)).join();

            assertEquals(1, repository.findAll().join().size());
            StaffModeSnapshot loaded = repository.findById(playerId).join().orElseThrow();
            assertArrayEquals("second".getBytes(StandardCharsets.UTF_8), loaded.inventoryData());
            assertEquals(GameMode.CREATIVE, loaded.gameMode());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** Two servers of a network, one MySQL: each gives back its own inventory. */
    @Test
    void everyServerKeepsItsOwnSnapshot(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("staff-mode-servers.db"), dir);
        try {
            MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
            migrations.register(new StaffModeSnapshotMigration());
            migrations.register(new StaffModeSnapshotScopeMigration());
            migrations.runPending();

            JdbcStaffModeSnapshotRepository lobby = new JdbcStaffModeSnapshotRepository(dataSource, IMMEDIATE, () -> "server:lobby");
            JdbcStaffModeSnapshotRepository survival = new JdbcStaffModeSnapshotRepository(dataSource, IMMEDIATE, () -> "server:survival");
            UUID playerId = UUID.randomUUID();
            StaffModeSnapshot inLobby = snapshot(playerId, "compass", Instant.ofEpochMilli(1_000));
            StaffModeSnapshot inSurvival = snapshot(playerId, "diamonds", Instant.ofEpochMilli(2_000));
            lobby.save(inLobby).join();
            assertTrue(survival.findById(playerId).join().isEmpty());
            survival.save(inSurvival).join();

            assertArrayEquals(inLobby.inventoryData(), lobby.findById(playerId).join().orElseThrow().inventoryData());
            assertArrayEquals(inSurvival.inventoryData(), survival.findById(playerId).join().orElseThrow().inventoryData());

            lobby.delete(inLobby).join();
            assertTrue(lobby.findById(playerId).join().isEmpty());
            assertTrue(survival.findById(playerId).join().isPresent());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    @Test
    void deletingAnOlderSnapshotLeavesTheCurrentOne(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("staff-mode-delete.db"), dir);
        try {
            MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
            migrations.register(new StaffModeSnapshotMigration());
            migrations.register(new StaffModeSnapshotScopeMigration());
            migrations.runPending();

            JdbcStaffModeSnapshotRepository repository = new JdbcStaffModeSnapshotRepository(dataSource, IMMEDIATE, () -> "local");
            UUID playerId = UUID.randomUUID();
            StaffModeSnapshot older = snapshot(playerId, "older", Instant.ofEpochMilli(1_000));
            StaffModeSnapshot current = snapshot(playerId, "current", Instant.ofEpochMilli(2_000));
            repository.save(older).join();
            repository.save(current).join();

            repository.delete(older).join();
            assertTrue(repository.findById(playerId).join().isPresent());
            repository.delete(current).join();
            assertTrue(repository.findById(playerId).join().isEmpty());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** MySQL answers a UNION of two tables whose collations differ with error 1271, and staff would not get their inventory back. */
    @Test
    void readsTheTwoTablesOneAfterTheOther(@TempDir Path dir) throws Exception {
        DataSource sqlite = DataSourceFactory.create(DatabaseConfig.sqlite("staff-mode-collations.db"), dir);
        try {
            MigrationRunner migrations = new MigrationRunner(sqlite, Logger.getLogger("test"));
            migrations.register(new StaffModeSnapshotMigration());
            migrations.register(new StaffModeSnapshotScopeMigration());
            migrations.runPending();
            DataSource mysql = mock(DataSource.class);
            when(mysql.getConnection()).thenAnswer(call -> withDifferentCollations(sqlite.getConnection()));
            JdbcStaffModeSnapshotRepository repository = new JdbcStaffModeSnapshotRepository(mysql, IMMEDIATE, () -> "server:lobby");
            UUID both = UUID.randomUUID();
            UUID onlyOld = UUID.randomUUID();
            saveAs110(sqlite, both, "old");
            saveAs110(sqlite, onlyOld, "armor");
            new JdbcStaffModeSnapshotRepository(sqlite, IMMEDIATE, () -> "local").save(snapshot(both, "before", Instant.ofEpochMilli(1_000))).join();
            assertEquals("before", inventory(repository.findById(both).join()), "from before network mode, but newer than the old table");
            new JdbcStaffModeSnapshotRepository(sqlite, IMMEDIATE, () -> "server:lobby").save(snapshot(both, "own", Instant.ofEpochMilli(2_000))).join();

            assertEquals("own", inventory(repository.findById(both).join()));
            assertEquals("armor", inventory(repository.findById(onlyOld).join()));
            assertTrue(repository.findById(UUID.randomUUID()).join().isEmpty());
            assertEquals(4, repository.findAll().join().size());
        } finally {
            ((AutoCloseable) sqlite).close();
        }
    }

    private static String inventory(Optional<StaffModeSnapshot> snapshot) {
        return new String(snapshot.orElseThrow().inventoryData(), StandardCharsets.UTF_8);
    }

    private static Connection withDifferentCollations(Connection real) throws SQLException {
        Connection connection = mock(Connection.class, delegatesTo(real));
        doAnswer(call -> {
            String sql = call.getArgument(0);
            if (sql.contains("ua_staff_snapshots") && sql.contains(" staff_mode_snapshots")) {
                throw new SQLException("Illegal mix of collations for operation 'UNION'", "HY000", 1271);
            }
            return real.prepareStatement(sql);
        }).when(connection).prepareStatement(anyString());
        return connection;
    }

    /**
     * The servers of a network are updated one after another: the first one
     * creates the new table while the others still store into the old one.
     * Their staff must find their inventory again whenever their server follows.
     */
    @Test
    void whatA110ServerStoredIsGivenBackWheneverItIsUpdated(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("staff-mode-rolling.db"), dir);
        try {
            UUID before = UUID.randomUUID();
            UUID after = UUID.randomUUID();
            MigrationRunner old = new MigrationRunner(dataSource, Logger.getLogger("test"));
            old.register(new StaffModeSnapshotMigration());
            old.runPending();
            saveAs110(dataSource, before, "armor");

            MigrationRunner first = new MigrationRunner(dataSource, Logger.getLogger("test"));
            first.register(new StaffModeSnapshotMigration());
            first.register(new StaffModeSnapshotScopeMigration());
            first.runPending();
            saveAs110(dataSource, after, "diamonds");
            MigrationRunner second = new MigrationRunner(dataSource, Logger.getLogger("test"));
            second.register(new StaffModeSnapshotMigration());
            second.register(new StaffModeSnapshotScopeMigration());
            second.runPending();

            JdbcStaffModeSnapshotRepository survival = new JdbcStaffModeSnapshotRepository(dataSource, IMMEDIATE, () -> "server:survival");
            assertEquals(2, survival.findAll().join().size());
            StaffModeSnapshot found = survival.findById(before).join().orElseThrow();
            assertArrayEquals("armor".getBytes(StandardCharsets.UTF_8), found.inventoryData());
            assertEquals(GameMode.ADVENTURE, found.gameMode());
            assertEquals(30, found.level());
            assertEquals(Instant.ofEpochMilli(1_000), found.createdAt());
            assertArrayEquals("diamonds".getBytes(StandardCharsets.UTF_8), survival.findById(after).join().orElseThrow().inventoryData());

            survival.delete(found).join();
            assertTrue(survival.findById(before).join().isEmpty(), "given back once");
            survival.deleteById(after).join();
            assertTrue(survival.findAll().join().isEmpty());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    @Test
    void theSnapshotOfThisServerComesBeforeAnOldOne(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("staff-mode-both.db"), dir);
        try {
            MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
            migrations.register(new StaffModeSnapshotMigration());
            migrations.register(new StaffModeSnapshotScopeMigration());
            migrations.runPending();
            UUID playerId = UUID.randomUUID();
            saveAs110(dataSource, playerId, "from the other server");
            JdbcStaffModeSnapshotRepository lobby = new JdbcStaffModeSnapshotRepository(dataSource, IMMEDIATE, () -> "server:lobby");
            lobby.save(snapshot(playerId, "compass", Instant.ofEpochMilli(2_000))).join();

            assertArrayEquals("compass".getBytes(StandardCharsets.UTF_8), lobby.findById(playerId).join().orElseThrow().inventoryData());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    private static void saveAs110(DataSource dataSource, UUID playerId, String content) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO staff_mode_snapshots
                            (player_id, inventory_data, gamemode, exp, level, allow_flight, flying, created_at)
                        VALUES (?, ?, 'ADVENTURE', 0.25, 30, FALSE, FALSE, 1000)
                        """)) {
            insert.setString(1, playerId.toString());
            insert.setBytes(2, content.getBytes(StandardCharsets.UTF_8));
            insert.executeUpdate();
        }
    }

    private static StaffModeSnapshot snapshot(UUID playerId, String content, Instant createdAt) {
        return new StaffModeSnapshot(playerId, content.getBytes(StandardCharsets.UTF_8), GameMode.SURVIVAL, 0f, 0, false, false, createdAt);
    }
}
