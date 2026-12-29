package dev.universaladmin.modules.backups.jdbc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupRepository;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.BackupsMigration;
import dev.universaladmin.modules.backups.DeathDrops;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.modules.backups.StoredInventory;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Both repositories of the module against a real SQLite database. */
class JdbcBackupsTest {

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
    private static final StoredInventory ITEMS = new StoredInventory(new byte[] {1, 0, -1}, new byte[0]);

    @TempDir
    private Path dir;
    private DataSource dataSource;
    private JdbcBackupRepository backups;
    private JdbcRestoreOrderRepository orders;
    private final UUID steve = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @BeforeEach
    void open() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("backups.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getLogger("test"));
        migrations.register(new BackupsMigration());
        migrations.runPending();
        backups = new JdbcBackupRepository(dataSource, IMMEDIATE);
        orders = new JdbcRestoreOrderRepository(dataSource, IMMEDIATE);
    }

    @AfterEach
    void close() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private BackupSummary death(String message) {
        return new BackupSummary(0, steve, "Steve", BackupCause.DEATH, now, new BackupSummary.Place("survival", "world_nether", 1.25, -3.0, 1e6),
                new BackupSummary.Vitals(31, 0.5f, 0, 17, "SURVIVAL"), new BackupSummary.Counts(65, 2, 1),
                new BackupSummary.Death(message, "Zombie", DeathDrops.KEPT), null, 0, null, null);
    }

    private BackupSummary simple(UUID player, BackupCause cause, Instant at) {
        return backups.insert(new BackupSummary(0, player, "Player", cause, at, new BackupSummary.Place(null, null, null, null, null),
                new BackupSummary.Vitals(0, 0, 20, 20, "SURVIVAL"), new BackupSummary.Counts(1, 1, 0), null, "Admin", 0, null, null),
                "print-" + at.toEpochMilli(), ITEMS).join();
    }

    private RestoreOrder order(UUID player, BackupSummary backup) {
        return new RestoreOrder(player, "Steve", backup.id(), RestoreScope.ENDER_CHEST, "survival", "Admin", alex, now);
    }

    @Test
    void everythingComesBackAsItWasStored() {
        byte[] large = new byte[3_000_000]; // more than a BLOB of MySQL would hold
        new Random(1).nextBytes(large);

        BackupSummary saved = backups.insert(death("Steve was slain 💀"), "print", new StoredInventory(large, new byte[] {7})).join();

        assertTrue(saved.id() > 0);
        assertEquals(saved, backups.findById(saved.id()).join().orElseThrow());
        assertEquals(List.of(saved), backups.find(steve, BackupCause.DEATH, 10).join());
        assertEquals(new BackupRepository.Newest(saved, "print"), backups.newest(steve).join().orElseThrow());
        StoredInventory items = backups.loadItems(saved.id()).join().orElseThrow();
        assertArrayEquals(large, items.inventory());
        assertArrayEquals(new byte[] {7}, items.enderChest());
        assertTrue(backups.loadItems(99).join().isEmpty());
        assertTrue(backups.newest(alex).join().isEmpty());
    }

    /** MySQL commits every table on its own: a server killed in between starts the migration once more. */
    @Test
    void theMigrationCanRunAgainWithoutLosingAnything() throws Exception {
        BackupSummary saved = simple(steve, BackupCause.QUIT, now);

        try (Connection connection = dataSource.getConnection()) {
            new BackupsMigration().migrate(connection);
        }

        assertEquals(saved, backups.findById(saved.id()).join().orElseThrow());
    }

    @Test
    void missingDetailsStayMissing() {
        BackupSummary saved = simple(steve, BackupCause.MANUAL, now);

        assertEquals(saved, backups.findById(saved.id()).join().orElseThrow());
        assertEquals(null, saved.death());
    }

    @Test
    void aDeathMessageOfAnyLengthFits() {
        BackupSummary saved = backups.insert(death("x".repeat(511) + "💀" + "y".repeat(5000)), "print", ITEMS).join();

        assertEquals("x".repeat(511), backups.findById(saved.id()).join().orElseThrow().death().message());
    }

    @Test
    void theNewestComeFirstAndCanBeFiltered() {
        BackupSummary first = simple(steve, BackupCause.QUIT, now);
        BackupSummary sameMoment = simple(steve, BackupCause.JOIN, now);
        BackupSummary older = simple(steve, BackupCause.QUIT, now.minusSeconds(60));
        BackupSummary other = simple(alex, BackupCause.QUIT, now.plusSeconds(60));

        assertEquals(List.of(sameMoment, first, older), backups.find(steve, null, 10).join());
        assertEquals(List.of(first, older), backups.find(steve, BackupCause.QUIT, 10).join());
        assertEquals(List.of(other, sameMoment), backups.find(null, null, 2).join());
    }

