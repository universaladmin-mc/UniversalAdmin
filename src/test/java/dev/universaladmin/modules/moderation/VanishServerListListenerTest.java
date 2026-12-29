package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import com.destroystokyo.paper.event.server.PaperServerListPingEvent.ListedPlayerInfo;
import com.google.common.collect.Lists;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;

class VanishServerListListenerTest {

    private static final UUID NO_ID = new UUID(0, 0);

    private final Server server = mock(Server.class);
    private final VanishRuntimeState vanish = new VanishRuntimeState();
    private final AtomicLong clock = new AtomicLong(-1);
    private final VanishServerListListener listener = new VanishServerListListener(server, vanish, clock::get);

    private final Player admin = player("Admin", true);
    private final Player guest = player("Guest", true);
    private final Player shy = player("Shy", false);

    @Test
    void vanishedPlayersAreNeitherCountedNorNamed() {
        online(admin, guest);
        vanish.setVanished(admin.getUniqueId(), true);

        Answer answer = ping(2, entry(admin), entry(guest));

        assertEquals(1, answer.count);
        assertEquals(List.of("Guest"), answer.names());

        vanish.setVanished(admin.getUniqueId(), false);
        Answer visible = ping(2, entry(admin), entry(guest));
        assertEquals(2, visible.count);
        assertEquals(List.of("Admin", "Guest"), visible.names());
    }

    @Test
    void nobodyIsTakenOffTwice() {
        online(admin, guest, shy);
        vanish.setVanished(admin.getUniqueId(), true);

        // Another plugin has left the vanished player out already.
        assertEquals(2, ping(2).count);
        assertEquals(0, ping(0).count);
    }

    @Test
    void aNumberAndLinesOfAnotherPluginStay() {
        online(admin, guest);
        vanish.setVanished(admin.getUniqueId(), true);

        Answer answer = ping(250, info("discord.example.net", NO_ID), info("Survival: 80", UUID.randomUUID()), entry(admin), entry(guest));

        assertEquals(250, answer.count);
        assertEquals(List.of("discord.example.net", "Survival: 80", "Guest"), answer.names());
    }

    @Test
    void aServerThatHidesItsPlayersGoesOnDoingSo() {
        online(admin, guest);
        vanish.setVanished(admin.getUniqueId(), true);
        PaperServerListPingEvent event = mock(PaperServerListPingEvent.class);
        when(event.shouldHidePlayers()).thenReturn(true);
        when(event.getNumPlayers()).thenReturn(-1);

        listener.onPing(event);

        verify(event, never()).setNumPlayers(anyInt());
    }

    @Test
    void whoIsNotListedByNameIsNotGivenAwayByTheEntryInstead() {
        Player hiddenAndShy = player("ShyAdmin", false);
        online(hiddenAndShy, shy, guest);
        vanish.setVanished(hiddenAndShy.getUniqueId(), true);

        Answer answer = ping(3, info("Anonymous Player", NO_ID), info("Anonymous Player", NO_ID), entry(guest));

        assertEquals(List.of("Anonymous Player", "Guest"), answer.names());
    }

    @Test
    void whoLeavesWhileVanishedIsNotNamedInTheSecondsAfter() {
        online(guest);
        vanish.setVanished(admin.getUniqueId(), true);
        listener.onQuit(quit(admin));
        vanish.setVanished(admin.getUniqueId(), false);

        clock.addAndGet(Duration.ofSeconds(5).toNanos());
        assertEquals(List.of("Guest"), ping(1, entry(admin), entry(guest)).names());

        // Back, and not vanished any more.
        PlayerJoinEvent join = mock(PlayerJoinEvent.class);
        when(join.getPlayer()).thenReturn(admin);
        listener.onJoin(join);
        online(admin, guest);
        Answer answer = ping(2, entry(admin), entry(guest));
        assertEquals(2, answer.count);
        assertEquals(List.of("Admin", "Guest"), answer.names());
    }

    /** An empty server is paused ("pause-when-empty-seconds") and does not draw up its names again. */
    @Test
    void whoLeavesLastWhileVanishedIsNotNamedForAsLongAsTheServerIsPaused() {
        online();
        vanish.setVanished(admin.getUniqueId(), true);
        listener.onQuit(quit(admin));
        vanish.setVanished(admin.getUniqueId(), false);

        for (int minute = 0; minute < 10; minute++) {
            clock.addAndGet(Duration.ofMinutes(1).toNanos());
            assertEquals(List.of(), ping(0, entry(admin)).names(), "after " + minute + " minutes");
        }

        // Drawn up again without them. From then on they are somebody like everybody else.
        ping(0);
        assertEquals(List.of("Admin"), ping(1, entry(admin)).names());
    }

