package dev.universaladmin.modules.network.action;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Going to a player with a nick by one of their two names. */
class NickedElsewhereTest {

    private final NickedPlayer server = new NickedPlayer();
    private final NetworkService network = mock(NetworkService.class);

    @BeforeEach
    void bothNamesLeadToThem() {
        Optional<NetworkPlayer> found = Optional.of(new NetworkPlayer(server.id, NICK, "lobby", Instant.now()));
        when(network.serverName()).thenReturn("lobby");
        when(network.locate(anyString())).thenAnswer(call -> CompletableFuture.completedFuture(
                "-".equals(call.getArgument(0)) ? Optional.empty() : found));
        when(network.sendTo(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(true));
    }

    @AfterEach
    void close() {
        server.close();
    }

    private ActionResult<NetworkPlayer> goTo(Player staff, String name) {
        return new NetworkActions.Goto(network, new ImmediateScheduler())
                .execute(new ActionContext(server.actor(staff), Source.COMMAND), name).join();
    }

    @Test
    void theNickIsEnough() {
        assertInstanceOf(ActionResult.Success.class, goTo(server.aide, NICK));
    }

    @Test
    void theRealNameIsNobodysUnlessTheyMayKnow() {
        assertEquals("network.action.player-not-found",
                assertInstanceOf(ActionResult.Failure.class, goTo(server.aide, REAL)).messageKey().value());
        verify(network, never()).sendTo(any(), any(), any());
        // The database is asked about somebody else as well: the answer does not come sooner than for a name nobody has.
        verify(network).locate("-");

        assertInstanceOf(ActionResult.Success.class, goTo(server.lead, REAL));
    }
}
