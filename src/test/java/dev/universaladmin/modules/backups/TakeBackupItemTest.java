package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.modules.backups.action.TakeBackupItemAction;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.permission.PermissionEvaluator;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Giving out single items: every one is noted, and never given twice without somebody deciding that. */
class TakeBackupItemTest {

    private final InMemoryBackups database = new InMemoryBackups();
    private final ManualScheduler scheduler = new ManualScheduler();
    private final Logger logger = Logger.getLogger("TakeBackupItemTest");
    private final Steve steve = new Steve();
    private final BackupService backups =
            new BackupService(database, new InventoryPacker(new Items(), logger), cause -> 10, () -> 0, scheduler, logger);
    private final RestoreService restores = new RestoreService(
            backups, database, steve, mock(NetworkService.class), () -> Duration.ZERO, scheduler, logger);
    private final TakeBackupItemAction action = new TakeBackupItemAction(backups, restores, steve, scheduler);
    private BackupSummary death;

    @BeforeEach
    void steveDiedWithASwordAndBread() {
        logger.setLevel(Level.OFF);
        death = backups.save(Captures.of(BackupCause.DEATH, item("sword", 1), item("bread", 7))).join().backup();
    }

    private TakeBackupItemAction.Input sword(Handout seen, int restoresSeen) {
        return new TakeBackupItemAction.Input(Captures.STEVE, "Steve", death.id(), false, 0, "item.sword", 1, seen, restoresSeen);
    }

    private CompletableFuture<ActionResult<Void>> take(TakeBackupItemAction.Input input, String by) {
        return action.execute(new ActionContext(Actor.player(UUID.randomUUID(), by, PermissionEvaluator.allowAll()), Source.GUI), input);
    }

    private ActionResult<Void> takeNow(TakeBackupItemAction.Input input) {
        CompletableFuture<ActionResult<Void>> result = take(input, "Admin");
        scheduler.runAll();
        return result.join();
    }

    private static String failure(ActionResult<Void> result) {
        return assertInstanceOf(ActionResult.Failure.class, result).messageKey().value();
    }

    private void assertCarries(ItemStack... items) {
        assertArrayEquals(Items.inventory(items), steve.inventory);
    }

    @Test
    void whatWasGivenOutIsNotedOnTheBackup() {
        assertInstanceOf(ActionResult.Success.class, takeNow(sword(null, 0)));

        assertCarries(item("sword", 1));
        Handout given = backups.handouts(death.id()).join().getFirst();
        assertEquals(List.of(false, 0, 1, "Admin"), List.of(given.enderChest(), given.slot(), given.times(), given.by()));
        assertEquals(1, backups.find(death.id()).join().orElseThrow().handedOut());
    }

    @Test
    void twoStaffMembersWhoClickAtOnceGiveItOnce() {
        CompletableFuture<ActionResult<Void>> first = take(sword(null, 0), "Admin");
        CompletableFuture<ActionResult<Void>> second = take(sword(null, 0), "Helper");
        scheduler.runAll();

        assertInstanceOf(ActionResult.Success.class, first.join());
        assertEquals("backups.action.item-given-meanwhile", failure(second.join()));
        assertCarries(item("sword", 1));
    }

    @Test
    void whoSawThatItWasGivenCanGiveItOnceMore() {
        takeNow(sword(null, 0));
        Handout seen = backups.handouts(death.id()).join().getFirst();

        assertInstanceOf(ActionResult.Success.class, takeNow(sword(seen, 0)));
        assertEquals("backups.action.item-given-meanwhile", failure(takeNow(sword(seen, 0))), "but not again with the same click");

        assertCarries(item("sword", 1), item("sword", 1));
        assertEquals(2, backups.handouts(death.id()).join().getFirst().times());
    }

    @Test
    void anotherItemOfTheSameBackupIsNotAffected() {
        takeNow(sword(null, 0));

        assertInstanceOf(ActionResult.Success.class, takeNow(
                new TakeBackupItemAction.Input(Captures.STEVE, "Steve", death.id(), false, 1, "item.bread", 7, null, 0)));
        assertCarries(item("sword", 1), item("bread", 7));
    }

    @Test
    void whatFoundNoRoomDoesNotCountAsGiven() {
        steve.noRoom = true;
        assertEquals("backups.action.no-room", failure(takeNow(sword(null, 0))));
        assertEquals(List.of(), backups.handouts(death.id()).join());

        steve.noRoom = false;
        assertInstanceOf(ActionResult.Success.class, takeNow(sword(null, 0)));
        Handout seen = backups.handouts(death.id()).join().getFirst();
        steve.noRoom = true;
        takeNow(sword(seen, 0));
        assertEquals(List.of(seen), backups.handouts(death.id()).join(), "it was given once, and that is what it says");
    }

    @Test
    void whoLeavesInThatMomentGetsNothingAndNothingIsNoted() {
        CompletableFuture<ActionResult<Void>> result = take(sword(null, 0), "Admin");
        scheduler.tick(); // state
        steve.state = PlayerInventories.State.OFFLINE;
        scheduler.runAll();

        assertEquals("backups.action.offline", failure(result.join()));
        assertEquals(List.of(), backups.handouts(death.id()).join());
    }

    @Test
    void aBackupRestoredSinceTheyLookedGivesNothingOut() {
        restores.restore(new RestoreService.Request(Captures.STEVE, "Steve", death.id(), RestoreScope.EVERYTHING, false, 0, 0, "Helper", null));
        scheduler.runAll();

        assertEquals("backups.action.restored-meanwhile", failure(takeNow(sword(null, 0))));
        assertCarries(item("sword", 1), item("bread", 7));
    }

    @Test
    void whileARestoreWaitsForThePlayerNothingIsGivenOut() {
        steve.state = PlayerInventories.State.DEAD;
        restores.restore(new RestoreService.Request(Captures.STEVE, "Steve", death.id(), RestoreScope.EVERYTHING, false, 0, 0, "Helper", null));
        scheduler.runAll();
        steve.state = PlayerInventories.State.READY;

        assertEquals("backups.action.already-waiting", failure(takeNow(sword(null, 0))));
        assertCarries();
    }

    @Test
    void aVanishedPlayerIsNotOnlineForStaffWhoCannotSeeThem() {
        steve.hidden = true;

        assertEquals("backups.action.offline", failure(takeNow(sword(null, 0))));
        assertCarries();
    }
}
