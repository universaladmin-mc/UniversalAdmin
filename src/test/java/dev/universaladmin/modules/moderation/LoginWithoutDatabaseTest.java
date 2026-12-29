package dev.universaladmin.modules.moderation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.login.UncheckedLogin;
import dev.universaladmin.moderation.PunishmentType;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.net.InetAddress;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A login listener that throws has refused nothing: a failed query used to let banned players in. */
class LoginWithoutDatabaseTest {

    private final UUID id = UUID.randomUUID();
    private final SettingsService settings = mock(SettingsService.class);
    private final MessageService messages = mock(MessageService.class);
    private final PunishmentService punishments = mock(PunishmentService.class);
    private final AsyncPlayerPreLoginEvent event = mock(AsyncPlayerPreLoginEvent.class);
    private final LoginGuard guard = new LoginGuard(settings, messages, Logger.getAnonymousLogger());
    private final ModerationPlayerStatus status = mock(ModerationPlayerStatus.class);
    private final ModerationJoinListener listener = new ModerationJoinListener(
            punishments, new FreezeRuntimeState(), mock(PunishmentEnforcer.class), status, guard);

    @BeforeEach
    void setUp() {
        when(messages.get(MessageKey.of("login.unchecked"))).thenReturn("Try again");
        when(event.getUniqueId()).thenReturn(id);
        when(event.getName()).thenReturn("Steve");
        when(event.getAddress()).thenReturn(InetAddress.getLoopbackAddress());
        when(event.getLoginResult()).thenReturn(AsyncPlayerPreLoginEvent.Result.ALLOWED);
        when(punishments.activeBan(id)).thenReturn(failed());
        when(punishments.activeIpBan(any())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(punishments.activeFreeze(id)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(punishments.activeMutes(id)).thenReturn(CompletableFuture.completedFuture(List.of()));
    }

    private static <T> CompletableFuture<T> failed() {
        return CompletableFuture.failedFuture(new IllegalStateException(new SQLException("database is locked")));
    }

    @Test
    void refusedByDefault() {
        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.REFUSE);

        listener.onPreLogin(event);

        verify(event).disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("Try again"));
    }

    @Test
    void anUnknownFreezeCountsToo() {
        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.REFUSE);
        when(punishments.activeBan(id)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(punishments.activeFreeze(id)).thenReturn(failed());

        listener.onPreLogin(event);

        verify(event).disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("Try again"));
    }

    @Test
    void letInIfTheOwnerSaysSo() {
        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.ALLOW);

        listener.onPreLogin(event);

        verify(event, never()).disallow(any(AsyncPlayerPreLoginEvent.Result.class), any(Component.class));
    }

    /** The other side: with an answer, the mutes are in memory before the player can write. */
    @Test
    void aLoginThatWasCheckedKnowsTheMutes() {
        Punishment mute = Punishment.issue(PunishmentType.MUTE, id, "Steve", null, null, "Admin", "Spam", null);
        when(punishments.activeBan(id)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(punishments.activeMutes(id)).thenReturn(CompletableFuture.completedFuture(List.of(mute)));

        listener.onPreLogin(event);

        verify(status).login(id, List.of(mute));
    }

    /** Not a reason to refuse anyone - but it threw as well, with a stack trace per login. */
    @Test
    void whetherSomeoneIsVanishedDecidesNothing() {
        VanishService vanish = mock(VanishService.class);
        when(vanish.restoreOnReconnectEnabled()).thenReturn(true);
        when(vanish.hasPersistedVanish(id)).thenReturn(failed());

        new VanishReconnectListener(vanish, new VanishRuntimeState(), mock(NetworkService.class), guard).onPreLogin(event);

        verify(event, never()).disallow(eq(AsyncPlayerPreLoginEvent.Result.KICK_OTHER), any(Component.class));
    }
}
