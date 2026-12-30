package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.backups.action.ApplyWaitingRestoreAction;
import dev.universaladmin.modules.backups.action.CreateBackupAction;
import dev.universaladmin.modules.backups.action.RestoreNotices;
import dev.universaladmin.modules.backups.action.TeleportToBackupAction;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.AlertChoices;
import dev.universaladmin.notification.DefaultStaffAlerts;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** What staff hear from the module's other actions. */
class BackupActionsTest {

    private final ImmediateScheduler scheduler = new ImmediateScheduler();
    private final Logger logger = Logger.getLogger("BackupActionsTest");
    private final Steve steve = new Steve();
    private int keepBeforeStaffMode = 5;
    private final BackupService backups = new BackupService(new InMemoryBackups(), new InventoryPacker(new Items(), logger),
            cause -> cause == BackupCause.STAFF_MODE ? keepBeforeStaffMode : 10, () -> 0, scheduler, logger);
    private final RestoreService restores = mock(RestoreService.class);
    private final ActionContext admin =
            new ActionContext(Actor.player(UUID.randomUUID(), "Admin", PermissionEvaluator.allowAll()), Source.GUI);

    private String create() {
        ActionResult<BackupSummary> result = new CreateBackupAction(backups, steve, scheduler)
                .execute(admin, new PlayerRef(Captures.STEVE, "Steve")).join();
        return assertInstanceOf(ActionResult.Failure.class, result).messageKey().value();
    }

    @Test
    void aBackupBeforeStaffModeIsOnlyPromisedIfThereIsOne() {
        steve.state = PlayerInventories.State.STAFF_MODE;
        assertEquals("backups.action.staff-mode", create());

        keepBeforeStaffMode = 0;
        assertEquals("backups.action.staff-mode-no-backup", create());
    }

    @Test
    void aVanishedPlayerCannotBeBackedUpByWhoDoesNotSeeThem() {
        steve.carries(item("sword", 1));
        steve.hidden = true;

        assertEquals("backups.action.offline", create());
        assertEquals(0, steve.windowsClosed);
    }

    @Test
    void theBackupOfSomebodyElseLeadsNowhere() {
        BackupSummary quit = backups.save(Captures.of(BackupCause.QUIT, item("sword", 1))).join().backup();

        ActionResult<Void> result = new TeleportToBackupAction(backups, restores, scheduler, mock(NetworkService.class))
                .execute(admin, new TeleportToBackupAction.Input(UUID.randomUUID(), "Alex", quit.id())).join();

        assertEquals("backups.action.not-found", assertInstanceOf(ActionResult.Failure.class, result).messageKey().value());
    }

    // --- Waiting restores -------------------------------------------------------

    private final Player player = mock(Player.class);
    private final List<String> heardByAdmin = new ArrayList<>();
    private final List<String> heardByHelper = new ArrayList<>();
    private final Player online = staff(heardByAdmin);
    private final Player helper = staff(heardByHelper);

    private Player staff(List<String> heard) {
        Player staff = mock(Player.class);
        when(staff.getUniqueId()).thenReturn(UUID.randomUUID());
        when(staff.locale()).thenReturn(Locale.US);
        when(staff.canSee(player)).thenReturn(true);
        doAnswer(message -> heard.add(PlainTextComponentSerializer.plainText().serialize(message.getArgument(0))))
                .when(staff).sendMessage(any(Component.class));
        return staff;
    }

    private final ServiceRegistry services = new ServiceRegistry();

    private void applyWaiting(RestoreOutcome outcome, RestoreOrder order) {
        when(restores.applyWaiting(Captures.STEVE)).thenReturn(CompletableFuture.completedFuture(outcome));
        UUID adminId = online.getUniqueId();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(Captures.STEVE)).thenReturn(player);
            bukkit.when(() -> Bukkit.getPlayer(adminId)).thenReturn(online);
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player, online, helper));
            new ApplyWaitingRestoreAction(restores, new RestoreNotices(RealMessages.load("en_US"), new DefaultStaffAlerts(services)), scheduler).execute(admin, order).join();
        }
    }

    private RestoreOrder order() {
        when(player.getUniqueId()).thenReturn(Captures.STEVE);
        when(player.locale()).thenReturn(Locale.US);
        return new RestoreOrder(Captures.STEVE, "Steve", 7, RestoreScope.EVERYTHING, null, "Admin", online.getUniqueId(), Instant.now(), "Steve");
    }

    private RestoreOutcome.Applied applied(int unreadable) {
        BackupSummary backup = backups.save(Captures.of(BackupCause.QUIT, item("sword", 1))).join().backup();
        return new RestoreOutcome.Applied(backup, RestoreScope.EVERYTHING, null, unreadable);
    }

    @Test
    void whoAskedForItHearsWhatWasMissing() {
        applyWaiting(applied(3), order());

        assertEquals(1, heardByAdmin.size());
        assertTrue(heardByAdmin.getFirst().contains("which are missing: 3"), heardByAdmin.getFirst());
        assertEquals(List.of(), heardByHelper);
    }

    @Test
    void whoCannotSeeThePlayerDoesNotHearThatItReachedThem() {
        when(online.canSee(player)).thenReturn(false);

        applyWaiting(applied(0), order());

        assertEquals(List.of(), heardByAdmin);
    }

    @Test
    void everybodyWhoMayRestoreHearsThatOneWasGivenUp() {
        RestoreOrder order = order();
        applyWaiting(new RestoreOutcome.GivenUp(order, RestoreOutcome.Obstacle.UNSTEADY), order);
        assertEquals(1, heardByAdmin.size(), "who asked for it");
        assertEquals(List.of(), heardByHelper);

        when(helper.hasPermission("universaladmin.backups.restore")).thenReturn(true);
        for (RestoreOutcome.Obstacle obstacle : RestoreOutcome.Obstacle.values()) {
            applyWaiting(new RestoreOutcome.GivenUp(order, obstacle), order);
        }
        assertEquals(RestoreOutcome.Obstacle.values().length, heardByHelper.size());
        heardByHelper.forEach(text -> assertTrue(text.contains("#7") && text.contains("Steve"), text));
    }

    @Test
    void whoAskedForItHearsThatItWasGivenUpEvenWithTheAlertSwitchedOff() {
        when(online.hasPermission("universaladmin.backups.restore")).thenReturn(true);
        when(helper.hasPermission("universaladmin.backups.restore")).thenReturn(true);
        services.register(AlertChoices.class, (player, kind) -> kind.equals(RestoreNotices.ALERT.id()));

        RestoreOrder order = order();
        applyWaiting(new RestoreOutcome.GivenUp(order, RestoreOutcome.Obstacle.UNSTEADY), order);

        assertEquals(1, heardByAdmin.size());
        assertEquals(List.of(), heardByHelper);
    }

    @Test
    void anotherRoundIsNothingToTellAnybody() {
        when(helper.hasPermission("universaladmin.backups.restore")).thenReturn(true);

        applyWaiting(new RestoreOutcome.Unsteady(), order());

        assertEquals(List.of(), heardByAdmin);
        assertEquals(List.of(), heardByHelper);
    }
}
