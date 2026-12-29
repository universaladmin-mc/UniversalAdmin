package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.backups.BackupRules.Decision;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

/** What is worth a backup, and how many are kept. */
class BackupServiceTest {

    private final InMemoryBackups repository = new InMemoryBackups();
    private final Map<BackupCause, Integer> keep = new EnumMap<>(BackupCause.class);
    private final Logger logger = Logger.getLogger("BackupServiceTest");
    private final BackupService service = service(new ManualScheduler());

    private BackupService service(TaskScheduler scheduler) {
        logger.setLevel(Level.OFF);
        return new BackupService(repository, new InventoryPacker(new Items(), logger), cause -> keep.getOrDefault(cause, 10), scheduler, logger);
    }

    private Decision save(BackupCause cause, ItemStack... items) {
        return service.save(Captures.of(cause, items)).join().decision();
    }

    @Test
    void aCauseSetToZeroIsSwitchedOff() {
        keep.put(BackupCause.JOIN, 0);

        assertFalse(service.wanted(BackupCause.JOIN));
        assertTrue(service.wanted(BackupCause.QUIT));
        assertEquals(Decision.OFF, save(BackupCause.JOIN, item("sword", 1)));
        assertEquals(List.of(), repository.all());
    }

    @Test
    void anUnchangedInventoryIsNotStoredAgain() {
        assertEquals(Decision.STORE, save(BackupCause.QUIT, item("sword", 1)));

        BackupService.Saved again = service.save(Captures.of(BackupCause.JOIN, item("sword", 1))).join();

        assertEquals(Decision.UNCHANGED, again.decision());
        assertEquals(1, again.backup().id(), "names the backup that holds it already");
        assertEquals(Decision.STORE, save(BackupCause.QUIT, item("sword", 1), item("stone", 1)));
        assertEquals(Decision.STORE, save(BackupCause.QUIT, item("sword", 1)), "only the newest one counts");
    }

    @Test
    void aDeathIsStoredEvenIfNothingChanged() {
        save(BackupCause.QUIT, item("sword", 1));

        assertEquals(Decision.STORE, save(BackupCause.DEATH, item("sword", 1)));
        assertEquals(Decision.STORE, save(BackupCause.DEATH, item("sword", 1)));
        assertEquals("Zombie", repository.all().getFirst().death().killer());
    }

    @Test
    void nothingIsOnlyStoredForADeath() {
        assertEquals(Decision.EMPTY, save(BackupCause.QUIT));
        assertEquals(Decision.STORE, save(BackupCause.DEATH));
    }

    @Test
    void levelsOrAnEnderChestAreNotNothing() {
        ItemStack[] pearls = new ItemStack[27];
        pearls[3] = item("pearl", 1);

        assertEquals(Decision.STORE, service.save(Captures.of(BackupCause.QUIT, 30, Items.inventory(), new ItemStack[27])).join().decision());
        assertEquals(Decision.STORE, service.save(Captures.of(BackupCause.QUIT, 0, Items.inventory(), pearls)).join().decision());
    }

    @Test
    void dyingAgainAndAgainWithNothingDoesNotPushTheRealDeathOut() {
        keep.put(BackupCause.DEATH, 3);
        save(BackupCause.DEATH, item("sword", 1));

        for (int i = 0; i < 20; i++) {
            save(BackupCause.DEATH);
        }

        assertEquals(2, repository.all().size());
        assertEquals(1, repository.all().getLast().counts().slots());
    }

    @Test
    void onlyTheNewestOfEveryCauseAreKept() {
        keep.put(BackupCause.QUIT, 3);
        save(BackupCause.JOIN, item("bread", 1));
        for (int i = 1; i <= 8; i++) {
            save(BackupCause.QUIT, item("stone", i));
        }

        List<BackupSummary> quits = service.of(Captures.STEVE, BackupCause.QUIT, 100).join();
        assertEquals(List.of(8, 7, 6), quits.stream().map(backup -> backup.counts().items()).toList());
        assertEquals(1, service.of(Captures.STEVE, BackupCause.JOIN, 100).join().size(), "other causes have their own limit");
    }

    @Test
    void zeroDaysKeepsEverything() {
        save(BackupCause.QUIT, item("sword", 1));

        assertEquals(0, service.deleteOlderThan(0).join());
        assertEquals(1, repository.all().size());
    }

    @Test
    void aFailureIsReportedAndDoesNotBlockTheNextBackup() {
        repository.broken = true;
        assertTrue(service.save(Captures.of(BackupCause.QUIT, item("sword", 1))).isCompletedExceptionally());

        repository.broken = false;
        assertEquals(Decision.STORE, save(BackupCause.QUIT, item("sword", 1)));
    }

    @Test
    void twoBackupsInTheSameMomentAreComparedOneAfterTheOther() {
        // Quit and shutdown can both ask in the same tick - on real threads the second must see the first.
        try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
            BackupService parallel = service(new TaskScheduler() {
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
                    throw new UnsupportedOperationException();
                }

                @Override
                public void close() {
                }
            });
            for (int i = 0; i < 50; i++) {
                parallel.save(Captures.of(BackupCause.QUIT, item("sword", 1)));
            }
            parallel.finish(Duration.ofSeconds(10));
        }

        assertEquals(1, repository.all().size());
    }

    @Test
    void aMissingBackupLoadsAsNothing() {
        assertTrue(service.load(99).join().isEmpty());
        assertTrue(service.newest(Captures.STEVE, null).join().isEmpty());
        save(BackupCause.QUIT, item("sword", 1));
        assertNull(service.load(1).join().orElseThrow().summary().restoredBy());
    }
}
