package dev.universaladmin.command;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.player.Whereabouts;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ArgumentsTest {

    private final NickedPlayer server = new NickedPlayer();

    @AfterEach
    void close() {
        server.close();
    }

    @Test
    void theNickFindsThemForEverybodyAndTheRealNameForWhoeverMayKnow() {
        assertEquals(Optional.of(server.player), Arguments.onlinePlayer(server.aide, NICK));
        assertEquals(Optional.empty(), Arguments.onlinePlayer(server.aide, REAL));
        assertEquals(Optional.of(server.player), Arguments.onlinePlayer(server.lead, NICK));
        assertEquals(Optional.of(server.player), Arguments.onlinePlayer(server.lead, REAL));

        server.respawned();
        assertEquals(Optional.of(server.player), Arguments.onlinePlayer(server.aide, NICK));
        assertEquals(Optional.empty(), Arguments.onlinePlayer(server.aide, REAL));
    }

    /** {@code /kick Thistle} threw out whoever had that nick before. */
    @Test
    void aNameTheServerStillKnowsFindsNobodyOnceItHasEnded() {
        server.respawned().unnicked();
        assertEquals(Optional.empty(), Arguments.onlinePlayer(NICK));
        assertEquals(Optional.empty(), Arguments.knownPlayer(NICK));
        assertEquals(Optional.of(server.player), Arguments.onlinePlayer(server.aide, REAL));

        server.isNow(server.lead, NICK);
        assertEquals(Optional.of(server.lead), Arguments.onlinePlayer(NICK));

        server.left();
        assertEquals(Optional.of(server.lead), Arguments.onlinePlayer(NICK));
        assertEquals(Optional.empty(), Arguments.onlinePlayer(REAL));
    }

    @Test
    void nobodyVanishedIsFound() {
        when(server.aide.canSee(server.player)).thenReturn(false);

        assertEquals(Optional.empty(), Arguments.onlinePlayer(server.aide, NICK));
        assertEquals(Optional.empty(), Whereabouts.here(server.aide, server.byNick()));
    }

    @Test
    void aPlayerOfAPageIsOnlyHereByTheNickItWasOpenedWith() {
        assertEquals(Optional.empty(), Whereabouts.here(server.aide, server.byRealName()));
        assertEquals(Optional.of(server.player), Whereabouts.here(server.aide, server.byNick()));
        assertEquals(Optional.of(server.player), Whereabouts.here(server.lead, server.byRealName()));
    }
}
