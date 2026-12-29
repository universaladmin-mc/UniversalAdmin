package dev.universaladmin.modules.server.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.StatusToggleRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.notification.InGameNotificationService;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.schedule.RecordedStart;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.status.PlayerStatus;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class AnnouncementTaskTest {

    private final MessageService messages = RealMessages.load("en_US");
    private final NotificationService notifications = mock(NotificationService.class);
    private final ServiceRegistry services = new ServiceRegistry();
    private final AnnouncementTask task = new AnnouncementTask(messages, notifications, services);
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        bukkit = mockStatic(Bukkit.class);
        online(3);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void severalTextsTakeTurns() {
        TaskOptions options = TaskOptions.NONE.with("texts", "a\nb\nc");
        List<Integer> shown = new ArrayList<>();
        int memory = -1;
        for (int i = 0; i < 5; i++) {
            memory = run(options, memory).memory;
            shown.add(memory);
        }

        assertEquals(List.of(0, 1, 2, 0, 1), shown);
        // Two of the texts were deleted since.
        assertEquals(0, run(TaskOptions.NONE.with("texts", "a"), 2).memory);
    }

    @Test
    void atRandomIsNeverTheSameTwiceInARow() {
        TaskOptions options = TaskOptions.NONE.with("texts", "a\nb\nc").with("order", "random");
        int last = -1;
        for (int i = 0; i < 100; i++) {
            int shown = run(options, last).memory;
            assertNotEquals(last, shown);
            assertTrue(shown >= 0 && shown < 3);
            last = shown;
        }
    }

    @Test
    void aTitleCanHaveASubtitle() {
        run(TaskOptions.NONE.with("texts", "Welcome | have fun").with("channel", "title"), -1);

        verify(notifications).broadcastTitle(eq(Component.text("Welcome")), eq(Component.text("have fun")), any(), any(), any());
    }

    /**
     * A locked chat, slow mode, the chat protection and mutes listen to what
     * players write. An announcement is sent to every player directly, so
     * none of them is asked - whatever its text and however it is shown.
     */
    @Test
    void whatPlayersMayNotWriteCanStillBeAnnounced() {
        Player player = mock(Player.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player));
        AnnouncementTask real = new AnnouncementTask(messages,
                new InGameNotificationService(mock(StatusToggleRegistry.class), messages, mock(StaffAlerts.class)), services);
        String advertising = "JOIN discord.gg/ourserver NOW!!!!!!!!!!";

        for (String channel : List.of("chat", "actionbar", "title")) {
            real.start(new RecordedStart(TaskOptions.NONE.with("texts", advertising).with("channel", channel), Duration.ZERO)).outcome().join();
        }

        verify(player).sendMessage(Component.text(advertising));
        verify(player).sendActionBar(Component.text(advertising));
        verify(player).showTitle(any(Title.class));
        bukkit.verify(Bukkit::getPluginManager, never());
    }

    @Test
    void vanishedStaffDoNotCountAsPlayers() {
        TaskOptions fromThree = TaskOptions.NONE.with("texts", "a").with("min_players", 3);
        assertTrue(task.skip(fromThree).isEmpty());

        PlayerStatus status = mock(PlayerStatus.class);
        when(status.vanishedOnline()).thenReturn(1);
        services.register(PlayerStatus.class, status);
        assertEquals("fewer than 3 players online", task.skip(fromThree).orElseThrow().text(messages));

        when(status.vanishedOnline()).thenReturn(3);
        assertEquals("nobody was online", task.skip(TaskOptions.NONE.with("texts", "a")).orElseThrow().text(messages));
    }

    @Test
    void theFormIsReadAsOptionsAndChecked() {
        TaskOptions options = task.read(GuiForm.Response.of(Map.of("channel", "actionbar", "texts", "one\n\ntwo", "order", "in-turn",
                "min_players", 4f, "sound", "keep")));

        assertEquals("Message in the action bar (2 text(s))", task.summary(options));
        assertEquals(4, options.number("min_players", 0));
        assertEquals("", options.text("sound"));
        assertTrue(task.check(options).isEmpty());
        assertTrue(task.check(options.with("texts", " \n ")).isPresent());
        assertTrue(task.check(options.with("texts", "x\n".repeat(51))).isPresent());
    }

    private RecordedStart run(TaskOptions options, int memory) {
        RecordedStart start = new RecordedStart(options, Duration.ZERO);
        start.memory = memory;
        task.start(start).outcome().join();
        return start;
    }

    private void online(int count) {
        List<Player> players = Stream.generate(() -> mock(Player.class)).limit(count).toList();
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(players);
    }
}
