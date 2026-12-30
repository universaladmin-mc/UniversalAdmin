package dev.universaladmin.modules.nick;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** A nick ends with the permission for it - and only then. */
class NickPermissionGuardTest {

    private final UUID id = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final NickService nicks = mock(NickService.class);
    private final NickRuntimeState state = new NickRuntimeState();
    private final NickPermissionGuard guard = new NickPermissionGuard(nicks, state, (MessageService) (key, args) -> key.value());
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(id);
        when(nicks.takeOff(player)).thenAnswer(call -> state.deactivate(id).map(NickRuntimeState.Active::nick));
        state.activate(id, new NickRuntimeState.Active(new NickRecord(id, "Real", "Moonlight", null, Instant.EPOCH), null, null, false));
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void theNickEndsWithThePermission() {
        may(true);
        guard.run();
        verify(nicks, never()).takeOff(player);

        may(false);
        guard.run();
        guard.run();
        verify(nicks).takeOff(player);
        verify(nicks).delete(id);
        verify(player).sendMessage(any(Component.class));
    }

    /** Between two looks: taken and lost. */
    @Test
    void itAlsoEndsIfThePermissionWasNeverSeen() {
        guard.run();
        verify(nicks).delete(id);
    }

    @Test
    void whatWasBroughtAlongStaysUntilThereWasAPermissionToLose() {
        state.broughtAlong(id);
        guard.run();
        verify(nicks, never()).takeOff(player);

        may(true);
        guard.run();
        may(false);
        guard.run();
        verify(nicks).delete(id);
    }

    /** Whoever leaves and comes back starts over. */
    @Test
    void theNextNickIsNotBroughtAlong() {
        state.broughtAlong(id);
        NickRuntimeState.Active worn = state.deactivate(id).orElseThrow();
        state.activate(id, worn);
        guard.run();
        verify(nicks).delete(id);
    }

    private void may(boolean allowed) {
        when(player.hasPermission(anyString())).thenAnswer(call -> allowed && NickPermissions.USE.value().equals(call.getArgument(0)));
    }
}
