package dev.universaladmin.modules.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.ModuleResources;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * The countdown, against a clock the test turns: one at a time, every warning
 * once, it can be called off, and everybody reads it in their own language.
 */
class ServerLifecycleServiceTest {

    private final MessageService messages = RealMessages.load("en_US");
    private final Player german = player(Locale.GERMANY);
    private final Player english = player(Locale.US);
    private final List<String> toGerman = new ArrayList<>();
    private final List<String> toEnglish = new ArrayList<>();
    private final List<String> heard = new ArrayList<>();
    private final BukkitTask task = mock(BukkitTask.class);
    private final Server server = mock(Server.class);
    private long nanos = Long.MAX_VALUE - 5; // System.nanoTime() may be anywhere, also about to overflow
    private Runnable tick;
    private ServerLifecycleService service;
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(german, english));
        Plugin plugin = mock(Plugin.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong())).thenAnswer(call -> {
            tick = call.getArgument(1);
            return task;
        });
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(ServerSettings.COUNTDOWN_ENABLED)).thenReturn(true);
        when(settings.get(ServerSettings.COUNTDOWN_BROADCAST_STEPS)).thenReturn(List.of("1", "2"));
        NotificationService notifications = mock(NotificationService.class);
        doAnswer(call -> {
            Player player = call.getArgument(0).equals(german.getUniqueId()) ? german : english;
            Notification notification = call.getArgument(1);
            (player == german ? toGerman : toEnglish).add(LocaleScope.call(messages.localeOf(player), notification.localized()));
            return null;
        }).when(notifications).notifyPlayer(any(), any());
        service = new ServerLifecycleService(plugin, mock(ModuleResources.class), notifications, messages, settings, () -> nanos);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void everyoneReadsTheCountdownInTheirOwnLanguage() {
        assertTrue(service.scheduleRestart("update"));
        tick.run();

        assertEquals(List.of("<yellow>Restart in 2 second(s)."), toEnglish);
        assertEquals(1, toGerman.size());
        assertTrue(toGerman.get(0).contains("Neustart"), toGerman.get(0));
    }

    @Test
    void cancellingIsNotAnnouncedInTheStaffMembersLanguage() {
        service.scheduleShutdown(null);

        LocaleScope.run("de_DE", () -> assertTrue(service.cancel()));

        verify(task).cancel();
        assertEquals(List.of("<green>Shutdown cancelled."), toEnglish);
        assertFalse(toGerman.get(0).contains("cancelled"), toGerman.get(0));
        assertFalse(service.cancel());
    }

    @Test
    void aSecondRequestWaitsForTheFirst() {
        assertTrue(service.scheduleShutdown("first"));

        assertFalse(service.scheduleRestart("second"));
        assertFalse(service.schedule(ServerLifecycleService.PendingAction.RESTART, "third", Duration.ofSeconds(5), List.of(), listener()));

        assertEquals(ServerLifecycleService.PendingAction.SHUTDOWN, service.pending().action());
        assertEquals("first", service.pending().reason());
    }

    @Test
    void whoeverWaitsForACountdownIsAskedUntilTheTimeIsOver() {
        List<Duration> asked = new ArrayList<>();
        AtomicInteger tooLate = new AtomicInteger();
        service.keepTrying(Duration.ofSeconds(3), left -> !asked.add(left), tooLate::incrementAndGet);

        pass(Duration.ofSeconds(1));
        pass(Duration.ofSeconds(1));
        verify(task, Mockito.never()).cancel();
        pass(Duration.ofSeconds(2));

        assertEquals(List.of(Duration.ofSeconds(2), Duration.ofSeconds(1), Duration.ZERO), asked);
        assertEquals(1, tooLate.get());
        verify(task).cancel();

        service.keepTrying(Duration.ofSeconds(3), left -> true, tooLate::incrementAndGet);
        pass(Duration.ofSeconds(5));
        assertEquals(1, tooLate.get(), "it began");
        verify(task, Mockito.times(2)).cancel();
    }

    @Test
    void theServerRestartsOnceAfterTheLastStep() {
        service.scheduleRestart(null);
        tick.run();
        pass(Duration.ofSeconds(1));
        verify(server, Mockito.never()).restart();
        bukkit.when(Bukkit::getServer).thenReturn(server);
        pass(Duration.ofSeconds(1));

        verify(server).restart();
        assertEquals(ServerLifecycleService.PendingAction.NONE, service.pending().action());
    }

    @Test
    void everyWarningIsToldOnceAndMinutesAsMinutes() {
        start(Duration.ofSeconds(120), List.of(10, 120, 60, 90));

        for (int quarter = 0; quarter < 4 * 115; quarter++) {
            pass(Duration.ofMillis(250));
        }

        assertEquals(List.of("120", "90", "60", "10"), heard);
        assertEquals(List.of("<yellow>Restart in 2 minute(s).", "<yellow>Restart in 90 second(s).", "<yellow>Restart in 1 minute(s).",
                "<yellow>Restart in 10 second(s)."), toEnglish);
        assertEquals(5, service.pending().remainingSeconds());
    }

    @Test
    void aCountdownThatStartsLateLeavesOutWhatIsOver() {
        start(Duration.ofSeconds(45), List.of(900, 60, 30));

        assertEquals(List.of(), heard);
    }

    @Test
    void afterAFreezeOnlyTheWarningThatIsStillTrueIsTold() {
        start(Duration.ofSeconds(120), List.of(120, 60, 30, 10));

        pass(Duration.ofSeconds(95));
        pass(Duration.ZERO);

        assertEquals(List.of("120", "30"), heard);
    }

    @Test
    void callingItOffIsHeardOnceByWhoeverStartedIt() {
        start(Duration.ofSeconds(60), List.of(60));

        assertTrue(service.cancel(() -> "moved"));
        assertFalse(service.cancel());

        verify(task).cancel();
        assertEquals("moved", toEnglish.getLast());
        assertEquals("moved", toGerman.getLast());
        assertEquals(List.of("60", "cancelled"), heard);
    }

    private void start(Duration remaining, List<Integer> warnings) {
        assertTrue(service.schedule(ServerLifecycleService.PendingAction.RESTART, null, remaining, warnings, listener()));
        tick.run();
    }

    private void pass(Duration time) {
        nanos += time.toNanos();
        tick.run();
    }

    private ServerLifecycleService.CountdownListener listener() {
        return new ServerLifecycleService.CountdownListener() {
            @Override
            public void warned(int remainingSeconds) {
                heard.add(String.valueOf(remainingSeconds));
            }

            @Override
            public void cancelled() {
                heard.add("cancelled");
            }
        };
    }

    private static Player player(Locale locale) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.locale()).thenReturn(locale);
        return player;
    }
}
