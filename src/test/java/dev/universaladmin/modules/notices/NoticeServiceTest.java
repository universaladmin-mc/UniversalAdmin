package dev.universaladmin.modules.notices;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.notices.jdbc.JdbcNoticeRepository;
import dev.universaladmin.notice.NoticeReceipt;
import dev.universaladmin.notice.NoticeSource;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import javax.sql.DataSource;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/** Telling a player later what happened while they were gone - against a real SQLite database two servers share. */
class NoticeServiceTest {

    private static final Instant MONDAY = Instant.parse("2026-12-28T12:00:00Z");
    private static final Duration A_MOMENT = Duration.ofSeconds(5);

    @TempDir
    Path dir;

    private final UUID mia = UUID.randomUUID();
    private final Set<UUID> frozen = new HashSet<>();
    private final List<String> read = new ArrayList<>();
    private final Clock clock = mock(Clock.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final Warnings warnings = new Warnings();
    private Instant now = MONDAY;
    private DataSource dataSource;
    private MockedStatic<Bukkit> bukkit;
    private NoticeService lobby;
    private NoticeService survival;

    /** The warnings in force, by number. */
    private static final class Warnings implements NoticeSource {
        private final Map<Long, String> inForce = new HashMap<>();
        private boolean broken;
        private boolean tells = true;

        @Override
        public String kind() {
            return "warning";
        }

        @Override
        public boolean tellsHere() {
            return tells;
        }

        @Override
        public CompletableFuture<Map<Long, UnaryOperator<String>>> texts(UUID playerId, Collection<Long> refs) {
            return broken ? CompletableFuture.failedFuture(new IllegalStateException("no database"))
                    : CompletableFuture.completedFuture(refs.stream().filter(inForce::containsKey).collect(Collectors.toMap(ref -> ref,
                            ref -> ago -> "warned " + ago + ": " + inForce.get(ref))));
        }
    }

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("notices.db"), dir);
        MigrationRunner runner = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        runner.register(new NoticesMigration());
        runner.runPending();
        when(clock.instant()).thenAnswer(call -> now);
        when(settings.get(NoticesSettings.WAIT_FOR)).thenReturn(Duration.ofDays(90));
        bukkit = mockStatic(Bukkit.class);
        lobby = server();
        survival = server();
    }

    @AfterEach
    void tearDown() throws Exception {
        bukkit.close();
        ((AutoCloseable) dataSource).close();
    }

    private NoticeService server() {
        return server(settings, new ImmediateScheduler());
    }

    private NoticeService server(SettingsService settings, TaskScheduler scheduler) {
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setFilter(record -> false);
        NoticeService server = new NoticeService(new JdbcNoticeRepository(dataSource, new ImmediateScheduler()), settings,
                RealMessages.load("en_US"), scheduler, frozen::contains, clock, quiet);
        server.register(warnings);
        return server;
    }

    private void warned(long number, String reason, Instant at) {
        warnings.inForce.put(number, reason);
        lobby.happened("warning", number, mia, at);
    }

    /** Joins {@code server}; what they are told ends up in {@link #read}. */
    private Player joins(NoticeService server, Locale language) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(mia);
        when(player.locale()).thenReturn(language);
        doAnswer(call -> read.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(player).sendMessage(any(Component.class));
        bukkit.when(() -> Bukkit.getPlayer(mia)).thenReturn(player);
        server.joined(player);
        return player;
    }

    private Player joinsAndPlays(NoticeService server) {
        Player player = joins(server, Locale.US);
        now = now.plus(A_MOMENT);
        server.plays(player);
        return player;
    }

    private NoticeReceipt receipt(long number) {
        return lobby.receipts("warning", List.of(number)).join().get(number);
    }

    @Test
    void whatHappenedWhileOfflineIsToldAtTheNextJoinAndOnlyOnce() {
        warned(1, "spam", now);
        now = now.plus(Duration.ofDays(2));
        assertFalse(receipt(1).seen());

        Player player = joinsAndPlays(survival);
        assertEquals(List.of("warned 2 days ago: spam [Understood]"), read);
        assertEquals(now, receipt(1).seenAt());
        assertFalse(receipt(1).confirmed());

        survival.plays(player);
        survival.left(player);
        joinsAndPlays(survival);
        joinsAndPlays(lobby);
        assertEquals(1, read.size(), read.toString());
    }

    @Test
    void severalAreOneMessageInTheLanguageOfThePlayer() {
        warned(1, "Spam", now);
        warned(2, "Beleidigung", now.plus(Duration.ofHours(1)));
        now = now.plus(Duration.ofHours(3));

        Player player = joins(lobby, Locale.GERMANY);
        now = now.plus(A_MOMENT);
        lobby.plays(player);

        assertEquals(List.of("""
                Während du weg warst:
                - warned vor 2 Stunden: Beleidigung
                - warned vor 3 Stunden: Spam
                [Verstanden]"""), read);
    }

    /** An auth plugin refuses to let anybody move, a frozen player cannot either: nothing is shown, and nothing is lost. */
    @Test
    void nobodyIsToldBeforeTheyPlay() {
        warned(1, "spam", now);
        Player player = joins(lobby, Locale.US);
        lobby.plays(player);
        assertEquals(List.of(), read, "right after joining");

        now = now.plus(A_MOMENT);
        frozen.add(mia);
        lobby.plays(player);
        assertEquals(List.of(), read, "while frozen");
        assertFalse(receipt(1).seen());

        frozen.clear();
        lobby.plays(player);
        assertEquals(1, read.size());
    }

    /** Auth plugins refuse a step and a message before the password, but not a key of the hotbar: whoever presses it may be a stranger. */
    @Test
    void aKeyOfTheHotbarTellsNothing() {
        warned(1, "spam", now);
        Player stranger = joins(lobby, Locale.US);
        now = now.plus(A_MOMENT);
        List<Event> beforeThePassword = List.of(
                new PlayerItemHeldEvent(stranger, 0, 1),
                new PlayerMoveEvent(stranger, new Location(null, 1.5, 64, 1.5), new Location(null, 1.7, 60, 1.3, 90, 10)));
        beforeThePassword.forEach(event -> fire(new NoticeListener(lobby), event));
        assertEquals(List.of(), read);
        assertFalse(receipt(1).seen());

        fire(new NoticeListener(lobby), new PlayerMoveEvent(stranger, new Location(null, 1.5, 64, 1.5), new Location(null, 2.1, 64, 1.5)));
        assertEquals(1, read.size());
    }

    /** Hands {@code event} to every handler for it, like the server does. */
    private static void fire(Listener listener, Event event) {
        for (Method method : listener.getClass().getDeclaredMethods()) {
            if (method.isAnnotationPresent(EventHandler.class) && method.getParameterTypes()[0] == event.getClass()) {
                try {
                    method.invoke(listener, event);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            }
        }
    }

    /** Whoever is online is told right away, by the server they are on; the one it happened on may write its line later. */
    @Test
    void whoWasToldRightAwayIsNotToldAgain() {
        Player player = joinsAndPlays(survival);
        survival.told("warning", 1, mia, now);
        warned(1, "spam", now);
        warned(2, "spam", now);
        survival.told("warning", 2, mia, now);
        survival.left(player);

        joinsAndPlays(lobby);
        assertEquals(List.of(), read);
        assertTrue(receipt(1).seen() && receipt(2).seen());
    }

    /** Somebody's very first words are an advertisement: they read the warning, take a step, and need not read it again. */
    @Test
    void whoWasToldBeforeTheirFirstStepHasSeenItWithThatStep() {
        Player player = joins(lobby, Locale.US);
        warned(1, "spam", now);
        lobby.told("warning", 1, mia, now);
        assertFalse(receipt(1).seen(), "a stranger could have read it");

        now = now.plus(A_MOMENT);
        lobby.plays(player);
        assertEquals(List.of(), read);
        assertEquals(now, receipt(1).seenAt());
    }

    @Test
    void whoLeavesWithoutAStepIsToldAgain() {
        Player stranger = joins(lobby, Locale.US);
        warned(1, "spam", now);
        lobby.told("warning", 1, mia, now);
        now = now.plus(A_MOMENT);
        lobby.left(stranger);

        joinsAndPlays(lobby);
        assertEquals(1, read.size());
    }

    @Test
    void whatIsToldAnywayNamesWhatTheyWereJustToldAsWell() {
        warned(1, "from yesterday", now);
        now = now.plus(Duration.ofDays(1));
        Player player = joins(lobby, Locale.US);
        warned(2, "from just now", now);
        lobby.told("warning", 2, mia, now);

        now = now.plus(A_MOMENT);
        lobby.plays(player);
        assertTrue(read.getFirst().contains("from yesterday") && read.getFirst().contains("from just now"), read.toString());
        assertTrue(receipt(1).seen() && receipt(2).seen());
    }

    @Test
    void whatHasSettledItselfIsNotTold() {
        warned(1, "by mistake", now);
        warnings.inForce.remove(1L);

        joinsAndPlays(lobby);
        assertEquals(List.of(), read);
        assertTrue(lobby.receipts("warning", List.of(1L)).join().isEmpty());
    }

    @Test
    void aFailedLookupLosesNothing() {
        warned(1, "spam", now);
        warnings.broken = true;
        Player player = joinsAndPlays(lobby);
        lobby.left(player);
        assertEquals(List.of(), read);

        warnings.broken = false;
        joinsAndPlays(lobby);
        assertEquals(1, read.size());
    }

    /** Reports switched off: nobody knows what the notice says, so it waits until they are back. */
    @Test
    void aKindWithoutASourceWaitsOn() {
        warned(1, "spam", now);
        survival.unregister(warnings);
        joinsAndPlays(survival);
        assertEquals(List.of(), read);

        joinsAndPlays(lobby);
        assertEquals(1, read.size());
    }

    /** {@code reports.notify-reporter: false} on the lobby of a network: nobody is told there, and the others still know it. */
    @Test
    void whereItIsSwitchedOffItWaitsOn() {
        warned(1, "spam", now);
        warnings.tells = false;
        joinsAndPlays(lobby);
        assertEquals(List.of(), read);

        warnings.tells = true;
        joinsAndPlays(survival);
        assertEquals(1, read.size());
    }

    /** {@code notices.wait-for: 0s} on one server: it tells nobody later, but takes nothing from the others. */
    @Test
    void aServerThatTellsNothingLaterLeavesItToTheOthers() {
        SettingsService never = mock(SettingsService.class);
        when(never.get(NoticesSettings.WAIT_FOR)).thenReturn(Duration.ZERO);
        NoticeService hub = server(never, new ImmediateScheduler());
        warnings.inForce.put(1L, "spam");
        hub.happened("warning", 1, mia, now);
        Player player = joinsAndPlays(hub);
        hub.left(player);
        assertEquals(List.of(), read);

        joinsAndPlays(survival);
        assertEquals(1, read.size());
    }

    /** Bukkit refuses the task that would show it: marked as seen, it would be lost. */
    @Test
    void whatCannotBeShownBecauseTheServerStopsIsToldTheNextTime() {
        TaskScheduler stopping = mock(TaskScheduler.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).doThrow(new IllegalPluginAccessException("Plugin attempted to register task while disabled")).when(stopping).runOnMainThread(any());
        warned(1, "spam", now);
        joinsAndPlays(server(settings, stopping));
        assertEquals(List.of(), read);
        verify(stopping, times(2)).runOnMainThread(any());
        assertFalse(receipt(1).seen());

        joinsAndPlays(survival);
        assertEquals(1, read.size());
    }

    /** The task was taken, but the server stops before its next tick. */
    @Test
    void whatIsOnItsWayWhenTheServerStopsIsToldTheNextTime() {
        List<Runnable> nextTick = new ArrayList<>();
        TaskScheduler stopping = mock(TaskScheduler.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).doAnswer(call -> nextTick.add(call.getArgument(0))).when(stopping).runOnMainThread(any());
        NoticeService last = server(settings, stopping);
        warned(1, "spam", now);
        joinsAndPlays(last);
        assertTrue(receipt(1).seen(), "marked before it is shown");

        last.stop();
        assertFalse(receipt(1).seen());
        nextTick.forEach(Runnable::run);
        assertEquals(List.of(), read, "somebody else may show it by now");

        joinsAndPlays(survival);
        assertEquals(1, read.size());
        last.stop();
        assertTrue(receipt(1).seen(), "nothing is taken back twice");
    }

    @Test
    void whatIsMarkedWhileTheServerStopsIsToldTheNextTime() {
        TaskScheduler stopping = mock(TaskScheduler.class);
        NoticeService last = server(settings, stopping);
        doAnswer(call -> {
            last.stop();
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(stopping).runOnMainThread(any());
        warned(1, "spam", now);
        joinsAndPlays(last);

        assertEquals(List.of(), read);
        assertFalse(receipt(1).seen());
    }

    @Test
    void whoIsGoneAgainBeforeItIsShownIsToldTheNextTime() {
        warned(1, "spam", now);
        Player player = joins(lobby, Locale.US);
        now = now.plus(A_MOMENT);
        // Here when the lines are read, gone when they are marked as seen.
        bukkit.when(() -> Bukkit.getPlayer(mia)).thenReturn(player, (Player) null);
        lobby.plays(player);
        assertEquals(List.of(), read);
        assertFalse(receipt(1).seen());

        joinsAndPlays(survival);
        assertEquals(1, read.size());
    }

    @Test
    void whatIsTooOldIsNotToldAnyMore() {
        warned(1, "spam", now);
        now = now.plus(Duration.ofDays(91));
        joinsAndPlays(lobby);
        assertEquals(List.of(), read);

        when(settings.get(NoticesSettings.WAIT_FOR)).thenReturn(Duration.ZERO);
        warned(2, "spam", now);
        joinsAndPlays(lobby);
        assertEquals(List.of(), read);
        assertFalse(receipt(2).seen());
    }

    @Test
    void moreThanFitIntoTheChatComesTheNextTime() {
        LongStream.rangeClosed(1, NoticeService.SHOWN_AT_ONCE + 2).forEach(number -> warned(number, "no " + number, now.plusSeconds(number)));
        now = now.plus(Duration.ofDays(1)).plusSeconds(60);

        joinsAndPlays(lobby);
        assertTrue(read.getFirst().contains("And 2 more, the next time you join."), read.getFirst());
        assertFalse(receipt(1).seen());

        joinsAndPlays(lobby);
        assertEquals("""
                While you were away:
                - warned a day ago: no 2
                - warned a day ago: no 1
                [Understood]""", read.get(1));
    }

    @Test
    void aClickOnUnderstoodIsWrittenDown() {
        warned(1, "spam", now);
        Player player = joinsAndPlays(lobby);
        now = now.plusSeconds(10);
        lobby.confirm(player, List.of(NoticeRecord.waiting("warning", 1, mia, MONDAY)));

        assertEquals(now, receipt(1).confirmedAt());
        assertEquals("Thanks, noted.", read.get(1));
    }

    /** The second login has joined by the time the first one quits. */
    @Test
    void aSecondLoginIsToldAsWell() {
        warned(1, "spam", now);
        Player first = joins(lobby, Locale.US);
        Player second = joins(lobby, Locale.US);
        lobby.left(first);
        now = now.plus(A_MOMENT);
        lobby.plays(second);
        assertEquals(1, read.size());
    }

    @Test
    void afterAYearTheLineIsGone() {
        warned(1, "spam", now);
        now = now.plus(NoticeService.KEPT);
        lobby.cleanUp();
        assertEquals(1, lobby.receipts("warning", List.of(1L)).join().size());

        now = now.plusSeconds(1);
        lobby.cleanUp();
        assertEquals(Map.of(), lobby.receipts("warning", List.of(1L)).join());
    }

    @Test
    void theAgeIsWrittenTheWayPeopleSayIt() {
        NoticeMessage message = new NoticeMessage(RealMessages.load("en_US"));
        assertEquals("just now", message.ago(Duration.ofSeconds(59)));
        assertEquals("a minute ago", message.ago(Duration.ofSeconds(60)));
        assertEquals("59 minutes ago", message.ago(Duration.ofSeconds(3599)));
        assertEquals("an hour ago", message.ago(Duration.ofHours(1)));
        assertEquals("23 hours ago", message.ago(Duration.ofHours(23)));
        assertEquals("a day ago", message.ago(Duration.ofHours(47)));
        assertEquals("1000 days ago", message.ago(Duration.ofDays(1000)));
    }
}
