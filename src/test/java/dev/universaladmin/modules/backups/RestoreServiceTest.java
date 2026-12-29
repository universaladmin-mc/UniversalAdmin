package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.network.NetworkService;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Nothing is given out twice and nothing is lost: every test ends with
 * looking at what Steve really carries. The main thread stands still
 * between {@link ManualScheduler#tick() ticks}, so a test can let things
 * happen in the middle of a restore.
 */
class RestoreServiceTest {

    private final InMemoryBackups database = new InMemoryBackups();
    private final ManualScheduler scheduler = new ManualScheduler();
    private final Items codec = new Items();
    private final Logger logger = Logger.getLogger("RestoreServiceTest");
    private final NetworkService network = mock(NetworkService.class);
    private final BackupService backups =
            new BackupService(database, new InventoryPacker(codec, logger), cause -> 10, scheduler, logger);
    private final Steve steve = new Steve();
    private final RestoreService restores = new RestoreService(backups, database, steve, network, scheduler, logger);

    /** The only player of this server. */
    private static final class Steve implements PlayerInventories {

        State state = State.READY;
        int level;
        ItemStack[] inventory = Items.inventory();
        ItemStack[] enderChest = new ItemStack[27];
        int replaced;

        void carries(ItemStack... items) {
            inventory = Items.inventory(items);
        }

        @Override
        public State state(UUID playerId) {
            return state;
        }

        @Override
        public Optional<InventoryCapture> capture(UUID playerId, BackupCause cause, String takenBy) {
            return state != State.READY ? Optional.empty()
                    : Optional.of(Captures.of(cause, level, inventory.clone(), enderChest.clone()));
        }

        @Override
        public Replaced replace(InventoryCapture expected, BackupService.Loaded backup, RestoreScope scope) {
            if (state != State.READY) {
                return Replaced.NOT_READY;
            }
            if (!Arrays.equals(expected.inventory(), inventory) || !Arrays.equals(expected.enderChest(), enderChest)) {
                return Replaced.CHANGED;
            }
            replaced++;
            if (scope.inventory()) {
                inventory = backup.contents().inventory().items().clone();
            }
            if (scope.enderChest()) {
                enderChest = backup.contents().enderChest().items().clone();
            }
            if (scope.experience()) {
                level = backup.summary().vitals().level();
            }
            return Replaced.DONE;
        }

        @Override
        public Given give(UUID playerId, ItemStack item) {
            throw new UnsupportedOperationException();
        }
    }

    @BeforeEach
    void quiet() {
        logger.setLevel(Level.OFF);
    }

    /** Steve died with a sword and 30 levels, and has collected some dirt since. */
    private BackupSummary died() {
        BackupSummary death = backups.save(Captures.of(BackupCause.DEATH, 30, Items.inventory(item("sword", 1)), new ItemStack[27])).join().backup();
        steve.carries(item("dirt", 5));
        return death;
    }

    private CompletableFuture<RestoreOutcome> restore(BackupSummary backup, RestoreScope scope, String by) {
        return restores.restore(new RestoreService.Request(
                Captures.STEVE, "Steve", backup.id(), scope, false, backup.restores(), by, null));
    }

    private RestoreOutcome restoreNow(BackupSummary backup, RestoreScope scope) {
        CompletableFuture<RestoreOutcome> restore = restore(backup, scope, "Admin");
        scheduler.runAll();
        return restore.join();
    }

    private Optional<RestoreOutcome.Applied> applyWaiting() {
        CompletableFuture<Optional<RestoreOutcome.Applied>> applied = restores.applyWaiting(Captures.STEVE);
        scheduler.runAll();
        return applied.join();
    }

    private void assertCarries(ItemStack... items) {
        assertArrayEquals(Items.inventory(items), steve.inventory);
    }

    private int restoreCount(BackupSummary backup) {
        return backups.find(backup.id()).join().orElseThrow().restores();
    }

    // --- Online -----------------------------------------------------------------

    @Test
    void whatWasLostComesBackAndWhatIsReplacedIsBackedUpFirst() {
        BackupSummary death = died();

        RestoreOutcome.Applied applied = assertInstanceOf(RestoreOutcome.Applied.class, restoreNow(death, RestoreScope.EVERYTHING));

        assertCarries(item("sword", 1));
        assertEquals(30, steve.level);
        assertEquals(BackupCause.RESTORE, applied.before().cause());
        assertEquals(1, restoreCount(death));

        // ... so a wrong restore can be undone.
        assertInstanceOf(RestoreOutcome.Applied.class, restoreNow(applied.before(), RestoreScope.EVERYTHING));
        assertCarries(item("dirt", 5));
        assertEquals(0, steve.level);
    }

    @Test
    void restoringWhatThePlayerCarriesAnywayHasNothingToUndo() {
        steve.carries(item("sword", 1));
        BackupSummary quit = backups.save(Captures.of(BackupCause.QUIT, item("sword", 1))).join().backup();

        assertNull(assertInstanceOf(RestoreOutcome.Applied.class, restoreNow(quit, RestoreScope.EVERYTHING)).before());
        assertCarries(item("sword", 1));
    }

    @Test
    void aPartLeavesTheRestAlone() {
        BackupSummary death = died();

        restoreNow(death, RestoreScope.EXPERIENCE);

        assertEquals(30, steve.level);
        assertCarries(item("dirt", 5));
    }

    @Test
    void anItemMovedWhileTheBackupIsWrittenIsNeitherLostNorDoubled() {
        BackupSummary death = died();

        CompletableFuture<RestoreOutcome> restore = restore(death, RestoreScope.EVERYTHING, "Admin");
        scheduler.tick(); // state
        scheduler.tick(); // capture
        steve.carries(item("dirt", 5), item("diamond", 1)); // picked up in that moment
        scheduler.runAll();

        RestoreOutcome.Applied applied = assertInstanceOf(RestoreOutcome.Applied.class, restore.join());
        assertCarries(item("sword", 1));
        assertEquals(6, applied.before().counts().items(), "the diamond is in the backup of before");
        assertEquals(1, steve.replaced);
    }

    @Test
    void anInventoryThatNeverKeepsStillIsLeftAlone() {
        BackupSummary death = died();

        CompletableFuture<RestoreOutcome> restore = restore(death, RestoreScope.EVERYTHING, "Admin");
        for (int amount = 1; !restore.isDone(); amount++) {
            steve.carries(item("cobblestone", amount)); // a farm fills it, tick by tick
            scheduler.tick();
        }

        assertInstanceOf(RestoreOutcome.Unsteady.class, restore.join());
        assertEquals(0, steve.replaced);
        assertEquals(0, restoreCount(death), "it can be tried again");
    }

    @Test
    void aBackupThatCannotBeReadReplacesNothing() {
        BackupSummary death = died();
        codec.unreadable.add("sword");

        assertInstanceOf(RestoreOutcome.Unreadable.class, restoreNow(death, RestoreScope.EVERYTHING));

        assertCarries(item("dirt", 5));
        assertInstanceOf(RestoreOutcome.Applied.class, restoreNow(death, RestoreScope.EXPERIENCE), "the levels are fine");
        assertEquals(30, steve.level);
    }

    @Test
    void theBackupOfSomebodyElseIsNotFound() {
        BackupSummary death = died();

        CompletableFuture<RestoreOutcome> restore = restores.restore(new RestoreService.Request(
                UUID.randomUUID(), "Alex", death.id(), RestoreScope.EVERYTHING, false, 0, "Admin", null));
        scheduler.runAll();

        assertInstanceOf(RestoreOutcome.NotFound.class, restore.join());
        assertEquals(0, steve.replaced);
    }

    @Test
    void aFailedBackupOfTheCurrentStateStopsTheRestore() {
        BackupSummary death = died();
        CompletableFuture<RestoreOutcome> restore = restore(death, RestoreScope.EVERYTHING, "Admin");
        scheduler.tick();
        database.broken = true;
        scheduler.runAll();

        assertTrue(restore.isCompletedExceptionally());
        assertCarries(item("dirt", 5));
        assertEquals(0, restoreCount(death));
        database.broken = false;
        assertInstanceOf(RestoreOutcome.Applied.class, restoreNow(death, RestoreScope.EVERYTHING), "and nothing is blocked afterwards");
    }

    // --- Two staff members ------------------------------------------------------

    @Test
    void twoStaffMembersInTheSameMomentGiveItOutOnce() {
        BackupSummary death = died();

        CompletableFuture<RestoreOutcome> first = restore(death, RestoreScope.EVERYTHING, "Admin");
        CompletableFuture<RestoreOutcome> second = restore(death, RestoreScope.EVERYTHING, "Helper");
        scheduler.runAll();

        assertInstanceOf(RestoreOutcome.Applied.class, first.join());
        assertInstanceOf(RestoreOutcome.Busy.class, second.join());
        assertEquals(1, steve.replaced);
    }

    @Test
    void theSecondStaffMemberHearsThatItWasRestoredSinceTheyLooked() {
        BackupSummary death = died();
        restoreNow(death, RestoreScope.EVERYTHING);
        steve.carries(); // put everything into a chest

        RestoreOutcome.RestoredMeanwhile outcome =
                assertInstanceOf(RestoreOutcome.RestoredMeanwhile.class, restoreNow(death, RestoreScope.EVERYTHING));

        assertEquals("Admin", outcome.backup().restoredBy());
        assertCarries();
        // Having seen that, they can still decide to do it.
        assertInstanceOf(RestoreOutcome.Applied.class, restoreNow(outcome.backup(), RestoreScope.EVERYTHING));
        assertEquals(2, restoreCount(death));
    }

    // --- Not there --------------------------------------------------------------

    @Test
    void aRestoreForAnOfflinePlayerHappensAtTheNextJoin() {
        BackupSummary death = died();
        steve.state = PlayerInventories.State.OFFLINE;

        RestoreOutcome.Waiting waiting = assertInstanceOf(RestoreOutcome.Waiting.class, restoreNow(death, RestoreScope.EVERYTHING));
        assertEquals(RestoreOutcome.Until.JOIN, waiting.until());
        assertEquals(waiting.order(), restores.waitingFor(Captures.STEVE).join().orElseThrow());
        assertEquals(0, restoreCount(death), "nothing has happened yet");

        steve.state = PlayerInventories.State.READY;
        restores.onJoin(Captures.STEVE).join();
        assertEquals(List.of(), restores.due(), "not in the first moments after the join");

        assertTrue(applyWaiting().isPresent());
        assertCarries(item("sword", 1));
        assertEquals(1, restoreCount(death));
        assertTrue(restores.waitingFor(Captures.STEVE).join().isEmpty());
        assertTrue(applyWaiting().isEmpty(), "once only");
        assertEquals(1, steve.replaced);
    }

    @Test
    void aCancelledRestoreDoesNotHappen() {
        BackupSummary death = died();
        steve.state = PlayerInventories.State.OFFLINE;
        RestoreOrder order = ((RestoreOutcome.Waiting) restoreNow(death, RestoreScope.EVERYTHING)).order();
        steve.state = PlayerInventories.State.READY;
        restores.onJoin(Captures.STEVE).join();

        assertTrue(restores.cancel(order).join());
        assertFalse(restores.cancel(order).join(), "only one staff member cancels it");

        assertTrue(applyWaiting().isEmpty());
        assertCarries(item("dirt", 5));
        assertEquals(List.of(), restores.due());
    }

    @Test
    void onlyOneRestoreWaitsPerPlayer() {
        BackupSummary death = died();
        BackupSummary quit = backups.save(Captures.of(BackupCause.QUIT, item("dirt", 5))).join().backup();
        steve.state = PlayerInventories.State.OFFLINE;
        restoreNow(death, RestoreScope.EVERYTHING);

        RestoreOutcome.AlreadyWaiting outcome =
                assertInstanceOf(RestoreOutcome.AlreadyWaiting.class, restoreNow(quit, RestoreScope.EVERYTHING));

        assertEquals(death.id(), outcome.order().backupId());
        steve.state = PlayerInventories.State.READY;
        assertInstanceOf(RestoreOutcome.AlreadyWaiting.class, restoreNow(quit, RestoreScope.EVERYTHING),
                "the one that waits would overwrite it");
    }

    @Test
    void leavingWhileTheRestoreRunsMakesItWait() {
        BackupSummary death = died();

        CompletableFuture<RestoreOutcome> restore = restore(death, RestoreScope.EVERYTHING, "Admin");
        scheduler.tick(); // state
        scheduler.tick(); // capture
        steve.state = PlayerInventories.State.OFFLINE;
        restores.onQuit(Captures.STEVE);
        scheduler.runAll();

        assertEquals(RestoreOutcome.Until.JOIN, assertInstanceOf(RestoreOutcome.Waiting.class, restore.join()).until());
        assertCarries(item("dirt", 5));
        assertEquals(0, restoreCount(death));

        steve.state = PlayerInventories.State.READY;
        assertTrue(applyWaiting().isPresent());
        assertCarries(item("sword", 1));
        assertEquals(1, steve.replaced);
    }

    @Test
    void leavingWhileAWaitingRestoreRunsKeepsItWaiting() {
        BackupSummary death = died();
        steve.state = PlayerInventories.State.OFFLINE;
        restoreNow(death, RestoreScope.EVERYTHING);
        steve.state = PlayerInventories.State.READY;

        CompletableFuture<Optional<RestoreOutcome.Applied>> applied = restores.applyWaiting(Captures.STEVE);
        steve.state = PlayerInventories.State.OFFLINE;
        scheduler.runAll();

        assertTrue(applied.join().isEmpty());
        assertEquals(0, steve.replaced);
        assertTrue(restores.waitingFor(Captures.STEVE).join().isPresent());
        steve.state = PlayerInventories.State.READY;
        assertTrue(applyWaiting().isPresent());
        assertCarries(item("sword", 1));
    }

    @Test
    void onTheDeathScreenAndInStaffModeItWaits() {
        BackupSummary death = died();
        steve.state = PlayerInventories.State.DEAD;
        RestoreOutcome.Waiting dead = assertInstanceOf(RestoreOutcome.Waiting.class, restoreNow(death, RestoreScope.EVERYTHING));
        assertEquals(RestoreOutcome.Until.RESPAWN, dead.until());
        assertEquals(List.of(), restores.due());
        steve.state = PlayerInventories.State.READY;
        assertEquals(List.of(dead.order()), restores.due(), "as soon as they respawn");
        restores.cancel(dead.order()).join();

        steve.state = PlayerInventories.State.STAFF_MODE;
        RestoreOutcome.Waiting staffMode = assertInstanceOf(RestoreOutcome.Waiting.class, restoreNow(death, RestoreScope.EVERYTHING));
        assertEquals(RestoreOutcome.Until.STAFF_MODE_LEFT, staffMode.until());
        assertCarries(item("dirt", 5));
        assertEquals(List.of(), restores.due());
        steve.state = PlayerInventories.State.READY;
        assertEquals(List.of(staffMode.order()), restores.due());
    }

    @Test
    void aWaitingRestoreWhoseBackupIsGoneOrUnreadableChangesNothing() {
        BackupSummary death = died();
        steve.state = PlayerInventories.State.OFFLINE;
        restoreNow(death, RestoreScope.EVERYTHING);
        steve.state = PlayerInventories.State.READY;
        codec.unreadable.add("sword");

        assertTrue(applyWaiting().isEmpty());
        assertCarries(item("dirt", 5));
        assertTrue(restores.waitingFor(Captures.STEVE).join().isPresent(), "staff can see it");

        database.delete(death.id());
        assertTrue(applyWaiting().isEmpty());
        assertCarries(item("dirt", 5));
    }

    // --- Network ----------------------------------------------------------------

    private BackupSummary diedOn(String server) {
        when(network.enabled()).thenReturn(true);
        when(network.serverName()).thenReturn("survival");
        BackupSummary death = backups.save(Captures.from(server, Captures.of(BackupCause.DEATH, item("sword", 1)))).join().backup();
        steve.carries(item("dirt", 5));
        return death;
    }

    @Test
    void aBackupOfAnotherServerIsRestoredThere() {
        BackupSummary death = diedOn("skyblock");

        RestoreOutcome.Waiting waiting = assertInstanceOf(RestoreOutcome.Waiting.class, restoreNow(death, RestoreScope.EVERYTHING));

        assertEquals(RestoreOutcome.Until.OTHER_SERVER, waiting.until());
        assertEquals("skyblock", waiting.order().server());
        verify(network).publish(RestoreService.NETWORK_TOPIC, Map.of("player", Captures.STEVE.toString()));
        restores.onJoin(Captures.STEVE).join();
        assertTrue(applyWaiting().isEmpty(), "this server is not the one");
        assertCarries(item("dirt", 5));

        // On skyblock:
        NetworkService skyblock = mock(NetworkService.class);
        when(skyblock.enabled()).thenReturn(true);
        when(skyblock.serverName()).thenReturn("skyblock");
        Steve there = new Steve();
        RestoreService restoresThere = new RestoreService(backups, database, there, skyblock, scheduler, logger);
        restoresThere.onAnnounced(Captures.STEVE).join();
        assertEquals(List.of(waiting.order()), restoresThere.due());
        restoresThere.applyWaiting(Captures.STEVE);
        scheduler.runAll();
        assertArrayEquals(Items.inventory(item("sword", 1)), there.inventory);
    }

    @Test
    void staffCanChooseToRestoreItHereAnyway() {
        BackupSummary death = diedOn("skyblock");

        CompletableFuture<RestoreOutcome> restore = restores.restore(new RestoreService.Request(
                Captures.STEVE, "Steve", death.id(), RestoreScope.EVERYTHING, true, 0, "Admin", null));
        scheduler.runAll();

        assertInstanceOf(RestoreOutcome.Applied.class, restore.join());
        assertCarries(item("sword", 1));
        verify(network, never()).publish(any(), any());
    }

    @Test
    void outsideANetworkTheServerNameDoesNotMatter() {
        BackupSummary death = diedOn("skyblock");
        when(network.enabled()).thenReturn(false);

        assertInstanceOf(RestoreOutcome.Applied.class, restoreNow(death, RestoreScope.EVERYTHING));
        assertNull(steve.inventory[1]);
        verify(network, never()).publish(eq(RestoreService.NETWORK_TOPIC), any());
    }
}