    @Test
    void theNameOfAnotherPlayerTakesTheFreePlace() {
        Player second = player("Second", true);
        Player third = player("Third", true);
        online(admin, guest, shy, second, third);
        vanish.setVanished(admin.getUniqueId(), true);

        // The server names three of five.
        Answer answer = ping(5, entry(second), entry(admin), entry(guest));
        assertEquals(4, answer.count);
        assertEquals(List.of("Second", "Guest", "Third"), answer.names());

        // Nobody visible is left who wants to be named.
        assertEquals(List.of("Second", "Guest", "Third", "Anonymous Player"),
                ping(5, entry(second), entry(admin), entry(guest), entry(third)).names());
        assertEquals(List.of("Second", "Guest", "Third", "Anonymous Player"),
                ping(5, entry(second), entry(admin), entry(guest), entry(third), info("Anonymous Player", NO_ID)).names());
    }

    @Test
    void namesAreOnlyAddedForTheOnesTakenAway() {
        online(admin, guest);
        vanish.setVanished(admin.getUniqueId(), true);

        assertEquals(List.of(), ping(2).names());
        assertEquals(List.of("discord.example.net"), ping(2, info("discord.example.net", NO_ID)).names());
    }

    /** The question comes in on another thread than the one players leave on. */
    @Test
    void somebodyMayLeaveInTheMiddleOfAnAnswer() {
        List<Player> players = new CopyOnWriteArrayList<>(List.of(admin, guest, shy));
        // As the server hands them out: a view of its own list.
        doReturn(Collections.unmodifiableList(Lists.transform(players, player -> player))).when(server).getOnlinePlayers();
        UUID id = admin.getUniqueId();
        when(admin.getUniqueId()).thenAnswer(call -> {
            players.remove(shy);
            return id;
        });

        assertEquals(List.of("Guest"), ping(3, entry(guest)).names());
    }

    /** The server counts as soon as the question comes in, on another thread than the one players leave on. */
    @Test
    void whoLeavesWhileAnAnswerIsUnderWayDoesNotGiveTheVanishedAway() {
        online(admin, guest, shy);
        vanish.setVanished(admin.getUniqueId(), true);
        listener.onQuit(quit(shy));
        online(admin, guest);
        assertEquals(1, ping(3).count);

        listener.onQuit(quit(admin));
        vanish.setVanished(admin.getUniqueId(), false);
        online(guest);
        assertEquals(1, ping(3).count);
        assertEquals(1, ping(2).count);

        // Such an answer is long out by now: a number of another plugin's own.
        clock.addAndGet(Duration.ofSeconds(2).toNanos());
        assertEquals(2, ping(2).count);
    }

    @Test
    void whoLeavesVisiblyStaysAsMinecraftHasIt() {
        online(guest);
        listener.onQuit(quit(admin));

        assertEquals(List.of("Admin", "Guest"), ping(1, entry(admin), entry(guest)).names());
    }

    @Test
    void itComesBeforeOtherPluginsAndBeforeVanishIsForgotten() throws NoSuchMethodException {
        for (var method : List.of(VanishServerListListener.class.getMethod("onPing", PaperServerListPingEvent.class),
                VanishServerListListener.class.getMethod("onQuit", PlayerQuitEvent.class))) {
            assertEquals(EventPriority.LOWEST, method.getAnnotation(EventHandler.class).priority());
        }
    }

    private Answer ping(int count, ListedPlayerInfo... entries) {
        PaperServerListPingEvent event = mock(PaperServerListPingEvent.class);
        Answer answer = new Answer(new ArrayList<>(Arrays.asList(entries)));
        when(event.getNumPlayers()).thenReturn(count);
        when(event.getListedPlayers()).thenReturn(answer.entries);
        doAnswer(call -> answer.count = call.getArgument(0)).when(event).setNumPlayers(anyInt());
        listener.onPing(event);
        return answer;
    }

    private void online(Player... players) {
        doReturn(List.of(players)).when(server).getOnlinePlayers();
    }

    private static PlayerQuitEvent quit(Player player) {
        PlayerQuitEvent event = mock(PlayerQuitEvent.class);
        when(event.getPlayer()).thenReturn(player);
        return event;
    }

    private static Player player(String name, boolean listed) {
        Player player = mock(Player.class);
        when(player.getName()).thenReturn(name);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isAllowingServerListings()).thenReturn(listed);
        return player;
    }

    private static ListedPlayerInfo entry(Player player) {
        return info(player.getName(), player.getUniqueId());
    }

    private static ListedPlayerInfo info(String name, UUID id) {
        return new ListedPlayerInfo(name, id);
    }

    private static final class Answer {
        private final List<ListedPlayerInfo> entries;
        private int count = -1;

        private Answer(List<ListedPlayerInfo> entries) {
            this.entries = entries;
        }

        private List<String> names() {
            return entries.stream().map(ListedPlayerInfo::name).toList();
        }
    }
}
