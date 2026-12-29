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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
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

/** The countdown: one at a time, it can be called off, and everybody reads it in their own language. */
class ServerLifecycleServiceTest {

    private final MessageService messages = RealMessages.load("en_US");
    private final Player german = player(Locale.GERMANY);
    private final Player english = player(Locale.US);
    private final List<String> toGerman = new ArrayList<>();
    private final List<String> toEnglish = new ArrayList<>();
    private final BukkitTask task = mock(BukkitTask.class);
    private final Server server = mock(Server.class);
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
        service = new ServerLifecycleService(plugin, mock(ModuleResources.class), notifications, messages, settings);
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

        assertEquals(ServerLifecycleService.PendingAction.SHUTDOWN, service.pending().action());
        assertEquals("first", service.pending().reason());
    }

    @Test
    void theServerRestartsOnceAfterTheLastStep() {
        service.scheduleRestart(null);
        tick.run();
        tick.run();
        verify(server, Mockito.never()).restart();
        bukkit.when(Bukkit::getServer).thenReturn(server);
        tick.run();

        verify(server).restart();
        assertEquals(ServerLifecycleService.PendingAction.NONE, service.pending().action());
    }

    private static Player player(Locale locale) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.locale()).thenReturn(locale);
        return player;
    }
}
