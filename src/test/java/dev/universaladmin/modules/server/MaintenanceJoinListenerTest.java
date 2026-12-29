package dev.universaladmin.modules.server;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerLoginEvent;
import org.junit.jupiter.api.Test;

@SuppressWarnings("deprecation")
class MaintenanceJoinListenerTest {

    @Test
    void anOldColourCodeInTheKickMessageLetsNobodyIn() {
        // MiniMessage throws on it - and a login listener that throws has
        // refused nothing.
        Player player = mock(Player.class);
        MaintenanceService maintenance = mock(MaintenanceService.class);
        when(maintenance.blockedBy(player)).thenReturn(Optional.of(MaintenanceScope.SERVER));
        when(maintenance.kickMessage(MaintenanceScope.SERVER)).thenReturn("§cMaintenance until 8 pm");
        PlayerLoginEvent event = mock(PlayerLoginEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getResult()).thenReturn(PlayerLoginEvent.Result.ALLOWED);

        new MaintenanceJoinListener(maintenance).onLogin(event);

        verify(event).disallow(eq(PlayerLoginEvent.Result.KICK_OTHER), any(Component.class));
    }
}
