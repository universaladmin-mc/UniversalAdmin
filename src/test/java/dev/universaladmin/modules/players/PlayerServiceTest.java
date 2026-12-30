package dev.universaladmin.modules.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Exercises {@link PlayerService} against an in-memory {@link PlayerProfileRepository}
 * fake instead of a real database or a running Paper server - this is the
 * pattern every module's business logic should be testable with. See
 * docs/development/testing.md. Of {@link PlayerService#snapshot} only
 * the database fallback is covered - the rest reads live Bukkit state.
 */
class PlayerServiceTest {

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

    private final Map<UUID, PlayerProfile> store = new ConcurrentHashMap<>();
    private final PlayerSessionTracker sessions = new PlayerSessionTracker();
    private final NetworkService network = mock(NetworkService.class);
    private final PlayerService service = new PlayerService(new InMemoryPlayerProfileRepository(store), IMMEDIATE, sessions, network);

    @Test
    void createsAProfileOnFirstSeen() {
        UUID playerId = UUID.randomUUID();

        PlayerProfile profile = service.getOrCreateProfile(playerId, "Notch").join();

        assertEquals(playerId, profile.id());
        assertEquals("Notch", profile.lastKnownName());
        assertEquals(profile.firstJoin(), profile.lastSeen());
    }

    @Test
    void updatesNameAndLastSeenOnReturningPlayer() {
        UUID playerId = UUID.randomUUID();
        PlayerProfile first = service.getOrCreateProfile(playerId, "OldName").join();

        PlayerProfile second = service.getOrCreateProfile(playerId, "NewName").join();

        assertEquals(first.firstJoin(), second.firstJoin());
        assertEquals("NewName", second.lastKnownName());
        assertTrue(!second.lastSeen().isBefore(first.lastSeen()));
    }

    @Test
    void searchDelegatesToTheRepository() {
        service.getOrCreateProfile(UUID.randomUUID(), "Alice").join();
        service.getOrCreateProfile(UUID.randomUUID(), "Bob").join();

        List<PlayerProfile> results =
                service.search(new PlayerSearchQuery("ali", PlayerSort.NAME_ASC, 10)).join();

        assertEquals(1, results.size());
        assertEquals("Alice", results.get(0).lastKnownName());
    }

    @Test
    void somebodyVanishedIsOfflineToStaffWhoMayNotSeeThem() {
        UUID playerId = UUID.randomUUID();
        Instant joined = Instant.parse("2026-05-01T12:00:00Z");
        store.put(playerId, new PlayerProfile(playerId, "Notch", joined, joined));
        Player vanished = mock(Player.class);
        Player viewer = mock(Player.class);
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(playerId)).thenReturn(vanished);

            PlayerSnapshot snapshot = service.snapshot(new PlayerRef(playerId, "Notch"), viewer).join().orElseThrow();

            assertFalse(snapshot.online());
            assertEquals(joined, snapshot.lastSeen());
        }
    }

    /** "Last seen a moment ago" would tell that they are here under another name. */
    @Test
    void askedForByTheRealNameANickedPlayerWasLastSeenBeforeTheyCame() {
        Instant first = Instant.parse("2026-05-01T12:00:00Z");
        Instant before = Instant.parse("2026-12-01T12:00:00Z");
        Instant now = Instant.parse("2026-12-29T12:00:00Z");
        UUID steve = UUID.randomUUID();
        try (NickedPlayer server = new NickedPlayer()) {
            sessions.recordBefore(server.id, new PlayerSessionTracker.Before(now, Duration.ofHours(3)));
            PlayerProfile nicked = new PlayerProfile(server.id, NickedPlayer.REAL, first, now, before);
            PlayerProfile left = new PlayerProfile(steve, "Steve", first, before.plusSeconds(60));
            store.put(server.id, nicked);

            PlayerSnapshot snapshot = service.snapshot(server.byRealName(), server.aide).join().orElseThrow();
            assertFalse(snapshot.online());
            assertEquals(NickedPlayer.REAL, snapshot.name());
            assertEquals(before, snapshot.lastSeen());
            assertEquals(Duration.ofHours(3), snapshot.totalPlaytime());

            assertSeenBefore(server, List.of(nicked, left), before);
            assertEquals(List.of(nicked, left), service.readableBy(server.lead, List.of(nicked, left), PlayerSort.LAST_SEEN_DESC));
        }
    }

    private void assertSeenBefore(NickedPlayer server, List<PlayerProfile> profiles, Instant before) {
        List<PlayerProfile> readable = service.readableBy(server.aide, profiles, PlayerSort.LAST_SEEN_DESC);
        assertEquals(List.of("Steve", NickedPlayer.REAL), readable.stream().map(PlayerProfile::lastKnownName).toList());
        assertEquals(before, readable.get(1).lastSeen());
    }

    /** The lobby said "just now" of somebody who is nicked on survival. */
    @Test
    void thatHoldsForTheOtherServersOfTheNetwork() {
        Instant first = Instant.parse("2026-05-01T12:00:00Z");
        Instant before = Instant.parse("2026-12-01T12:00:00Z");
        Instant now = Instant.parse("2026-12-29T12:00:00Z");
        try (NickedPlayer server = new NickedPlayer()) {
            server.bukkit.when(() -> Bukkit.getPlayer(server.id)).thenReturn(null);
            OfflinePlayer neverHere = mock(OfflinePlayer.class);
            server.bukkit.when(() -> Bukkit.getOfflinePlayer(server.id)).thenReturn(neverHere);
            when(network.enabled()).thenReturn(true);
            when(network.player(server.id)).thenReturn(Optional.of(new NetworkPlayer(server.id, NickedPlayer.NICK, "survival", now)));
            PlayerProfile nicked = new PlayerProfile(server.id, NickedPlayer.REAL, first, now, before);
            PlayerProfile left = new PlayerProfile(UUID.randomUUID(), "Steve", first, before.plusSeconds(60));
            store.put(server.id, nicked);

            assertSeenBefore(server, List.of(nicked, left), before);
            assertEquals(before, service.snapshot(server.byRealName(), server.aide).join().orElseThrow().lastSeen());
            assertEquals(now, service.snapshot(server.byRealName(), server.lead).join().orElseThrow().lastSeen());
            assertEquals(List.of(nicked, left), service.readableBy(server.lead, List.of(nicked, left), PlayerSort.LAST_SEEN_DESC));
        }
    }

    /** The same first join on the page of the nick and on that of the account says whose nick it is. */
    @Test
    void whatBelongsToTheAccountIsNotSaidOfANick() {
        Instant first = Instant.parse("2026-05-01T12:00:00Z");
        Instant now = Instant.parse("2026-12-29T12:00:00Z");
        try (NickedPlayer server = new NickedPlayer()) {
            store.put(server.id, new PlayerProfile(server.id, NickedPlayer.REAL, first, now));
            server.left();
            OfflinePlayer saved = mock(OfflinePlayer.class);
            when(saved.hasPlayedBefore()).thenReturn(true);
            when(saved.getFirstPlayed()).thenReturn(first.toEpochMilli());
            when(saved.getLastSeen()).thenReturn(now.toEpochMilli());
            server.bukkit.when(() -> Bukkit.getOfflinePlayer(server.id)).thenReturn(saved);

            PlayerSnapshot nick = service.snapshot(server.byNick(), server.aide).join().orElseThrow();
            assertEquals(NickedPlayer.NICK, nick.name());
            assertNull(nick.firstJoin());
            assertNull(nick.lastSeen());
            assertNull(nick.totalPlaytime());

            PlayerSnapshot account = service.snapshot(server.byNick(), server.lead).join().orElseThrow();
            assertEquals(NickedPlayer.REAL, account.name());
            assertEquals(first, account.firstJoin());
            assertEquals(now, account.lastSeen());
        }
    }

    /** Before 2.6 a player who died under a nick and left was saved with it. */
    @Test
    void theNameOnRecordCountsNotTheOneTheServerSaved() {
        UUID playerId = UUID.randomUUID();
        Instant joined = Instant.parse("2026-05-01T12:00:00Z");
        store.put(playerId, new PlayerProfile(playerId, "Juniper_V", joined, joined));
        OfflinePlayer saved = mock(OfflinePlayer.class);
        when(saved.hasPlayedBefore()).thenReturn(true);
        when(saved.getName()).thenReturn("Thistle");
        when(saved.getFirstPlayed()).thenReturn(joined.toEpochMilli());
        when(saved.getLastSeen()).thenReturn(joined.toEpochMilli());
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getOfflinePlayer(any(UUID.class))).thenReturn(saved);

            assertEquals("Juniper_V", service.snapshot(new PlayerRef(playerId, "Juniper_V"), null).join().orElseThrow().name());
        }
    }

    /** The list and the profile named two different days for somebody who came from another server of the network. */
    @Test
    void theEarlierFirstJoinCounts() {
        UUID regular = UUID.randomUUID();
        UUID newcomer = UUID.randomUUID();
        Instant here = Instant.parse("2026-12-29T03:00:00Z");
        Instant elsewhere = Instant.parse("2026-06-14T12:00:00Z");
        store.put(regular, new PlayerProfile(regular, "Notch", elsewhere, here));
        OfflinePlayer known = mock(OfflinePlayer.class);
        when(known.hasPlayedBefore()).thenReturn(true);
        when(known.getFirstPlayed()).thenReturn(here.toEpochMilli());
        when(known.getLastSeen()).thenReturn(here.toEpochMilli());
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getOfflinePlayer(any(UUID.class))).thenReturn(known);

            assertEquals(elsewhere, service.snapshot(new PlayerRef(regular, "Notch"), null).join().orElseThrow().firstJoin());
            assertEquals(here, service.snapshot(new PlayerRef(newcomer, "Steve"), null).join().orElseThrow().firstJoin());
        }
    }

    @Test
    void aPlayerOnlyTheDatabaseKnowsHasAProfileToo() {
        // Joined another server of the network, or came from an import -
        // this server's own player files know nothing about them.
        UUID playerId = UUID.randomUUID();
        Instant seen = Instant.parse("2026-05-01T12:00:00Z");
        store.put(playerId, new PlayerProfile(playerId, "Notch", seen, seen));
        OfflinePlayer unknownHere = mock(OfflinePlayer.class);
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getOfflinePlayer(any(UUID.class))).thenReturn(unknownHere);

            PlayerSnapshot snapshot = service.snapshot(new PlayerRef(playerId, "Notch"), null).join().orElseThrow();

            assertEquals("Notch", snapshot.name());
            assertEquals(seen, snapshot.lastSeen());
            assertTrue(!snapshot.online());
            assertTrue(service.snapshot(new PlayerRef(UUID.randomUUID(), "Nobody"), null).join().isEmpty());
        }
    }

    private record InMemoryPlayerProfileRepository(Map<UUID, PlayerProfile> store)
            implements PlayerProfileRepository {

        @Override
        public CompletableFuture<Optional<PlayerProfile>> findById(UUID id) {
            return CompletableFuture.completedFuture(Optional.ofNullable(store.get(id)));
        }

        @Override
        public CompletableFuture<List<PlayerProfile>> findAll() {
            return CompletableFuture.completedFuture(new ArrayList<>(store.values()));
        }

        @Override
        public CompletableFuture<PlayerProfile> save(PlayerProfile entity) {
            store.put(entity.id(), entity);
            return CompletableFuture.completedFuture(entity);
        }

        @Override
        public CompletableFuture<Optional<PlayerProfile>> findByName(String name) {
            return CompletableFuture.completedFuture(store.values().stream()
                    .filter(profile -> profile.lastKnownName().equalsIgnoreCase(name))
                    .max(Comparator.comparing(PlayerProfile::lastSeen)));
        }

        @Override
        public CompletableFuture<Void> deleteById(UUID id) {
            store.remove(id);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Integer> insertIfAbsent(Collection<PlayerProfile> profiles) {
            int added = 0;
            for (PlayerProfile profile : profiles) {
                if (store.putIfAbsent(profile.id(), profile) == null) {
                    added++;
                }
            }
            return CompletableFuture.completedFuture(added);
        }

        @Override
        public CompletableFuture<List<PlayerProfile>> search(PlayerSearchQuery query) {
            Comparator<PlayerProfile> comparator = switch (query.sort()) {
                case NAME_ASC -> Comparator.comparing(PlayerProfile::lastKnownName, String.CASE_INSENSITIVE_ORDER);
                case NAME_DESC -> Comparator.comparing(PlayerProfile::lastKnownName, String.CASE_INSENSITIVE_ORDER).reversed();
                case LAST_SEEN_DESC -> Comparator.comparing(PlayerProfile::lastSeen).reversed();
                case LAST_SEEN_ASC -> Comparator.comparing(PlayerProfile::lastSeen);
                case FIRST_JOIN_DESC -> Comparator.comparing(PlayerProfile::firstJoin).reversed();
            };
            List<PlayerProfile> results = store.values().stream()
                    .filter(p -> query.nameContains() == null || query.nameContains().isBlank()
                            || p.lastKnownName().toLowerCase(Locale.ROOT).contains(query.nameContains().toLowerCase(Locale.ROOT)))
                    .sorted(comparator)
                    .limit(query.limit())
                    .toList();
            return CompletableFuture.completedFuture(results);
        }
    }
}
