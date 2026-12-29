package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.backups.action.BackupActionIds;
import dev.universaladmin.modules.backups.action.RestoreBackupAction;
import dev.universaladmin.modules.backups.command.BackupCommands;
import dev.universaladmin.modules.backups.gui.BackupsGui;
import dev.universaladmin.network.NetworkService;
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
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** {@code /admin restore}. */
class BackupCommandsTest {

    private final InMemoryBackups database = new InMemoryBackups();
    private final Logger logger = Logger.getLogger("BackupCommandsTest");
    private final BackupService backups = new BackupService(
            database, new InventoryPacker(new Items(), logger), cause -> 10, () -> 0, new ImmediateScheduler(), logger);
    private final BackupsGui gui = mock(BackupsGui.class);
    private final ActionExecutor executor = mock(ActionExecutor.class);
    private final AdminCommand restore = BackupCommands.all(backups, mock(RestoreService.class), gui, mock(NetworkService.class)).stream()
            .filter(command -> command.name().equals("restore")).findFirst().orElseThrow();
    private final Player steve = mock(Player.class);
    private final Player helper = mock(Player.class);
    private final List<String> answers = new ArrayList<>();
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        when(steve.getUniqueId()).thenReturn(Captures.STEVE);
        when(steve.getName()).thenReturn("Steve");
        when(helper.getUniqueId()).thenReturn(UUID.randomUUID());
        when(helper.getName()).thenReturn("Helper");
        when(helper.locale()).thenReturn(Locale.US);
        when(helper.canSee(steve)).thenReturn(true);
        doAnswer(message -> answers.add(PlainTextComponentSerializer.plainText().serialize(message.getArgument(0))))
                .when(helper).sendMessage(any(Component.class));
        when(executor.execute(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(ActionResult.success(null)));
        bukkit = mockStatic(Bukkit.class);
        OfflinePlayer known = mock(OfflinePlayer.class);
        when(known.getUniqueId()).thenReturn(Captures.STEVE);
        when(known.getName()).thenReturn("Steve");
        when(known.hasPlayedBefore()).thenReturn(true);
        bukkit.when(() -> Bukkit.getOfflinePlayerIfCached("Steve")).thenReturn(known);
        bukkit.when(() -> Bukkit.getPlayer(Captures.STEVE)).thenReturn(steve);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(steve, helper));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private void run(String... args) {
        restore.execute(new CommandInvocation(helper, Actor.player(helper.getUniqueId(), "Helper", PermissionEvaluator.allowAll()),
                "admin restore", List.of(args), new CommandInvocation.CommandEnvironment(
                        RealMessages.load("en_US"), executor, new ImmediateScheduler(), logger)));
    }

    private BackupSummary save(BackupCause cause, int amount) {
        return backups.save(Captures.of(cause, item("stone", amount))).join().backup();
    }

    @Test
    void withoutAnIdItShowsTheListOnlyToWhoMaySeeIt() {
        run("Steve");
        verify(gui, never()).openPlayer(any(), any());
        assertEquals(1, answers.size());

        when(helper.hasPermission("universaladmin.backups.view")).thenReturn(true);
        run("Steve");
        verify(gui).openPlayer(eq(helper), any());
    }

    @Test
    void afterSingleItemsWereGivenOutItWantsAConfirmation() {
        BackupSummary quit = save(BackupCause.QUIT, 5);
        database.markHandedOut(quit, new Handout(false, 0, 1, "Admin", Instant.now()), null).join();

        run("Steve", "last");
        verify(executor, never()).execute(any(), any(), any());
        assertTrue(answers.getFirst().contains("confirm"), answers.getFirst());

        run("Steve", "last", "confirm");
        verify(executor).execute(eq(BackupActionIds.RESTORE), any(),
                eq(new RestoreBackupAction.Input(Captures.STEVE, "Steve", quit.id(), RestoreScope.EVERYTHING, false, 0, 1)));
    }

    @Test
    void aBackupThatGivesAVanishedPlayerAwayIsNotFound() {
        BackupSummary quit = save(BackupCause.QUIT, 5);
        when(steve.getLastLogin()).thenReturn(quit.createdAt().toEpochMilli() + 1);
        while (!Instant.now().isAfter(quit.createdAt().plusMillis(1))) {
            Thread.onSpinWait();
        }
        BackupSummary join = save(BackupCause.JOIN, 6);
        when(helper.canSee(steve)).thenReturn(false);

        run("Steve", String.valueOf(join.id()));
        verify(executor, never()).execute(any(), any(), any());

        run("Steve", "last");
        verify(executor).execute(eq(BackupActionIds.RESTORE), any(), eq(RestoreBackupAction.Input.of(quit, RestoreScope.EVERYTHING, false)));
    }
}
