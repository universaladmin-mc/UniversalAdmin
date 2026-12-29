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
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.ModuleResources;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The countdown before a restart, against a clock the test turns: its warnings and who hears that it was called off. */
class ServerLifecycleServiceTest {

    private final Plugin plugin = mock(Plugin.class);
    private final BukkitScheduler scheduler = mock(BukkitScheduler.class);
    private final BukkitTask task = mock(BukkitTask.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final MessageService messages = mock(MessageService.class);
    private final List<String> broadcasts = new ArrayList<>();
    private final List<String> heard = new ArrayList<>();
    private long nanos = Long.MAX_VALUE - 5; // System.nanoTime() may be anywhere, also about to overflow
    private ServerLifecycleService service;

    @BeforeEach
    void setUp() {
        Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong())).thenReturn(task);
        when(messages.get(any(MessageKey.class), any(Object[].class))).thenAnswer(call -> {
            Object[] args = call.getArguments();
            String key = ((MessageKey) args[0]).value();
            return key.substring(key.lastIndexOf('.') + 1) + Arrays.toString(Arrays.copyOfRange(args, 1, args.length));
        });
        doAnswer(call -> broadcasts.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(notifications).broadcast(any(Component.class));
        service = new ServerLifecycleService(plugin, mock(ModuleResources.class), notifications, messages, mock(SettingsService.class),
                () -> nanos);
    }

    @Test
    void everyWarningIsToldOnceAndMinutesAsMinutes() {
        Runnable tick = start(Duration.ofSeconds(120), List.of(10, 120, 60, 90));

        for (int quarter = 0; quarter < 4 * 115; quarter++) {
            tick.run();
            nanos += 250_000_000L;
        }
        tick.run();

        assertEquals(List.of(120, 90, 60, 10), warned());
        assertTrue(broadcasts.get(0).startsWith("countdown-warning-minutes") && broadcasts.get(0).endsWith("2]"), broadcasts.get(0));
        assertTrue(broadcasts.get(1).startsWith("countdown-warning[") && broadcasts.get(1).endsWith("90]"), broadcasts.get(1));
        assertEquals(5, service.pending().remainingSeconds());
    }

    @Test
    void aCountdownThatStartsLateLeavesOutWhatIsOver() {
        start(Duration.ofSeconds(45), List.of(900, 60, 30)).run();

        assertEquals(List.of(), warned());
    }

    @Test
    void afterAFreezeOnlyTheWarningThatIsStillTrueIsTold() {
        Runnable tick = start(Duration.ofSeconds(120), List.of(120, 60, 30, 10));
        tick.run();

        nanos += Duration.ofSeconds(95).toNanos();
        tick.run();
        tick.run();

        assertEquals(List.of(120, 30), warned());
    }

    @Test
    void callingItOffIsHeardOnceByWhoeverStartedIt() {
        start(Duration.ofSeconds(60), List.of(60)).run();

        assertTrue(service.cancel(Component.text("moved")));
        assertFalse(service.cancel());

        verify(task).cancel();
        assertEquals("moved", broadcasts.getLast());
        assertEquals(List.of("60", "cancelled"), heard);
        assertEquals(ServerLifecycleService.PendingAction.NONE, service.pending().action());
    }

    @Test
    void whatEveryoneReadsIsInTheServersLanguage() {
        List<String> languages = new ArrayList<>();
        start(Duration.ofSeconds(60), List.of(60)).run();
        when(messages.get(any(MessageKey.class), any(Object[].class))).thenAnswer(call -> {
            languages.add(LocaleScope.current());
            return "text";
        });

        LocaleScope.run("de_DE", () -> service.cancel());

        assertFalse(languages.isEmpty());
        assertTrue(languages.stream().allMatch(Objects::isNull), languages.toString());
    }

    @Test
    void onlyOneCountdownAtATime() {
        start(Duration.ofSeconds(60), List.of(60));

        assertFalse(service.schedule(ServerLifecycleService.PendingAction.SHUTDOWN, null, Duration.ofSeconds(5), List.of(),
                new ServerLifecycleService.CountdownListener() { }));
    }

    private Runnable start(Duration remaining, List<Integer> warnings) {
        assertTrue(service.schedule(ServerLifecycleService.PendingAction.RESTART, null, remaining, warnings,
                new ServerLifecycleService.CountdownListener() {
                    @Override
                    public void warned(int remainingSeconds) {
                        heard.add(String.valueOf(remainingSeconds));
                    }

                    @Override
                    public void cancelled() {
                        heard.add("cancelled");
                    }
                }));
        ArgumentCaptor<Runnable> tick = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).runTaskTimer(eq(plugin), tick.capture(), anyLong(), anyLong());
        return tick.getValue();
    }

    private List<Integer> warned() {
        return heard.stream().map(Integer::valueOf).toList();
    }
}
