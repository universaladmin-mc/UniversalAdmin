package dev.universaladmin.modules.whitelist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Actor;
import dev.universaladmin.scheduler.TaskScheduler;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** The native whitelist and our own entries side by side - for players the server has never seen. */
class DefaultWhitelistServiceTest {

    private static final TaskScheduler IMMEDIATE = new TaskScheduler() {
        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.completedFuture(task.get());
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    };

    private final UUID id = UUID.randomUUID();
    private final OfflinePlayer player = mock(OfflinePlayer.class);
    private final WhitelistEntryRepository repository = mock(WhitelistEntryRepository.class);
    private final DefaultWhitelistService service = new DefaultWhitelistService(repository, IMMEDIATE);
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(id);
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getOfflinePlayer(id)).thenReturn(player);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    /** Listed as a UUID before, so /admin whitelist remove Steve found nobody. */
    @Test
    void whoNeverJoinedIsListedByName() {
        bukkit.when(Bukkit::getWhitelistedPlayers).thenReturn(Set.of(player));
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of(new WhitelistEntry(
                id, "Steve", WhitelistSource.UNIVERSAL_ADMIN, null, "Admin", Instant.now(), null, null, null))));

        assertEquals("Steve", service.listMembers().join().getFirst().playerName());
    }

    /** The server writes down the name they have at that moment. */
    @Test
    void whoWasAddedUnderANickIsListedByTheRealName() {
        bukkit.when(Bukkit::getWhitelistedPlayers).thenReturn(Set.of(player));
        when(player.getName()).thenReturn("Thistle");
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of(new WhitelistEntry(
                id, "Juniper_V", WhitelistSource.UNIVERSAL_ADMIN, null, "Admin", Instant.now(), null, null, null))));

        assertEquals("Juniper_V", service.listMembers().join().getFirst().playerName());
    }

    /** By id the server knows no name for them, and whitelist.json gets an empty one. */
    @Test
    void inOfflineModeWhoNeverJoinedIsAddedWithTheirName() {
        UUID offlineId = UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes(StandardCharsets.UTF_8));
        OfflinePlayer byName = mock(OfflinePlayer.class);
        bukkit.when(() -> Bukkit.getOfflinePlayer(offlineId)).thenReturn(player);
        bukkit.when(() -> Bukkit.getOfflinePlayer("Steve")).thenReturn(byName);
        when(repository.save(any())).thenAnswer(call -> CompletableFuture.completedFuture(call.getArgument(0)));

        service.add(offlineId, "Steve", Actor.console(), null, null, null).join();

        verify(byName).setWhitelisted(true);
    }

    /** A temporary access whose end was never stored would have no end. */
    @Test
    void anEntryThatCouldNotBeStoredLeavesNobodyWhitelisted() {
        when(repository.save(any())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("database is away")));

        assertThrows(CompletionException.class,
                () -> service.add(id, "Steve", Actor.console(), null, null, Instant.now().plusSeconds(60)).join());

        InOrder order = inOrder(player);
        order.verify(player).setWhitelisted(true);
        order.verify(player).setWhitelisted(false);
    }

    @Test
    void whoWasWhitelistedBeforeStaysSo() {
        when(player.isWhitelisted()).thenReturn(true);
        when(repository.save(any())).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("database is away")));

        assertThrows(CompletionException.class, () -> service.add(id, "Steve", Actor.console(), null, null, null).join());

        verify(player, never()).setWhitelisted(false);
    }
}
