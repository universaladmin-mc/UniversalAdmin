package dev.universaladmin.modules.moderation.notes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.moderation.ModerationAlerts;
import dev.universaladmin.modules.moderation.ModerationSettings;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/** What the team writes about one of their own is for the others - and nothing says that there is something. */
class NoteAccessTest {

    private static final String REFUSED = "Only the others on the team see whether there are notes about you.";

    private final Player helper = player("Helper");
    private final Player colleague = player("Colleague");
    private final PlayerRef aboutHelper = new PlayerRef(helper.getUniqueId(), "Helper");
    private final Set<UUID> topStaff = new HashSet<>();
    private final NoteAccess access = new NoteAccess(topStaff::contains);

    private final PlayerNoteRepository notes = mock(PlayerNoteRepository.class);
    private final MessageService messages = RealMessages.load("en_US");
    private final TaskScheduler scheduler = mock(TaskScheduler.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final StaffAlerts alerts = mock(StaffAlerts.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final ActionRegistry registry = new ActionRegistry();
    private final ActionExecutor executor;
    private final NotesSupport.Context ctx;

    NoteAccessTest() {
        AuditService audit = mock(AuditService.class);
        when(audit.record(any())).thenReturn(CompletableFuture.completedFuture(null));
        executor = new ActionExecutor(registry, audit, Logger.getAnonymousLogger());
        registry.register(ActionDefinition.builder(new NoteActions.Add(notes, access)).build());
        registry.register(ActionDefinition.builder(new NoteActions.Remove(notes, executor, access)).build());
        ctx = new NotesSupport.Context(null, messages, scheduler, executor, notes, access, settings, notifications, alerts);
    }

    @BeforeEach
    void oneNoteAboutTheHelper() {
        PlayerNote note = new PlayerNote(7, helper.getUniqueId(), "Helper", null, "Console", "gives items to friends", Instant.now());
        when(notes.findById(7L)).thenReturn(CompletableFuture.completedFuture(Optional.of(note)));
        when(notes.findById(8L)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(notes.findByTarget(eq(helper.getUniqueId()), anyInt())).thenReturn(CompletableFuture.completedFuture(List.of(note)));
        when(notes.countByTarget(helper.getUniqueId())).thenReturn(CompletableFuture.completedFuture(1));
        when(notes.deleteById(anyLong())).thenReturn(CompletableFuture.completedFuture(null));
        when(notes.save(any())).thenReturn(CompletableFuture.completedFuture(note));
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(scheduler).runOnMainThread(any());
    }

    @Test
    void theCommandSaysNothingAboutThem() {
        String told = list(helper);

        assertTrue(told.contains(REFUSED), told);
        verify(notes, never()).findByTarget(any(), anyInt());
        assertTrue(list(colleague).contains("gives items to friends"));
    }

    /** Whoever nobody is above would otherwise be the only one who cannot see all notes. */
    @Test
    void anOwnerReadsThemAll() {
        topStaff.add(helper.getUniqueId());

        assertTrue(list(helper).contains("gives items to friends"));
        assertNotNull(NotesSupport.menuEntry(ctx).detailedIcon(helper, aboutHelper));
        assertInstanceOf(ActionResult.Success.class, remove(helper, 7));
    }

    @Test
    void theNumberOnTheProfileIsNotLookedUp() {
        assertNull(NotesSupport.menuEntry(ctx).detailedIcon(helper, aboutHelper));
        verify(notes, never()).countByTarget(any());

        assertNotNull(NotesSupport.menuEntry(ctx).detailedIcon(colleague, aboutHelper));
    }

    /** "That note is about you" would be the answer they are not to have. */
    @Test
    void removingOneIsAnsweredAsIfThereWereNone() {
        ActionResult.Failure<PlayerNote> theirs = assertInstanceOf(ActionResult.Failure.class, remove(helper, 7));
        ActionResult.Failure<PlayerNote> none = assertInstanceOf(ActionResult.Failure.class, remove(helper, 8));

        assertEquals(none.reason(), theirs.reason());
        assertEquals(none.messageKey(), theirs.messageKey());
        verify(notes, never()).deleteById(anyLong());

        assertInstanceOf(ActionResult.Success.class, remove(colleague, 7));
    }

    @Test
    void nobodyWritesOneAboutThemselves() {
        ActionResult.Failure<PlayerNote> refused = assertInstanceOf(ActionResult.Failure.class, add(helper));

        assertEquals("moderation.notes.about-yourself", refused.messageKey().value());
        verify(notes, never()).save(any());

        assertInstanceOf(ActionResult.Success.class, add(colleague));
    }

    /** "Helper joined and has one staff note" was told to the helper, too. */
    @Test
    void whoJoinsIsNotToldAboutTheirOwn() {
        when(helper.canSee(helper)).thenReturn(true);
        when(colleague.canSee(helper)).thenReturn(true);

        helperJoins();

        verify(notifications).notifyPlayer(eq(colleague.getUniqueId()), any());
        verify(notifications, never()).notifyPlayer(eq(helper.getUniqueId()), any());
        verify(notifications, never()).notifyStaff(eq(ModerationAlerts.NOTES), any());
    }

    @Test
    void whoComesBackVanishedIsNotAnnouncedToThoseWhoMayNotSeeThem() {
        helperJoins();

        verify(notifications, never()).notifyPlayer(any(), any());
    }

    private void helperJoins() {
        when(settings.get(ModerationSettings.NOTES_JOIN_ALERT)).thenReturn(true);
        when(alerts.receivers(ModerationAlerts.NOTES)).thenReturn(List.of(helper, colleague));
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getConsoleSender).thenReturn(console);
            new NotesSupport.JoinAlertListener(ctx).onJoin(new PlayerJoinEvent(helper, Component.empty()));
        }
        verify(notes).countByTarget(helper.getUniqueId());
        verify(alerts).receivers(ModerationAlerts.NOTES);
    }

    private String list(Player staff) {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getOfflinePlayerIfCached("Helper")).thenReturn(helper);
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            new NotesSupport.NotesCommand(ctx).execute(new CommandInvocation(staff, actor(staff), "admin notes", List.of("Helper"),
                    new CommandInvocation.CommandEnvironment(messages, executor, scheduler, Logger.getAnonymousLogger())));
        }
        ArgumentCaptor<Component> told = ArgumentCaptor.forClass(Component.class);
        verify(staff, atLeastOnce()).sendMessage(told.capture());
        return told.getAllValues().stream().map(PlainTextComponentSerializer.plainText()::serialize).reduce("", String::concat);
    }

    private ActionResult<PlayerNote> remove(Player staff, long id) {
        return executor.<Long, PlayerNote>execute(NoteActions.REMOVE, context(staff), id).join();
    }

    private ActionResult<PlayerNote> add(Player staff) {
        return executor.<NoteActions.AddInput, PlayerNote>execute(NoteActions.ADD, context(staff),
                new NoteActions.AddInput(aboutHelper.id(), aboutHelper.name(), "was never late")).join();
    }

    private static ActionContext context(Player staff) {
        return new ActionContext(actor(staff), Source.GUI);
    }

    private static Actor actor(Player staff) {
        return Actor.player(staff.getUniqueId(), staff.getName(), PermissionEvaluator.allowAll());
    }

    private static Player player(String name) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn(name);
        when(player.isOnline()).thenReturn(true);
        when(player.locale()).thenReturn(Locale.US);
        return player;
    }
}
