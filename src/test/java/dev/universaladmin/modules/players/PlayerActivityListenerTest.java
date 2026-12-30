package dev.universaladmin.modules.players;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** Whoever changes the server is still there: the proxy brings them here before it takes them away there. */
class PlayerActivityListenerTest {

    private final UUID id = UUID.randomUUID();
    private final NetworkService network = mock(NetworkService.class);
    private final PlayerService players = mock(PlayerService.class);
    private final PlayerActivityListener listener = new PlayerActivityListener(players, new PlayerSessionTracker(), network);

    private void joins(String fromServer) {
        when(network.enabled()).thenReturn(true);
        when(network.serverName()).thenReturn("lobby");
        when(network.player(id)).thenReturn(Optional.ofNullable(fromServer).map(server -> new NetworkPlayer(id, "Steve", server, null)));
        AsyncPlayerPreLoginEvent login = mock(AsyncPlayerPreLoginEvent.class);
        when(login.getUniqueId()).thenReturn(id);
        listener.onPreLogin(login);
        // By now the network has them here.
        when(network.player(id)).thenReturn(Optional.of(new NetworkPlayer(id, "Steve", "lobby", null)));
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn("Steve");
        try (MockedStatic<Bukkit> ignored = mockStatic(Bukkit.class)) {
            listener.onJoin(new PlayerJoinEvent(player, Component.empty()));
        }
    }

    @Test
    void fromAnotherServer() {
        joins("survival");
        verify(players).joined(id, "Steve", true);
    }

    @Test
    void fromOutside() {
        joins(null);
        verify(players).joined(id, "Steve", false);
    }

    /** They have crashed, and the network has not noticed yet. */
    @Test
    void backToTheSameServer() {
        joins("Lobby");
        verify(players).joined(id, "Steve", false);
    }
}
