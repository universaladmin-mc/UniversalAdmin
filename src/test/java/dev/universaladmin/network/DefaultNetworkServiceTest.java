package dev.universaladmin.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.network.NetworkRepository.MessageRow;
import dev.universaladmin.network.NetworkRepository.ServerRow;
import dev.universaladmin.scheduler.TaskScheduler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/** The timers of network mode, run by hand against a repository that answers at once. */
class DefaultNetworkServiceTest {

    private static final long REFRESH_DELAY = 20L;
    private static final long POLL_DELAY = 40L;

    private final Plugin plugin = mock(Plugin.class, RETURNS_DEEP_STUBS);
    private final NetworkRepository repository = mock(NetworkRepository.class);
    private final TaskScheduler scheduler = mock(TaskScheduler.class);
    /** The repeating tasks by their first delay - each one has its own. */
    private final Map<Long, Runnable> timers = new LinkedHashMap<>();
    @TempDir
    private Path dataFolder;
    private DefaultNetworkService network;

    @BeforeEach
    void setUp() {
        when(plugin.getServer().getScheduler().runTaskTimer(eq(plugin), any(Runnable.class), anyLong(), anyLong()))
                .thenAnswer(call -> {
                    timers.put(call.getArgument(2), call.getArgument(1));
                    return mock(BukkitTask.class);
                });
        org.mockito.Mockito.doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(scheduler).runOnMainThread(any());
        when(repository.clockOffset()).thenReturn(CompletableFuture.completedFuture(Duration.ZERO));
        when(repository.servers()).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(repository.players()).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(repository.latestMessageId()).thenReturn(CompletableFuture.completedFuture(0L));
        when(repository.publish(any(), any(), any(), any(), any())).thenReturn(CompletableFuture.completedFuture(null));
        when(repository.messagesSince(anyLong(), any(), anyInt())).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(scheduler.runAsync(any())).thenAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return CompletableFuture.completedFuture(null);
        });
        network = service("lobby");
    }

    private DefaultNetworkService service(String configuredName) {
        return new DefaultNetworkService(plugin, repository, scheduler, Logger.getLogger("test"), "2.0.0", true, configuredName,
                Duration.ofSeconds(1), () -> true, player -> false);
    }

    /** This server's clock is ten minutes ahead of the database server's; everybody else's is right. */
    @Test
    void aWrongClockDoesNotMakeTheOtherServersLookOffline() {
        Duration offset = Duration.ofMinutes(-10);
        when(repository.clockOffset()).thenReturn(CompletableFuture.completedFuture(offset));
        Instant beat = Instant.now().plus(offset).minusSeconds(3);
        when(repository.servers()).thenReturn(CompletableFuture.completedFuture(
                List.of(new ServerRow("survival", 4, 20, 20.0, "2.0.0", beat, beat))));

        network.start();
        timers.get(REFRESH_DELAY).run();

        NetworkServer survival = network.servers().getFirst();
        assertTrue(survival.online());
        assertTrue(Duration.between(survival.lastSeen(), Instant.now()).abs().toSeconds() < 30, "shown in this server's time");

        network.publish("topic", Map.of());
        ArgumentCaptor<Instant> createdAt = ArgumentCaptor.forClass(Instant.class);
        verify(repository).publish(eq("lobby"), isNull(), eq("topic"), any(), createdAt.capture());
        assertTrue(createdAt.getValue().isBefore(Instant.now().minusSeconds(500)), "the others delete old messages by the same clock");
    }

    @Test
    void messagesFromBeforeTheRestartAreNotDeliveredAgain() {
        List<String> received = new ArrayList<>();
        when(repository.latestMessageId()).thenReturn(CompletableFuture.completedFuture(7L));
        when(repository.messagesSince(anyLong(), any(), anyInt())).thenReturn(CompletableFuture.completedFuture(List.of(
                new MessageRow(7, Instant.now().minusSeconds(200), "survival", null, "kick", "{\"id\":\"old\"}"),
                new MessageRow(8, Instant.now(), "survival", null, "kick", "{\"id\":\"new\"}"))));
        network.subscribe("kick", message -> received.add(message.get("id", "")));

        network.start();
        timers.get(POLL_DELAY).run();
        timers.get(POLL_DELAY).run();

        assertEquals(List.of("new"), received);
    }

    @Test
    void aDatabaseThatIsAwayAtTheStartIsAskedAgain() {
        List<String> received = new ArrayList<>();
        when(repository.latestMessageId())
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("connection refused")))
                .thenReturn(CompletableFuture.completedFuture(7L));
        when(repository.messagesSince(anyLong(), any(), anyInt())).thenReturn(CompletableFuture.completedFuture(List.of(
                new MessageRow(7, Instant.now().minusSeconds(200), "survival", null, "kick", "{\"id\":\"old\"}"))));
        network.subscribe("kick", message -> received.add(message.get("id", "")));

        network.start();
        timers.get(POLL_DELAY).run();
        timers.get(POLL_DELAY).run();

        assertFalse(received.contains("old"));
    }

    // --- The name -------------------------------------------------------------------

    /** The restart of the night happens before anybody joins - what this server stored has to be found under its name. */
    @Test
    void theNameTheProxyToldIsKnownAgainAfterARestart() {
        when(plugin.getServer().getPort()).thenReturn(25566);
        DefaultNetworkService first = service("");
        assertEquals("server-25566", first.serverName());
        assertFalse(first.serverNameKnown());

        first.adoptProxyName("Lobby 1 \u00e4");
        assertEquals("Lobby 1 \u00e4", first.serverName());
        assertTrue(first.serverNameKnown());

        DefaultNetworkService restarted = service("");
        assertEquals("Lobby 1 \u00e4", restarted.serverName());
        assertTrue(restarted.serverNameKnown());
    }

    @Test
    void aCopyOfTheServerFolderDoesNotTakeTheName() {
        when(plugin.getServer().getPort()).thenReturn(25566);
        service("").adoptProxyName("lobby");

        when(plugin.getServer().getPort()).thenReturn(25567);
        DefaultNetworkService copy = service("");
        assertEquals("server-25567", copy.serverName());
        assertFalse(copy.serverNameKnown());
        copy.adoptProxyName("survival");

        assertEquals("survival", service("").serverName());
    }

    @Test
    void aServerRenamedInTheProxyTakesTheNewName() {
        service("").adoptProxyName("lobby");
        DefaultNetworkService restarted = service("");

        restarted.adoptProxyName("hub");

        assertEquals("hub", restarted.serverName());
        verify(repository).removeServer("lobby");
        assertEquals("hub", service("").serverName());
        assertEquals("chosen", service("chosen").serverName(), "what the owner wrote wins");
    }

    @Test
    void anUnreadableNameFileIsLikeNone() throws IOException {
        Files.write(dataFolder.resolve(RememberedServerName.FILE), new byte[] {'n', 'a', 'm', 'e', '=', (byte) 0xff, '\\', 'u', '1'});

        assertFalse(service("").serverNameKnown());
    }
}
