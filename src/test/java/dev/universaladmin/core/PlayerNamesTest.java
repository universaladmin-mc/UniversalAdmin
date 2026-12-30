package dev.universaladmin.core;

import static dev.universaladmin.core.NickedPlayer.NICK;
import static dev.universaladmin.core.NickedPlayer.REAL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.universaladmin.action.Actor;
import dev.universaladmin.status.Nicks;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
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
        assertFalse(PlayerNames.isBehindNick(server.aide, server.byRealName()), "they are offline, there is nothing to hide");
    }

    /** It is the name whoever is told about them gets, and what is written down. */
    @Test
    void theRealNameIsKnownOfWhoeverLeftUnderANick() {
        assertEquals(REAL, PlayerNames.of(server.id));
        server.left();
        assertEquals(REAL, PlayerNames.of(server.id));
    }

    /** What the server saved about somebody can have the nick for a name: after a crash, and from before 2.6. */
    @Test
    void theServersListOfAccountsCountsBeforeWhatItSaved() {
        server.left().unnicked();
        OfflinePlayer saved = mock(OfflinePlayer.class);
        when(saved.getName()).thenReturn(NICK);
        server.bukkit.when(Bukkit::getServer).thenReturn(mock(Server.class));
        server.bukkit.when(() -> Bukkit.getOfflinePlayer(server.id)).thenReturn(saved);
        PlayerProfile account = mock(PlayerProfile.class);
        server.bukkit.when(() -> Bukkit.createProfile(server.id)).thenReturn(account);
        assertEquals(NICK, PlayerNames.of(server.id), "nothing better is known");

        when(account.completeFromCache()).thenAnswer(call -> {
            when(account.getName()).thenReturn(REAL);
            return true;
        });
        assertEquals(REAL, PlayerNames.of(server.id));
    }

    @Test
    void askedForByTheRealNameTheyAreNotHere() {
        assertTrue(PlayerNames.isBehindNick(server.aide, server.byRealName()));
        assertFalse(PlayerNames.isBehindNick(server.aide, server.byNick()));
        assertFalse(PlayerNames.isBehindNick(server.lead, server.byRealName()));
        assertFalse(PlayerNames.isBehindNick(server.player, server.byRealName()));
        assertFalse(PlayerNames.isBehindNick(server.aide, new PlayerRef(UUID.randomUUID(), "Steve")));
        assertTrue(PlayerNames.isBehindNick(server.actor(server.aide), server.byRealName()));
    }

    @Test
    void aPageAboutOnePlayerCallsThemAsItWasOpened() {
        assertEquals(REAL, PlayerNames.inRecordOf(server.aide, server.byRealName(), server.id, REAL));
        assertEquals(NICK, PlayerNames.inRecordOf(server.aide, server.byNick(), server.id, REAL));
        assertEquals(REAL, PlayerNames.inRecordOf(server.lead, server.byNick(), server.id, REAL));
        assertEquals(NICK, PlayerNames.inRecordOf(server.aide, new PlayerRef(UUID.randomUUID(), "Steve"), server.id, REAL));
        assertEquals(NICK, PlayerNames.inRecordOf(server.aide, null, server.id, REAL));
        assertEquals(NICK, PlayerNames.inRecordOf(server.actor(server.aide), server.byNick(), server.id, REAL));
        assertEquals(REAL, PlayerNames.inRecordOf(server.actor(server.lead), server.byNick(), server.id, REAL));
    }

    /** A search must not find by the real name what it shows by the nick. */
    @Test
    void aSearchKnowsWhomItsReaderKnowsByTheNickOnly() {
        assertEquals(Map.of(server.id, NICK), PlayerNames.nicksTo(server.aide));
        assertEquals(Map.of(), PlayerNames.nicksTo(server.lead));
        assertEquals(Map.of(), PlayerNames.nicksTo(server.player));

        server.left();
        assertEquals(Map.of(server.id, NICK), PlayerNames.nicksTo(server.aide));
    }

    /** Another sender than a player is asked the same way, for example somebody on Discord. */
    @Test
    void theNameThatWasTypedIsTheNameInTheAnswer() {
        CommandSender discord = mock(CommandSender.class);

        assertEquals(server.byRealName(), PlayerNames.asTyped(discord, "juniper_v", server.byNick()));
        assertEquals(server.byNick(), PlayerNames.asTyped(discord, NICK, server.byNick()));
        assertEquals(server.byNick(), PlayerNames.asTyped(server.lead, REAL, server.byNick()), "who may know sees both anyway");
    }

    @Test
    void aNickIsNoNameToRemember() {
        server.left();
        PlayerNames.remember(server.id, NICK);
        UniversalAdminProvider.unregister(server.platform);

        assertEquals(server.id.toString(), PlayerNames.of(server.id));
    }
}
