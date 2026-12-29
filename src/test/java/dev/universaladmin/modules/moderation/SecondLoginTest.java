package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.moderation.PunishmentType;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.settings.SettingsService;
import java.net.InetAddress;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Logging in a second time while still online: Paper runs the new login
 * first, then throws the old session out, then lets the new one join. The
 * old session's quit must not take away what the login just loaded - it was a
 * way out of a freeze.
 */
class SecondLoginTest {

    private final UUID id = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final Set<String> permissions = new HashSet<>();
    private final LoginGuard guard =
            new LoginGuard(mock(SettingsService.class), mock(MessageService.class), Logger.getAnonymousLogger());

    SecondLoginTest() {
        when(player.getUniqueId()).thenReturn(id);
        when(player.isVisibleByDefault()).thenReturn(true);
        when(player.hasPermission(anyString())).thenAnswer(call -> permissions.contains(call.<String>getArgument(0)));
    }

    private AsyncPlayerPreLoginEvent login() {
        AsyncPlayerPreLoginEvent event = mock(AsyncPlayerPreLoginEvent.class);
        when(event.getUniqueId()).thenReturn(id);
        when(event.getAddress()).thenReturn(InetAddress.getLoopbackAddress());
        when(event.getLoginResult()).thenReturn(AsyncPlayerPreLoginEvent.Result.ALLOWED);
        return event;
    }

    private PlayerJoinEvent join() {
        return new PlayerJoinEvent(player, (Component) null);
    }

    private PlayerQuitEvent quit() {
        return new PlayerQuitEvent(player, (Component) null, PlayerQuitEvent.QuitReason.DISCONNECTED);
    }

    @Test
    void aFrozenPlayerStaysFrozen() {
        FreezeRuntimeState state = new FreezeRuntimeState();
        PunishmentService punishments = punishments(true);
        ModerationJoinListener joins = new ModerationJoinListener(punishments, state, mock(PunishmentEnforcer.class),
                mock(ModerationPlayerStatus.class), guard);
        FreezeDisconnectListener quits = new FreezeDisconnectListener(state, mock(ActionExecutor.class));
        joins.onPreLogin(login());
        joins.onJoin(join());
        assertTrue(state.isFrozen(id));

        joins.onPreLogin(login());
        quits.onQuit(quit());
        joins.onJoin(join());

        assertTrue(state.isFrozen(id));
    }

    @Test
    void unfrozenBetweenLoginAndJoinIsUnfrozen() {
        FreezeRuntimeState state = new FreezeRuntimeState();
        ModerationJoinListener joins = new ModerationJoinListener(punishments(true), state, mock(PunishmentEnforcer.class),
                mock(ModerationPlayerStatus.class), guard);

        joins.onPreLogin(login());
        state.setFrozen(id, false);
        joins.onJoin(join());

        assertFalse(state.isFrozen(id));
    }

    /** Unfrozen on another server while this one was not listening: the login knows better than the memory. */
    @Test
    void theLoginClearsAFreezeThatIsOver() {
        FreezeRuntimeState state = new FreezeRuntimeState();
        state.setFrozen(id, true);
        ModerationJoinListener joins = new ModerationJoinListener(punishments(false), state, mock(PunishmentEnforcer.class),
                mock(ModerationPlayerStatus.class), guard);

        joins.onPreLogin(login());
        joins.onJoin(join());

        assertFalse(state.isFrozen(id));
    }

    private PunishmentService punishments(boolean frozen) {
        PunishmentService service = mock(PunishmentService.class);
        when(service.activeBan(id)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(service.activeIpBan(any())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(service.activeFreeze(id)).thenReturn(CompletableFuture.completedFuture(frozen
                ? Optional.of(Punishment.issue(PunishmentType.FREEZE, id, "Steve", null, null, "Admin", "Cheating", null))
                : Optional.empty()));
        when(service.activeMutes(id)).thenReturn(CompletableFuture.completedFuture(List.of()));
        return service;
    }

    @Test
    void aVanishedPlayerStaysVanished() {
        permissions.add(ModerationPermissions.VANISH.value());
        VanishRuntimeState state = new VanishRuntimeState();
        VanishReconnectListener listener = new VanishReconnectListener(vanish(state), state, mock(NetworkService.class), guard);
        listener.onPreLogin(login());
        listener.onJoinFirst(join());
        assertTrue(state.isVanished(id));

        listener.onPreLogin(login());
        listener.onQuit(quit());
        listener.onJoinFirst(join());

        assertTrue(state.isVanished(id));
    }

    /** Demoted while away: nobody could see them, and /admin vanish would refuse to end it. */
    @Test
    void vanishIsNotRestoredWithoutThePermission() {
        VanishRuntimeState state = new VanishRuntimeState();
        VanishReconnectListener listener = new VanishReconnectListener(vanish(state), state, mock(NetworkService.class), guard);

        listener.onPreLogin(login());
        listener.onJoinFirst(join());

        assertFalse(state.isVanished(id));
    }

    private VanishService vanish(VanishRuntimeState state) {
        VanishService service = mock(VanishService.class);
        when(service.restoreOnReconnectEnabled()).thenReturn(true);
        when(service.hasPersistedVanish(id)).thenReturn(CompletableFuture.completedFuture(true));
        Mockito.doAnswer(call -> {
            state.setVanished(id, false);
            return null;
        }).when(service).clearRuntimeState(player);
        return service;
    }
}
