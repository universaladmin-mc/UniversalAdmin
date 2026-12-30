package dev.universaladmin.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.Nicks;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** Nilo plays as Falke. Whoever may not look behind nicks finds Falke, and Nilo is not there. */
class BehindNickTest {

    private final UUID id = UUID.randomUUID();
    private final PlayerRef nilo = new PlayerRef(id, "Nilo");
    private final PlayerRef falke = new PlayerRef(id, "Falke");
    private final Player nicked = mock(Player.class);
    private final Player helper = mock(Player.class);
    private final Player moderator = mock(Player.class);
    private final NetworkService network = mock(NetworkService.class);
    private final UniversalAdmin platform = mock(UniversalAdmin.class);

    @BeforeEach
    void niloIsFalke() {
        when(nicked.getUniqueId()).thenReturn(id);
        when(nicked.getName()).thenReturn("Falke");
        for (Player viewer : new Player[] {helper, moderator}) {
            when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
            when(viewer.canSee(nicked)).thenReturn(true);
        }
        when(moderator.hasPermission(Nicks.SEE_REAL_NAME.value())).thenReturn(true);
        Nicks nicks = mock(Nicks.class, Mockito.CALLS_REAL_METHODS);
        when(nicks.nick(any())).thenReturn(Optional.empty());
        when(nicks.nick(id)).thenReturn(Optional.of(new Nicks.Nick(id, "Falke", "Nilo", null, null)));
        ServiceRegistry services = new ServiceRegistry();
        services.register(Nicks.class, nicks);
        when(platform.services()).thenReturn(services);
        UniversalAdminProvider.register(platform);
    }

    @AfterEach
    void unregister() {
        UniversalAdminProvider.unregister(platform);
    }

    @Test
    void amongThoseOnlineTheyAreCalledAsTheViewerSeesThem() {
        assertEquals("Falke", PlayerNames.shownTo(helper, nicked));
        assertEquals("Nilo", PlayerNames.shownTo(moderator, nicked));
    }

    @Test
    void theRealNameTypedInFullIsNotAnsweredWithTheNick() {
        assertEquals(nilo, PlayerNames.asTyped(helper, "nilo", falke));
        assertEquals(falke, PlayerNames.asTyped(helper, "falke", falke));
        assertEquals(falke, PlayerNames.asTyped(moderator, "nilo", falke));
        assertEquals(falke, PlayerNames.asTyped(mock(ConsoleCommandSender.class), "nilo", falke));
    }

    @Test
    void underTheRealNameTheyAreNotOnline() {
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(nicked);

            assertEquals(Optional.empty(), Whereabouts.here(helper, nilo));
            assertEquals(Optional.of(nicked), Whereabouts.here(helper, falke));
            assertEquals(Optional.of(nicked), Whereabouts.here(moderator, nilo));
            assertEquals(Optional.of(nicked), Whereabouts.here(nicked, nilo), "they know it themselves");
        }
    }

    @Test
    void norAnywhereElseInTheNetwork() {
        NetworkPlayer inTheLobby = new NetworkPlayer(id, "Falke", "lobby", Instant.now());
        when(network.enabled()).thenReturn(true);
        when(network.serverName()).thenReturn("survival");
        when(network.player(id)).thenReturn(Optional.of(inTheLobby));

        assertEquals(Optional.empty(), Whereabouts.elsewhere(helper, network, nilo));
        assertEquals(Optional.of(inTheLobby), Whereabouts.elsewhere(helper, network, falke));
        assertEquals(Optional.of(inTheLobby), Whereabouts.elsewhere(moderator, network, nilo));

        when(network.serverName()).thenReturn("lobby");
        assertEquals(Optional.empty(), Whereabouts.elsewhere(helper, network, falke));
        assertEquals(Optional.of(inTheLobby), Whereabouts.inNetwork(helper, network, falke));
    }

    /** Punishments are recorded under the real name, and a list opened for the nick would tell whose it is. */
    @Test
    void recordsOpenedForTheNickAreCalledByIt() {
        assertEquals("Falke", PlayerNames.inRecordOf(helper, falke, "Nilo"));
        assertEquals("Falke", PlayerNames.inRecordOf(helper, falke, "NiloFromBefore"));
        assertEquals("Nilo", PlayerNames.inRecordOf(helper, nilo, "Nilo"));
        assertEquals("Nilo", PlayerNames.inRecordOf(moderator, falke, "Nilo"));
    }

    @Test
    void whoeverIsNotNickedIsBehindNothing() {
        PlayerRef anna = new PlayerRef(UUID.randomUUID(), "Anna");

        assertFalse(PlayerNames.isBehindNick(anna));
        assertTrue(PlayerNames.isBehindNick(nilo));
        assertFalse(PlayerNames.isBehindNick(falke));
        assertEquals(anna, PlayerNames.asTyped(helper, "Anna", anna));
        assertEquals("Anna", PlayerNames.inRecordOf(helper, anna, "Anna"));
    }
}