    @Test
    void aCauseOfANewerVersionDoesNotBreakTheList() throws Exception {
        BackupSummary known = simple(steve, BackupCause.QUIT, now);
        simple(steve, BackupCause.JOIN, now);
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE ua_inventory_backups SET cause = 'TELEPORT' WHERE cause = 'JOIN'");
        }

        assertEquals(List.of(known), backups.find(steve, null, 10).join());
    }

    @Test
    void aRestoreIsCountedOnceForEverybodyWhoSawTheSameCount() {
        BackupSummary saved = simple(steve, BackupCause.QUIT, now);

        assertTrue(backups.markRestored(saved, "Admin", now).join());
        assertFalse(backups.markRestored(saved, "Helper", now).join());

        BackupSummary restored = backups.findById(saved.id()).join().orElseThrow();
        assertEquals(1, restored.restores());
        assertEquals("Admin", restored.restoredBy());
        assertEquals(now, restored.restoredAt());

        backups.unmarkRestored(saved).join();
        assertEquals(saved, backups.findById(saved.id()).join().orElseThrow());
    }

    @Test
    void pruningKeepsTheNewestAndWhatIsWaiting() {
        BackupSummary oldest = simple(steve, BackupCause.QUIT, now.minusSeconds(40));
        simple(steve, BackupCause.QUIT, now.minusSeconds(30));
        BackupSummary newer = simple(steve, BackupCause.QUIT, now.minusSeconds(20));
        BackupSummary newest = simple(steve, BackupCause.QUIT, now.minusSeconds(10));
        BackupSummary otherCause = simple(steve, BackupCause.JOIN, now.minusSeconds(50));
        BackupSummary otherPlayer = simple(alex, BackupCause.QUIT, now.minusSeconds(50));
        orders.add(order(steve, oldest)).join();

        assertEquals(1, backups.prune(steve, BackupCause.QUIT, 2).join());

        assertEquals(List.of(newest, newer, oldest), backups.find(steve, BackupCause.QUIT, 10).join());
        assertEquals(List.of(otherCause), backups.find(steve, BackupCause.JOIN, 10).join());
        assertEquals(List.of(otherPlayer), backups.find(alex, null, 10).join());
    }

    @Test
    void theAgeLimitWorksThroughMoreThanOneBatchAndSparesWhatIsWaiting() {
        BackupSummary waiting = simple(steve, BackupCause.QUIT, now.minusSeconds(100));
        orders.add(order(steve, waiting)).join();
        for (int i = 0; i < 600; i++) {
            simple(alex, BackupCause.QUIT, now.minusSeconds(100));
        }
        BackupSummary young = simple(alex, BackupCause.QUIT, now);

        assertEquals(600, backups.deleteOlderThan(now.minusSeconds(50)).join());

        assertEquals(List.of(young, waiting), backups.find(null, null, 1000).join());
        assertEquals(0, backups.deleteOlderThan(now.minusSeconds(50)).join());
    }

    @Test
    void oneRestoreWaitsPerPlayerAndIsRemovedOnce() {
        BackupSummary saved = simple(steve, BackupCause.QUIT, now);
        RestoreOrder order = order(steve, saved);

        assertTrue(orders.add(order).join());
        assertFalse(orders.add(new RestoreOrder(steve, "Steve", saved.id(), RestoreScope.EVERYTHING, null, "CONSOLE", null, now)).join());
        assertEquals(order, orders.find(steve).join().orElseThrow());

        assertTrue(orders.remove(order).join());
        assertFalse(orders.remove(order).join());
        assertTrue(orders.find(steve).join().isEmpty());

        RestoreOrder fromConsole = new RestoreOrder(steve, "Steve", saved.id(), RestoreScope.EVERYTHING, null, "CONSOLE", null, now);
        orders.add(fromConsole).join();
        assertEquals(fromConsole, orders.find(steve).join().orElseThrow());
    }

    @Test
    void anOldOrderIsNotMistakenForANewOne() {
        BackupSummary saved = simple(steve, BackupCause.QUIT, now);
        RestoreOrder old = order(steve, saved);
        orders.add(new RestoreOrder(steve, "Steve", saved.id(), RestoreScope.ENDER_CHEST, "survival", "Admin", alex, now.plusSeconds(5))).join();

        assertFalse(orders.remove(old).join(), "cancelled and ordered again since the page was opened");
        assertTrue(orders.find(steve).join().isPresent());
    }
}
