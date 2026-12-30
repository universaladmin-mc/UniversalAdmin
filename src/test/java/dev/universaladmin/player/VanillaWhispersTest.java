package dev.universaladmin.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.status.PlayerStatus;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VanillaWhispersTest {

    private final NickedPlayer server = new NickedPlayer();
    private final CommandMap commands = mock(CommandMap.class);
    private final PlayerStatus status = mock(PlayerStatus.class);
    private final VanillaWhispers whispers = new VanillaWhispers(server.services);

    @BeforeEach
    void theGameHasTheCommand() {
        server.services.register(PlayerStatus.class, status);
        server.bukkit.when(Bukkit::getCommandMap).thenReturn(commands);
        Command vanilla = command(mock(Command.class));
        for (String label : new String[] {"msg", "tell", "w", "minecraft:msg", "minecraft:tell", "minecraft:w"}) {
            when(commands.getCommand(label)).thenReturn(vanilla);
        }
    }

    @AfterEach
    void close() {
        server.close();
    }

    private static Command command(Command command) {
        when(command.getPermission()).thenReturn("minecraft.command.msg");
        return command;
    }

    /** What the game gets to see. */
    private String line(Player sender, String typed) {
        return whispers.rewritten(sender, typed).orElse(typed);
    }

    @Test
    void theNickWorksForEverybody() {
        for (Player sender : new Player[] {server.aide, server.lead, server.player}) {
            assertEquals("/msg Juniper_V hi there", line(sender, "/msg Thistle hi there"));
            assertEquals("/minecraft:tell Juniper_V hi", line(sender, "/minecraft:tell thistle hi"));
            assertEquals("/w Juniper_V hi", line(sender, "/w \"Thistle\" hi"));
        }
        assertEquals(Optional.of("msg Juniper_V hi"), whispers.rewritten(mock(ConsoleCommandSender.class), "msg Thistle hi"));
    }

    @Test
    void theRealNameIsNobodysUnlessTheyMayKnow() {
        assertEquals("/msg - hi", line(server.aide, "/msg Juniper_V hi"));
        assertEquals("/tell - hi", line(server.aide, "/tell juniper_v hi"));
        assertEquals("/w - hi", line(server.aide, "/w 'Juniper_V' hi"));
        assertEquals("/msg Juniper_V hi", line(server.lead, "/msg Juniper_V hi"));
        assertEquals("/msg Juniper_V hi", line(server.player, "/msg Juniper_V hi"));
    }

    @Test
    void whenTheGameKnowsTheNickItselfNothingElseChanges() {
        server.respawned();

        assertEquals("/msg Thistle hi", line(server.aide, "/msg Thistle hi"));
        assertEquals("/msg - hi", line(server.aide, "/msg Juniper_V hi"));
        assertEquals("/msg Juniper_V hi", line(server.lead, "/msg Juniper_V hi"));
    }

    /** The game would whisper to somebody who has left, or is not called that any more. */
    @Test
    void aNameTheGameStillKnowsIsNobodysOnceItHasEnded() {
        server.respawned().unnicked();
        assertEquals("/msg - hi", line(server.aide, "/msg Thistle hi"));
        assertEquals("/msg - hi", line(server.lead, "/msg Thistle hi"));
        assertEquals("/msg Juniper_V hi", line(server.aide, "/msg Juniper_V hi"));

        server.left();
        assertEquals("/msg - hi", line(server.lead, "/msg Thistle hi"));
        assertEquals("/msg Juniper_V hi", line(server.lead, "/msg Juniper_V hi"), "whom the game does not know any more");
    }

    @Test
    void whoeverWearsTheNickNowIsMeant() {
        server.respawned().unnicked();
        server.isNow(server.lead, NickedPlayer.NICK);

        assertEquals("/msg Lead hi", line(server.aide, "/msg Thistle hi"));
    }

    @Test
    void whoeverIsVanishedForTheSenderIsNobody() {
        when(server.aide.canSee(server.lead)).thenReturn(false);
        when(server.aide.canSee(server.player)).thenReturn(false);
        when(status.vanished(server.lead.getUniqueId())).thenReturn(true);
        when(status.vanished(server.id)).thenReturn(true);

        assertEquals("/msg - hi", line(server.aide, "/msg Lead hi"));
        assertEquals("/msg Lead hi", line(server.player, "/msg Lead hi"), "to whoever sees them they are there");
        assertEquals("/msg Thistle hi", line(server.aide, "/msg Thistle hi"), "which the game does not know");
    }

    /** Hidden by a lobby or a minigame, for example, where whispering went on working. */
    @Test
    void playersOtherPluginsHideStayReachable() {
        when(server.aide.canSee(server.lead)).thenReturn(false);
        when(server.aide.canSee(server.player)).thenReturn(false);

        assertEquals("/msg Lead hi", line(server.aide, "/msg Lead hi"));
        assertEquals("/msg Juniper_V hi", line(server.aide, "/msg Thistle hi"));
    }

    @Test
    void everythingElseIsLeftToTheGame() {
        for (String typed : new String[] {"/msg Lead hi", "/msg Nobody_X hi", "/msg Juniper_V", "/msg  Juniper_V hi", "/msg @p hi",
                "/me Juniper_V hi", "/msgs Juniper_V hi", "/other:msg Juniper_V hi", "/msg \"Juniper_V hi", "/msg " + server.id + " hi"}) {
            assertEquals(typed, line(server.aide, typed));
        }
    }

    /** EssentialsX and others have a command of that name with nicks of their own. */
    @Test
    void theCommandOfAnotherPluginIsLeftAlone() {
        Command theirs = command(mock(Command.class, withSettings().extraInterfaces(PluginIdentifiableCommand.class)));
        when(commands.getCommand(anyString())).thenReturn(theirs);

        assertEquals("/msg Thistle hi", line(server.aide, "/msg Thistle hi"));
        assertEquals("/msg Juniper_V hi", line(server.aide, "/msg Juniper_V hi"));

        when(commands.getCommand(anyString())).thenReturn(mock(Command.class));
        assertEquals("/msg Juniper_V hi", line(server.aide, "/msg Juniper_V hi"), "an alias from commands.yml");
    }

    @Test
    void withoutTheModulesNothingHappens() {
        VanillaWhispers alone = new VanillaWhispers(new dev.universaladmin.core.ServiceRegistry());
        UniversalAdminProvider.unregister(server.platform);

        assertEquals(Optional.empty(), alone.rewritten(server.aide, "/msg Thistle hi"));
        assertEquals(Optional.empty(), alone.rewritten(server.aide, "/msg Lead hi"));
    }
}
