package dev.universaladmin.core;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Actor;
import dev.universaladmin.status.Nicks;
import java.util.List;
import java.util.UUID;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PlayerNamesTest {

    private final NickedPlayer server = new NickedPlayer();

    @AfterEach
    void close() {
        server.close();
    }

    @Test
    void whatSomebodyReadsDependsOnWhetherTheyMayKnow() {
        assertEquals(NICK, PlayerNames.shownTo(server.aide, server.id, REAL));
        assertEquals(REAL, PlayerNames.shownTo(server.lead, server.id, REAL));
        assertEquals(REAL, PlayerNames.shownTo(mock(ConsoleCommandSender.class), server.id, REAL));
        assertEquals(REAL, PlayerNames.shownTo(server.player, server.id, REAL), "everybody knows their own name");
        assertEquals("Steve", PlayerNames.shownTo(server.aide, UUID.randomUUID(), "Steve"));
        assertEquals(NICK, PlayerNames.shownTo(server.actor(server.aide), server.id, REAL));
        assertEquals(REAL, PlayerNames.shownTo(server.actor(server.lead), server.id, REAL));
    }

    /** Their roles there say what they may see, as a permission does here. */
    @Test
    void staffOnDiscordReadWhatTheirRolesAllow() {
        for (boolean allowed : List.of(false, true)) {
            Actor remote = Actor.remote("Discord:Aide", node -> allowed);
            CommandSender sender = mock(CommandSender.class);
            when(sender.hasPermission(Nicks.SEE_REAL_NAME.value())).thenReturn(allowed);

            assertEquals(allowed ? REAL : NICK, PlayerNames.shownTo(remote, server.id, REAL));
            assertEquals(allowed ? REAL : NICK, PlayerNames.shownTo(sender, server.id, REAL));
        }
        assertEquals(REAL, PlayerNames.shownTo(Actor.system("Nick"), server.id, REAL));
    }

    /** Whoever is banned is gone at once: the record of it must not say who it was. */
    @Test
    void whoLeftUnderANickKeepsIt() {
        server.left();

        assertEquals(NICK, PlayerNames.shownTo(server.aide, server.id, REAL));
        assertEquals(REAL, PlayerNames.real(server.id, NICK));
        assertFalse(PlayerNames.hiddenFrom(server.aide, server.byRealName()), "they are offline, there is nothing to hide");
    }

    @Test
    void askedForByTheRealNameTheyAreNotHere() {
        assertTrue(PlayerNames.hiddenFrom(server.aide, server.byRealName()));
        assertFalse(PlayerNames.hiddenFrom(server.aide, server.byNick()));
        assertFalse(PlayerNames.hiddenFrom(server.lead, server.byRealName()));
        assertFalse(PlayerNames.hiddenFrom(server.player, server.byRealName()));
        assertFalse(PlayerNames.hiddenFrom(server.aide, new PlayerRef(UUID.randomUUID(), "Steve")));
        assertTrue(PlayerNames.hiddenFrom(server.actor(server.aide), server.byRealName()));
    }

    @Test
    void aPageAboutOnePlayerCallsThemAsItWasOpened() {
        assertEquals(REAL, PlayerNames.shownTo(server.aide, server.byRealName(), server.id, REAL));
        assertEquals(NICK, PlayerNames.shownTo(server.aide, server.byNick(), server.id, REAL));
        assertEquals(REAL, PlayerNames.shownTo(server.lead, server.byNick(), server.id, REAL));
        assertEquals(NICK, PlayerNames.shownTo(server.aide, new PlayerRef(UUID.randomUUID(), "Steve"), server.id, REAL));
        assertEquals(NICK, PlayerNames.shownTo(server.aide, null, server.id, REAL));
    }

    @Test
    void aNickIsNoNameToRemember() {
        server.left();
        PlayerNames.remember(server.id, NICK);
        UniversalAdminProvider.unregister(server.platform);

        assertEquals(server.id.toString(), PlayerNames.of(server.id));
    }
}
