package dev.universaladmin.command;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerRef;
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

    @Test
    void nobodyVanishedIsFound() {
        when(server.aide.canSee(server.player)).thenReturn(false);

        assertEquals(Optional.empty(), Arguments.onlinePlayer(server.aide, NICK));
        assertEquals(Optional.empty(), Arguments.onlinePlayer(server.aide, server.byNick()));
    }

    /** What the answer calls them is what was asked for, or the answer is what gives them away. */
    @Test
    void aKnownPlayerHasTheNameThatWasTyped() {
        assertEquals(Optional.of(server.byRealName()), Arguments.knownPlayer(server.aide, "juniper_v"));
        assertEquals(Optional.of(server.byNick()), Arguments.knownPlayer(server.aide, NICK));
        assertEquals(Optional.of(server.byNick()), Arguments.knownPlayer(server.lead, REAL), "who may know sees both anyway");
        assertEquals(Optional.of(new PlayerRef(server.lead.getUniqueId(), "Lead")), Arguments.knownPlayer(server.aide, "lead"));
    }

    @Test
    void aPlayerOfAPageIsOnlyHereByTheNickItWasOpenedWith() {
        assertEquals(Optional.empty(), Arguments.onlinePlayer(server.aide, server.byRealName()));
        assertEquals(Optional.of(server.player), Arguments.onlinePlayer(server.aide, server.byNick()));
        assertEquals(Optional.of(server.player), Arguments.onlinePlayer(server.lead, server.byRealName()));
    }
}
