package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.modules.ranks.action.RankActions;
import dev.universaladmin.modules.ranks.jdbc.JdbcStaffRepository;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.StorageException;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Who is what while they are offline, across restarts and servers - against a real SQLite database. */
class StaffDirectoryTest {

    private static final Instant MONDAY = Instant.parse("2026-12-28T12:00:00Z");
    private static final Instant TUESDAY = Instant.parse("2026-12-29T12:00:00Z");

    @TempDir
    Path dir;

    private final UUID mia = UUID.randomUUID();
    private final Clock clock = mock(Clock.class);
    private final List<String> warnings = new ArrayList<>();
    private final Logger logger = Logger.getAnonymousLogger();
    private DataSource dataSource;
    private StaffRepository repository;

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("ranks.db"), dir);
        MigrationRunner runner = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        runner.register(new RanksMigration());
        runner.runPending();
        repository = new JdbcStaffRepository(dataSource, FakeServer.DIRECT, logger);
        logger.setFilter(record -> {
            warnings.add(record.getMessage());
            return false;
        });
        when(clock.instant()).thenReturn(MONDAY);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
    }

    @AfterEach
    void tearDown() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private StaffDirectory start(FakeServer server) {
        StaffDirectory staff = new StaffDirectory(repository, server, server.network, clock, Logger.getAnonymousLogger());
        staff.load();
        return staff;
    }

    @Test
    void aRankSurvivesTheQuitAndTheRestart() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        server.online.put(mia, Standing.MODERATOR);
        staff.saw(mia, "Mia", Standing.MODERATOR, true);
        server.online.clear();
        assertEquals(Standing.MODERATOR, staff.standing(mia));

        assertEquals(Standing.MODERATOR, start(new FakeServer(null)).standing(mia));
    }

    @Test
    void aHigherRankCountsAtOnceAndALowerOneWhenTheTrackerHasSeenItTwice() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        StaffTracker tracker = new StaffTracker(staff, server, server.network);
        staff.saw(mia, "Mia", Standing.MODERATOR, true);

        server.online.put(mia, Standing.ADMIN);
        assertEquals(Standing.ADMIN, staff.standing(mia));
        server.online.put(mia, Standing.HELPER);
        assertEquals(Standing.MODERATOR, staff.standing(mia));
        // What she may do herself is never more than she may right now.
        assertEquals(Standing.HELPER, staff.standingHere(mia));

        tracker.look(mia, "Mia", false);
        tracker.look(mia, "Mia", false);
        assertEquals(Standing.HELPER, staff.standing(mia));
    }

    /** The permissions come late, being an operator does not: the rank must not be overwritten in between. */
    @Test
    void anOperatorWhosePermissionsComeLateKeepsTheRank() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        StaffTracker tracker = new StaffTracker(staff, server, server.network);
        staff.saw(mia, "Mia", Standing.ADMIN, true);

        server.operators.put(mia, "Mia");
        server.online.put(mia, Standing.OPERATOR);
        tracker.joined(mia, "Mia");
        tracker.look(mia, "Mia", false);

        assertEquals(Standing.ADMIN, record(staff).standing());
        assertEquals(Standing.ADMIN, staff.standing(mia));
    }

    @Test
    void sinceWhenIsKeptUntilTheRankChanges() {
        StaffDirectory staff = start(new FakeServer(null));
        staff.saw(mia, "Mia", Standing.HELPER, true);
        when(clock.instant()).thenReturn(TUESDAY);

        staff.saw(mia, "Mia", Standing.HELPER, false);
        assertEquals(MONDAY, record(staff).confirmedAt());
        staff.saw(mia, "Mia", Standing.HELPER, true);
        assertEquals(MONDAY, record(staff).knownSince());
        assertEquals(TUESDAY, record(staff).confirmedAt());

        staff.saw(mia, "Mia", Standing.MODERATOR, false);
        assertEquals(TUESDAY, record(staff).knownSince());
        assertEquals(List.of(record(staff)), repository.findByPlayer(mia).join());
    }

    private StaffRecord record(StaffDirectory staff) {
        return staff.own(mia).orElseThrow();
    }

    @Test
    void whoLosesTheRankIsStruckOff() {
        StaffDirectory staff = start(new FakeServer(null));
        staff.saw(mia, "Mia", Standing.HELPER, true);
        staff.saw(mia, "Mia", Standing.NONE, true);

        assertEquals(Standing.NONE, staff.standing(mia));
        assertEquals(List.of(), repository.findAll().join());
    }

    @Test
    void operatorsComeFromTheServerAndNotFromWhatWasWrittenDown() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        server.operators.put(mia, "Mia");
        staff.sawOperators(server.operators, Set.of(), true);
        assertEquals(Standing.OPERATOR, staff.standing(mia));
        assertEquals("Mia", staff.members().get(0).name());

        server.operators.clear();
        assertEquals(Standing.NONE, staff.standing(mia));
        staff.sawOperators(server.operators, Set.of(), false);
        assertEquals(List.of(), staff.members());
    }

    /** The server knows nothing of the rank of an offline operator, so it must not overwrite it. */
    @Test
    void theRankOfAnOfflineOperatorIsKept() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        staff.saw(mia, "Mia", Standing.OWNER, true);
        server.operators.put(mia, "Mia");
        staff.sawOperators(server.operators, Set.of(), true);

        assertEquals(Standing.OWNER, staff.standing(mia));
    }

    /** Whoever makes an exception for "nobody is above them" means these - an operator with a rank is below others. */
    @Test
    void atTheTopAreOwnersAndOperatorsWithoutARank() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        for (Standing standing : Standing.values()) {
            server.online.put(mia, standing);
            assertEquals(Set.of(Standing.OWNER, Standing.OPERATOR, Standing.ALL_PERMISSIONS).contains(standing), staff.top(mia), standing.name());
        }
        server.online.clear();
        assertFalse(staff.top(mia));
        server.operators.put(mia, "Mia");
        assertTrue(staff.top(mia));
    }

    @Test
    void inANetworkTheHighestRankCounts() {
        FakeServer lobby = new FakeServer("lobby");
        StaffDirectory onLobby = start(lobby);
        StaffDirectory onSurvival = start(new FakeServer("survival"));
        onSurvival.saw(mia, "Mia", Standing.ADMIN, true);

        verify(lobby.network, never()).publish(any(), any());
        onLobby.onNetworkChange(changed("false"));
        // On the lobby she is nobody, but a ban from there would reach her on survival.
        lobby.online.put(mia, Standing.NONE);
        assertEquals(Standing.ADMIN, onLobby.standing(mia));
        // What she may do there herself is another question.
        assertEquals(Standing.NONE, onLobby.standingHere(mia));

        onSurvival.saw(mia, "Mia", Standing.NONE, true);
        onLobby.onNetworkChange(changed("false"));
        assertEquals(Standing.NONE, onLobby.standing(mia));
    }

    private NetworkMessage changed(String forgotten) {
        return new NetworkMessage(StaffDirectory.NETWORK_TOPIC, "survival",
                Map.of("player", mia.toString(), "forgotten", forgotten), MONDAY);
    }

    @Test
    void aChangeIsToldToTheOtherServersOnceItIsWritten() {
        FakeServer lobby = new FakeServer("lobby");
        doAnswer(call -> {
            assertEquals(1, repository.findByPlayer(mia).join().size());
            return null;
        }).when(lobby.network).publish(any(), any());

        StaffDirectory staff = start(lobby);
        staff.saw(mia, "Mia", Standing.HELPER, true);
        staff.saw(mia, "Mia", Standing.HELPER, true);

        verify(lobby.network).publish(eq(StaffDirectory.NETWORK_TOPIC), eq(Map.of("player", mia.toString())));
    }

    @Test
    void forgettingReachesEveryServer() {
        FakeServer lobby = new FakeServer("lobby");
        StaffDirectory onLobby = start(lobby);
        onLobby.saw(mia, "Mia", Standing.MODERATOR, true);
        StaffDirectory onSurvival = start(new FakeServer("survival"));
        onSurvival.saw(mia, "Mia", Standing.ADMIN, true);

        assertEquals(StaffDirectory.Outdated.EVERYTHING, onSurvival.outdated(mia));
        onSurvival.forget(mia, StaffDirectory.Outdated.EVERYTHING).join();
        assertEquals(Standing.NONE, onSurvival.standing(mia));
        onLobby.onNetworkChange(changed("true"));
        assertEquals(Standing.NONE, onLobby.standing(mia));
        assertEquals(List.of(), repository.findAll().join());
    }

    /** For somebody who lost the rank while offline - and not to take it away from those who have it. */
    @Test
    void onlyWhoLostTheRankIsForgotten() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        Action<PlayerRef, Void> forget = new RankActions.Forget(staff);
        PlayerRef target = new PlayerRef(mia, "Mia");
        ActionContext console = new ActionContext(Actor.console(), Source.COMMAND);
        assertEquals("ranks.forget.unknown", key(forget.execute(console, target).join()));

        server.online.put(mia, Standing.MODERATOR);
        staff.saw(mia, "Mia", Standing.MODERATOR, true);
        assertEquals("ranks.forget.current", key(forget.execute(console, target).join()));

        server.online.clear();
        assertInstanceOf(ActionResult.Success.class, forget.execute(console, target).join());
        assertEquals(Standing.NONE, staff.standing(mia));
    }

    /** She was an admin and has not been on survival since - which still says so, on every server. */
    @Test
    void whatOtherServersNotedIsForgottenAndTheRankHereStays() {
        FakeServer lobby = new FakeServer("lobby");
        StaffDirectory onSurvival = start(new FakeServer("survival"));
        onSurvival.saw(mia, "Mia", Standing.ADMIN, true);
        StaffDirectory onLobby = start(lobby);
        lobby.online.put(mia, Standing.HELPER);
        onLobby.saw(mia, "Mia", Standing.HELPER, true);
        assertEquals(Standing.ADMIN, onLobby.standing(mia));

        ActionResult<Void> done = new RankActions.Forget(onLobby)
                .execute(new ActionContext(Actor.console(), Source.COMMAND), new PlayerRef(mia, "Mia")).join();

        assertEquals("ranks.forget.done-others", assertInstanceOf(ActionResult.Success.class, done).messageKey().value());
        assertEquals(Standing.HELPER, onLobby.standing(mia));
        assertEquals(List.of("server:lobby"), repository.findAll().join().stream().map(StaffRecord::server).toList());
        onSurvival.onNetworkChange(new NetworkMessage(StaffDirectory.NETWORK_TOPIC, "lobby",
                Map.of("player", mia.toString(), "forgotten", "true"), MONDAY));
        assertEquals(Standing.HELPER, onSurvival.standing(mia));
        // Now there is nothing older left.
        assertEquals("ranks.forget.current", key(new RankActions.Forget(onLobby)
                .execute(new ActionContext(Actor.console(), Source.COMMAND), new PlayerRef(mia, "Mia")).join()));
    }

    @Test
    void onlyWhatCountsMoreThanTheRankHereIsOutdated() {
        FakeServer lobby = new FakeServer("lobby");
        StaffDirectory onSurvival = start(new FakeServer("survival"));
        onSurvival.saw(mia, "Mia", Standing.OPERATOR, true);
        StaffDirectory onLobby = start(lobby);

        lobby.online.put(mia, Standing.MODERATOR);
        assertEquals(StaffDirectory.Outdated.NOTHING, onLobby.outdated(mia));
        // An operator who still has the rank of an admin somewhere counts as admin.
        onSurvival.saw(mia, "Mia", Standing.ADMIN, true);
        onLobby.onNetworkChange(changed("false"));
        lobby.online.clear();
        lobby.operators.put(mia, "Mia");
        assertEquals(StaffDirectory.Outdated.OTHER_SERVERS, onLobby.outdated(mia));
    }

    /** Only the rank of an operator can be out of date, that they are one the server knows. */
    @Test
    void theFormerRankOfAnOfflineOperatorCanBeForgotten() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        staff.saw(mia, "Mia", Standing.HELPER, true);
        server.operators.put(mia, "Mia");
        assertEquals(StaffDirectory.Outdated.EVERYTHING, staff.outdated(mia));

        staff.forget(mia, StaffDirectory.Outdated.EVERYTHING).join();

        assertEquals(Standing.OPERATOR, staff.standing(mia));
        staff.sawOperators(server.operators, Set.of(), true);
        assertEquals(StaffDirectory.Outdated.NOTHING, staff.outdated(mia));
    }

    /** A fifth rank and a downgrade, or a network that is updated server by server. */
    @Test
    void aRankFromANewerVersionCountsAsTheHighestAndNothingElseIsLost() throws SQLException {
        UUID alex = UUID.randomUUID();
        start(new FakeServer(null)).saw(alex, "Alex", Standing.HELPER, true);
        insert(mia.toString(), "TRAINEE");
        insert("not-an-id", "HELPER");

        StaffDirectory staff = start(new FakeServer(null));
        staff.load();

        assertTrue(staff.certain(mia));
        assertEquals(Standing.OWNER, staff.standing(mia));
        assertEquals(Standing.HELPER, staff.standing(alex));
        assertEquals(2, warnings.size(), warnings::toString);
        assertTrue(warnings.stream().anyMatch(line -> line.contains("TRAINEE")), warnings::toString);
        assertTrue(warnings.stream().anyMatch(line -> line.contains("not-an-id")), warnings::toString);
    }

    private void insert(String player, String standing) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO ua_staff_ranks VALUES ('" + player + "', 'server:old', 'Mia', '" + standing + "', 1, 1)");
        }
    }

    private static String key(ActionResult<Void> result) {
        return assertInstanceOf(ActionResult.Failure.class, result).messageKey().value();
    }

    @Test
    void whatCouldNotBeWrittenIsWrittenLater() {
        StaffRepository failing = mock(StaffRepository.class);
        when(failing.findAll()).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(failing.save(any())).thenReturn(CompletableFuture.failedFuture(new StorageException("locked", null)))
                .thenAnswer(call -> repository.save(call.getArgument(0)));
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = new StaffDirectory(failing, server, server.network, clock, Logger.getAnonymousLogger());
        staff.load();
        staff.saw(mia, "Mia", Standing.HELPER, true);
        assertEquals(List.of(), repository.findAll().join());

        staff.retry();
        assertEquals(1, repository.findAll().join().size());
    }

    @Test
    void readingIsTriedAgainAfterAFailure() {
        StaffRepository failing = mock(StaffRepository.class);
        when(failing.findAll()).thenReturn(CompletableFuture.failedFuture(new StorageException("locked", null)))
                .thenAnswer(call -> repository.findAll());
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = new StaffDirectory(failing, server, server.network, clock, Logger.getAnonymousLogger());
        staff.load();
        assertFalse(staff.certain(mia));
        staff.load();
        assertTrue(staff.certain(mia));
    }

    /** Some permission plugins are a moment late at the join and a moment early at the quit. */
    @Test
    void lessThanBeforeCountsWhenItIsStillSoTheNextTime() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        StaffTracker tracker = new StaffTracker(staff, server, server.network);
        staff.saw(mia, "Mia", Standing.ADMIN, true);

        server.online.put(mia, Standing.NONE);
        tracker.joined(mia, "Mia");
        tracker.look(mia, "Mia", false);
        assertEquals(Standing.ADMIN, record(staff).standing());
        server.online.put(mia, Standing.ADMIN);
        tracker.look(mia, "Mia", false);
        server.online.put(mia, Standing.NONE);
        tracker.left(mia, "Mia");
        server.online.remove(mia);
        assertEquals(Standing.ADMIN, staff.standing(mia));

        server.online.put(mia, Standing.HELPER);
        tracker.look(mia, "Mia", false);
        tracker.look(mia, "Mia", false);
        assertEquals(Standing.HELPER, record(staff).standing());
        server.online.put(mia, Standing.NONE);
        tracker.look(mia, "Mia", false);
        tracker.left(mia, "Mia");
        assertTrue(staff.own(mia).isEmpty());
    }

    @Test
    void aNewRankIsWrittenDownAtOnce() {
        FakeServer server = new FakeServer(null);
        StaffDirectory staff = start(server);
        StaffTracker tracker = new StaffTracker(staff, server, server.network);
        server.online.put(mia, Standing.HELPER);
        tracker.joined(mia, "Mia");
        server.online.put(mia, Standing.ADMIN);
        tracker.look(mia, "Mia", false);

        assertEquals(Standing.ADMIN, record(staff).standing());
    }
}
