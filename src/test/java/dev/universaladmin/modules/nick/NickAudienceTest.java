package dev.universaladmin.modules.nick;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import dev.universaladmin.status.Nicks;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** The list of nicks must not say that somebody vanished is online. */
class NickAudienceTest {

    private final UUID here = UUID.randomUUID();
    private final UUID elsewhere = UUID.randomUUID();
    private final Player viewer = mock(Player.class);
    private final Player hidden = mock(Player.class);
    private final Nicks nicks = mock(Nicks.class, Mockito.CALLS_REAL_METHODS);
    private final NetworkService network = mock(NetworkService.class);
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(hidden.getUniqueId()).thenReturn(here);
        when(nicks.active()).thenReturn(List.of(new Nicks.Nick(here, "Zoe", "Admin", null, null),
                new Nicks.Nick(elsewhere, "alex", "Owner", null, "lobby")));
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getPlayer(here)).thenReturn(hidden);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private List<String> read(CommandSender reader) {
        return new NickAudience(nicks, network).nicksFor(reader).stream().map(Nicks.Nick::name).toList();
    }

    @Test
    void aVanishedPlayerIsLeftOutForStaffWhoDoNotSeeThem() {
        assertEquals(List.of("alex"), read(viewer));

        when(viewer.canSee(hidden)).thenReturn(true);
        assertEquals(List.of("alex", "Zoe"), read(viewer));
    }

    @Test
    void theirOwnNickAndEverythingForTheConsole() {
        assertEquals(List.of("alex", "Zoe"), read(hidden));
        assertEquals(List.of("alex", "Zoe"), read(mock(ConsoleCommandSender.class)));
    }

    @Test
    void vanishedOnAnotherServerCountsToo() {
        when(viewer.canSee(hidden)).thenReturn(true);
        when(network.enabled()).thenReturn(true);
        NetworkPlayer away = mock(NetworkPlayer.class);
        when(away.id()).thenReturn(elsewhere);
        when(network.player(elsewhere)).thenReturn(Optional.of(away));
        when(network.vanished(elsewhere)).thenReturn(true);
        assertEquals(List.of("Zoe"), read(viewer));

        when(viewer.hasPermission(NetworkVisibility.SEE_VANISHED.value())).thenReturn(true);
        assertEquals(List.of("alex", "Zoe"), read(viewer));
    }
}
