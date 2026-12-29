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

import dev.universaladmin.network.NetworkServer;
import dev.universaladmin.network.NetworkService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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

    private int keep = 10;
    private Duration joinDelay = Duration.ofSeconds(2);
    private final InMemoryBackups database = new InMemoryBackups();
    private final ManualScheduler scheduler = new ManualScheduler();
    private final Items codec = new Items();
    private final Logger logger = Logger.getLogger("RestoreServiceTest");
    private final NetworkService network = mock(NetworkService.class);
    private final BackupService backups =
            new BackupService(database, new InventoryPacker(codec, logger), cause -> keep, () -> 0, scheduler, logger);
    private final Steve steve = new Steve();
    private final RestoreService restores = service(steve, network);

    /** A server that starts: it knows what is in the database, and nothing else. */
    private RestoreService service(Steve player, NetworkService of) {
        return new RestoreService(backups, database, player, of, () -> joinDelay, scheduler, logger);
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
                Captures.STEVE, "Steve", backup.id(), scope, false, backup.restores(), backup.handedOut(), by, null));
    }

    private RestoreOutcome restoreNow(BackupSummary backup, RestoreScope scope) {
        CompletableFuture<RestoreOutcome> restore = restore(backup, scope, "Admin");
        scheduler.runAll();
        return restore.join();
    }

    private RestoreOutcome applyWaiting() {
        return applyWaiting(restores);
    }

    private RestoreOutcome applyWaiting(RestoreService on) {
        CompletableFuture<RestoreOutcome> applied = on.applyWaiting(Captures.STEVE);
        scheduler.runAll();
        return applied.join();
    }

    /** The waiting restore of {@code backup}, made while Steve was offline; he is back now. */
    private RestoreOrder waiting(BackupSummary backup) {
        long before = System.currentTimeMillis();
        while (System.currentTimeMillis() == before) {
            Thread.onSpinWait(); // the millisecond tells two orders of one backup apart
        }
        steve.state = PlayerInventories.State.OFFLINE;
        RestoreOrder order = assertInstanceOf(RestoreOutcome.Waiting.class, restoreNow(backup, RestoreScope.EVERYTHING)).order();
        steve.state = PlayerInventories.State.READY;
        restores.onJoin(Captures.STEVE).join();
        return order;
    }

    /** Something in the inventory changes every tick - the counter of a plugin's item, a farm. */
    private RestoreOutcome neverStill(CompletableFuture<RestoreOutcome> restore) {
        for (int amount = 1; !restore.isDone(); amount++) {
            steve.carries(item("counter", amount));
            scheduler.tick();
        }
        return restore.join();
    }

    private List<Long> backupsOf(BackupCause cause) {
        return backups.of(Captures.STEVE, cause, 100).join().stream().map(BackupSummary::id).toList();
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
                UUID.randomUUID(), "Alex", death.id(), RestoreScope.EVERYTHING, false, 0, 0, "Admin", null));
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

        assertInstanceOf(RestoreOutcome.Applied.class, applyWaiting());
        assertCarries(item("sword", 1));
        assertEquals(1, restoreCount(death));
        assertTrue(restores.waitingFor(Captures.STEVE).join().isEmpty());
        assertInstanceOf(RestoreOutcome.NotFound.class, applyWaiting(), "once only");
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

        assertInstanceOf(RestoreOutcome.NotFound.class, applyWaiting());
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
        assertInstanceOf(RestoreOutcome.Applied.class, applyWaiting());
        assertCarries(item("sword", 1));
        assertEquals(1, steve.replaced);
    }

    @Test
    void leavingWhileAWaitingRestoreRunsKeepsItWaiting() {
        BackupSummary death = died();
        steve.state = PlayerInventories.State.OFFLINE;
        restoreNow(death, RestoreScope.EVERYTHING);
        steve.state = PlayerInventories.State.READY;

        CompletableFuture<RestoreOutcome> applied = restores.applyWaiting(Captures.STEVE);
        steve.state = PlayerInventories.State.OFFLINE;
        scheduler.runAll();

        assertInstanceOf(RestoreOutcome.Waiting.class, applied.join());
        assertEquals(0, steve.replaced);
        assertTrue(restores.waitingFor(Captures.STEVE).join().isPresent());
        steve.state = PlayerInventories.State.READY;
        assertInstanceOf(RestoreOutcome.Applied.class, applyWaiting());
        assertCarries(item("sword", 1));
    }

    @Test
    void onTheDeathScreenAndInStaffModeItWaits() {
        BackupSummary death = died();
        steve.state = PlayerInventories.State.DEAD;
        RestoreOutcome.Waiting dead = assertInstanceOf(RestoreOutcome.Waiting.class, restoreNow(death, RestoreScope.EVERYTHING));
        assertEquals(RestoreOutcome.Until.RESPAWN, dead.until());
        assertEquals(RestoreOutcome.Until.RESPAWN, restores.waitsFor(dead.order(), UUID.randomUUID()));
        assertEquals(List.of(), restores.due());
        steve.state = PlayerInventories.State.READY;
        assertEquals(List.of(dead.order()), restores.due(), "as soon as they respawn");
        restores.cancel(dead.order()).join();

        steve.state = PlayerInventories.State.STAFF_MODE;
        RestoreOutcome.Waiting staffMode = assertInstanceOf(RestoreOutcome.Waiting.class, restoreNow(death, RestoreScope.EVERYTHING));
        assertEquals(RestoreOutcome.Until.STAFF_MODE_LEFT, staffMode.until());
        assertEquals(RestoreOutcome.Until.STAFF_MODE_LEFT, restores.waitsFor(staffMode.order(), UUID.randomUUID()));
        assertCarries(item("dirt", 5));
        assertEquals(List.of(), restores.due());
        steve.state = PlayerInventories.State.READY;
        assertEquals(List.of(staffMode.order()), restores.due());
    }

    @Test
    void aWaitingRestoreWhoseBackupIsGoneOrUnreadableChangesNothing() {
        BackupSummary death = died();
        RestoreOrder order = waiting(death);
        codec.unreadable.add("sword");

        assertEquals(new RestoreOutcome.GivenUp(order, RestoreOutcome.Obstacle.UNREADABLE), applyWaiting());
        assertCarries(item("dirt", 5));
        assertTrue(restores.waitingFor(Captures.STEVE).join().isPresent(), "staff can see it");

        database.delete(death.id());
        assertEquals(new RestoreOutcome.GivenUp(order, RestoreOutcome.Obstacle.UNREADABLE), applyWaiting());
        assertCarries(item("dirt", 5));
    }

    // --- It does not work out ---------------------------------------------------

    @Test
    void aRestoreLeavesOneBackupOfBeforeHoweverOftenItWasTried() {
        BackupSummary death = died();

        CompletableFuture<RestoreOutcome> restore = restore(death, RestoreScope.EVERYTHING, "Admin");
        scheduler.tick(); // state
        for (int amount = 1; amount <= 3; amount++) {
            scheduler.tick();
            steve.carries(item("dirt", 5), item("diamond", amount));
        }
        scheduler.runAll();

        RestoreOutcome.Applied applied = assertInstanceOf(RestoreOutcome.Applied.class, restore.join());
        assertEquals(List.of(applied.before().id()), backupsOf(BackupCause.RESTORE));
        assertCarries(item("sword", 1));
    }

    @Test
    void aRestoreThatDoesNotHappenCostsNoBackupThatUndoesAnEarlierOne() {
        keep = 2;
        BackupSummary death = died();
        restoreNow(death, RestoreScope.EVERYTHING);
        steve.carries(item("bread", 3));
        restoreNow(backups.find(death.id()).join().orElseThrow(), RestoreScope.EVERYTHING);
        List<Long> undo = backupsOf(BackupCause.RESTORE);
        assertEquals(2, undo.size());

        BackupSummary now = backups.find(death.id()).join().orElseThrow();
        assertInstanceOf(RestoreOutcome.Unsteady.class, neverStill(restore(now, RestoreScope.EVERYTHING, "Admin")));

        assertEquals(undo, backupsOf(BackupCause.RESTORE));
        assertEquals(0, steve.windowsClosed);
    }

    @Test
    void ifItBreaksOffInTheMiddleWhatTheyCarriedIsKept() {
        BackupSummary death = died();
        steve.breaksOff = true;
        CompletableFuture<RestoreOutcome> restore = restore(death, RestoreScope.EVERYTHING, "Admin");
        scheduler.runAll();

        assertTrue(restore.isCompletedExceptionally());
        assertCarries(item("sword", 1));
        assertEquals(1, backupsOf(BackupCause.RESTORE).size(), "the dirt is not lost");
    }

    /** They left with exactly that: it is the backup of their quit now, and stays. */
    @Test
    void aBackupOfBeforeIsKeptIfItBecameTheNewestOne() {
        BackupSummary death = died();
        CompletableFuture<RestoreOutcome> restore = restore(death, RestoreScope.EVERYTHING, "Admin");
        scheduler.tick(); // state
        scheduler.tick(); // capture
        steve.state = PlayerInventories.State.OFFLINE;
        BackupService.Saved quit = backups.save(Captures.of(BackupCause.QUIT, item("dirt", 5))).join();
        assertEquals(BackupRules.Decision.UNCHANGED, quit.decision());
        scheduler.runAll();

        assertInstanceOf(RestoreOutcome.Waiting.class, restore.join());
        assertTrue(backups.find(quit.backup().id()).join().isPresent());
    }

    @Test
    void aWaitingRestoreIsGivenUpAfterAFewRoundsUntilTheNextJoin() {
        joinDelay = Duration.ZERO;
        RestoreOrder order = waiting(died());
        assertEquals(List.of(order), restores.due());

        for (int round = 1; round < RestoreService.ROUNDS; round++) {
            assertInstanceOf(RestoreOutcome.Unsteady.class, neverStill(restores.applyWaiting(Captures.STEVE)));
            assertEquals(List.of(), restores.due(), "not again right away");
        }
        assertEquals(new RestoreOutcome.GivenUp(order, RestoreOutcome.Obstacle.UNSTEADY),
                neverStill(restores.applyWaiting(Captures.STEVE)), "staff hear of it once");

        assertEquals(List.of(), restores.due());
        assertEquals(List.of(), backupsOf(BackupCause.RESTORE), "none of the attempts left a backup");
        assertEquals(0, steve.windowsClosed);
        assertEquals(order, restores.waitingFor(Captures.STEVE).join().orElseThrow(), "it stays stored");

        restores.onQuit(Captures.STEVE);
        restores.onJoin(Captures.STEVE).join();
        assertEquals(List.of(order), restores.due());
        steve.carries(item("dirt", 5));
        assertInstanceOf(RestoreOutcome.Applied.class, applyWaiting());
        assertCarries(item("sword", 1));
    }

    @Test
    void aWaitingRestoreThatFailsEveryTimeIsGivenUp() {
        joinDelay = Duration.ZERO;
        RestoreOrder order = waiting(died());
        database.broken = true;

        for (int round = 1; round < RestoreService.ROUNDS; round++) {
            assertInstanceOf(RestoreOutcome.Unsteady.class, applyWaiting());
        }
        assertEquals(new RestoreOutcome.GivenUp(order, RestoreOutcome.Obstacle.ERROR), applyWaiting());

        assertEquals(List.of(), restores.due());
        assertCarries(item("dirt", 5));
        assertEquals(order, restores.waitingFor(Captures.STEVE).join().orElseThrow());
    }

    // --- The server stops in the middle -----------------------------------------

    @Test
    void aServerThatStopsBeforeThePlayerGotItStillKnowsTheRestore() {
        BackupSummary death = died();
        waiting(death);
        restores.applyWaiting(Captures.STEVE);
        scheduler.tick(); // received?
        scheduler.tick(); // capture
        scheduler.crash();

        RestoreService restarted = service(steve, network);
        restarted.resume().join();
        restarted.onJoin(Captures.STEVE).join();

        assertInstanceOf(RestoreOutcome.Applied.class, applyWaiting(restarted));
        assertCarries(item("sword", 1));
        assertEquals(1, steve.replaced);
        assertEquals(1, restoreCount(death));
        assertTrue(restarted.waitingFor(Captures.STEVE).join().isEmpty());
    }

    @Test
    void aServerThatStopsRightAfterThePlayerGotItDoesNotGiveItTwice() {
        BackupSummary death = died();
        waiting(death);
        database.cannotFinish = true;
        assertInstanceOf(RestoreOutcome.Applied.class, applyWaiting());
        assertCarries(item("sword", 1));
        assertTrue(restores.waitingFor(Captures.STEVE).join().isPresent());

        database.cannotFinish = false;
        steve.carries(); // put into a chest
        RestoreService restarted = service(steve, network);
        restarted.resume().join();
        restarted.onJoin(Captures.STEVE).join();
        assertInstanceOf(RestoreOutcome.NotFound.class, applyWaiting(restarted));

        assertCarries();
        assertEquals(1, steve.replaced);
        assertEquals(1, restoreCount(death), "and the backup says that it was restored");
        assertTrue(restarted.waitingFor(Captures.STEVE).join().isEmpty());
        // The same backup can still be ordered once more: that is another order.
        waiting(backups.find(death.id()).join().orElseThrow());
        assertInstanceOf(RestoreOutcome.Applied.class, applyWaiting());
        assertCarries(item("sword", 1));
    }

    @Test
    void aRestoreThatIsHappeningCannotBeCancelledAnyMore() {
        RestoreOrder order = waiting(died());

        CompletableFuture<RestoreOutcome> applied = restores.applyWaiting(Captures.STEVE);
        assertFalse(restores.cancel(order).join());
        scheduler.runAll();

        assertInstanceOf(RestoreOutcome.Applied.class, applied.join());
    }

    // --- Who sees whom ----------------------------------------------------------

    @Test
    void aVanishedPlayerIsOfflineToStaffWhoCannotSeeThem() {
        BackupSummary death = died();
        steve.hidden = true;
        joinDelay = Duration.ZERO;

        CompletableFuture<RestoreOutcome> restore = restores.restore(new RestoreService.Request(Captures.STEVE, "Steve", death.id(),
                RestoreScope.EVERYTHING, false, 0, 0, "Helper", UUID.randomUUID()));
        scheduler.runAll();

        assertEquals(RestoreOutcome.Until.JOIN, assertInstanceOf(RestoreOutcome.Waiting.class, restore.join()).until());
        assertEquals(List.of(), restores.due(), "happening now would tell them that Steve is here");
        assertCarries(item("dirt", 5));

        restores.onQuit(Captures.STEVE);
        restores.onJoin(Captures.STEVE).join();
        assertEquals(1, restores.due().size());
    }

    // --- Single items -----------------------------------------------------------

    @Test
    void aBackupItemsWereGivenOutOfSinceTheyLookedIsNotRestored() {
        BackupSummary death = died();
        database.markHandedOut(death, new Handout(false, 0, 1, "Helper", Instant.now()), null).join();

        RestoreOutcome.RestoredMeanwhile outcome =
                assertInstanceOf(RestoreOutcome.RestoredMeanwhile.class, restoreNow(death, RestoreScope.EVERYTHING));

        assertEquals(1, outcome.backup().handedOut());
        assertCarries(item("dirt", 5));
        assertInstanceOf(RestoreOutcome.Applied.class, restoreNow(outcome.backup(), RestoreScope.EVERYTHING), "having seen it, they can");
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
        assertEquals(RestoreOutcome.Until.OTHER_SERVER, restores.waitsFor(waiting.order(), UUID.randomUUID()));
        assertEquals("skyblock", waiting.order().server());
        verify(network).publish(RestoreService.NETWORK_TOPIC, Map.of("player", Captures.STEVE.toString()));
        restores.onJoin(Captures.STEVE).join();
        assertInstanceOf(RestoreOutcome.NotFound.class, applyWaiting(), "this server is not the one");
        assertCarries(item("dirt", 5));

        // On skyblock:
        NetworkService skyblock = mock(NetworkService.class);
        when(skyblock.enabled()).thenReturn(true);
        when(skyblock.serverName()).thenReturn("skyblock");
        Steve there = new Steve();
        RestoreService restoresThere = service(there, skyblock);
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
                Captures.STEVE, "Steve", death.id(), RestoreScope.EVERYTHING, true, 0, 0, "Admin", null));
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

    /** A server that crashed in the middle of it and never comes back must not block the player for ever. */
    @Test
    void onlyAServerThatIsUpKeepsARestoreFromBeingCancelled() {
        BackupSummary death = diedOn("skyblock");
        RestoreOrder order = assertInstanceOf(RestoreOutcome.Waiting.class, restoreNow(death, RestoreScope.EVERYTHING)).order();
        database.claim(order, "server:skyblock").join();

        when(network.servers()).thenReturn(List.of(new NetworkServer("skyblock", true, true, 1, 20, 20, "2.1.0", Instant.now())));
        assertFalse(restores.cancel(order).join());

        when(network.servers()).thenReturn(List.of(new NetworkServer("skyblock", true, false, 0, 20, 0, "2.1.0", Instant.now())));
        assertTrue(restores.cancel(order).join());
    }

    @Test
    void anotherServerIsNotToldAboutARestoreForSomebodyVanishedThere() {
        BackupSummary death = diedOn("skyblock");
        steve.hidden = true;

        restores.restore(new RestoreService.Request(Captures.STEVE, "Steve", death.id(),
                RestoreScope.EVERYTHING, false, 0, 0, "Helper", UUID.randomUUID()));
        scheduler.runAll();

        verify(network, never()).publish(any(), any());
        assertTrue(restores.waitingFor(Captures.STEVE).join().isPresent());
    }
}
