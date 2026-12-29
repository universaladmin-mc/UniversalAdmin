package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** Whom a filter can be set to. */
class PlayerChoiceTest {

    @Test
    void vanishedStaffAreNotOffered() {
        Player viewer = mock(Player.class);
        Player visible = mock(Player.class);
        Player vanished = mock(Player.class);
        when(viewer.canSee(visible)).thenReturn(true);

        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(visible, vanished));

            assertEquals(List.of(visible), PlayerChoice.onlinePlayers(viewer));
        }
    }

    @Test
    void somebodyOnlyKnownFromAnotherServerIsFound() {
        PlayerRef notch = new PlayerRef(UUID.randomUUID(), "Notch");
        PlayerDirectory directory = mock(PlayerDirectory.class);
        when(directory.findByName(any())).thenReturn(CompletableFuture.completedFuture(Optional.of(notch)));
        ServiceRegistry services = mock(ServiceRegistry.class);
        when(services.get(PlayerDirectory.class)).thenReturn(Optional.of(directory));

        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            assertEquals(Optional.of(notch), PlayerChoice.find(services, "notch").join());
            assertEquals(Optional.empty(), PlayerChoice.find(services, "").join());
        }
    }

    @Test
    void somebodyWhoLeftUnderANickIsStillFoundByIt() {
        try (NickedPlayer server = new NickedPlayer()) {
            server.left();

            assertEquals(Optional.of(server.byNick()), PlayerChoice.find(server.services, NickedPlayer.NICK).join());
            assertEquals(server.byNick(), PlayerChoice.called(server.aide, NickedPlayer.NICK, server.byNick()));
            assertEquals(server.byRealName(), PlayerChoice.called(server.lead, NickedPlayer.NICK, server.byNick()));
        }
    }
}
