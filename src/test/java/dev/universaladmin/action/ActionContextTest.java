package dev.universaladmin.action;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.NickedPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ActionContextTest {

    private final NickedPlayer server = new NickedPlayer();

    @AfterEach
    void close() {
        server.close();
    }

    @Test
    void anAnswerHasTheNameTheyWereAskedForBy() {
        Actor aide = server.actor(server.aide);

        assertEquals(REAL, new ActionContext(aide, Source.COMMAND, server.byRealName()).nameFor(server.id, REAL));
        assertEquals(NICK, new ActionContext(aide, Source.COMMAND, server.byNick()).nameFor(server.id, REAL));
        assertEquals(NICK, new ActionContext(aide, Source.COMMAND).nameFor(server.id, REAL));
        assertEquals(REAL, new ActionContext(server.actor(server.lead), Source.COMMAND, server.byNick()).nameFor(server.id, REAL));
        assertEquals(REAL, new ActionContext(Actor.console(), Source.COMMAND, server.byNick()).nameFor(server.id, REAL));
    }

    @Test
    void onlyTheRealNameHidesThatTheyAreHere() {
        Actor aide = server.actor(server.aide);

        assertTrue(new ActionContext(aide, Source.COMMAND, server.byRealName()).hides(server.id));
        assertFalse(new ActionContext(aide, Source.COMMAND, server.byNick()).hides(server.id));
        assertFalse(new ActionContext(aide, Source.COMMAND).hides(server.id), "from a list of online players, by the nick");
        assertFalse(new ActionContext(server.actor(server.lead), Source.COMMAND, server.byRealName()).hides(server.id));
    }
}
