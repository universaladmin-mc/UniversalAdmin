package dev.universaladmin.modules.whitelist;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.login.UncheckedLogin;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** The login check for temporary whitelist entries while the database gives no answer. */
class WhitelistJoinListenerTest {

    private final UUID id = UUID.randomUUID();
    private final SettingsService settings = mock(SettingsService.class);
    private final MessageService messages = mock(MessageService.class);
    private final WhitelistEntryRepository repository = mock(WhitelistEntryRepository.class);
    private final AsyncPlayerPreLoginEvent event = mock(AsyncPlayerPreLoginEvent.class);
    private final WhitelistJoinListener listener = new WhitelistJoinListener(repository, mock(ActionExecutor.class), messages,
            new LoginGuard(settings, messages, Logger.getAnonymousLogger()));
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::hasWhitelist).thenReturn(true);
        when(messages.get(MessageKey.of("login.unchecked"))).thenReturn("Try again");
        when(event.getUniqueId()).thenReturn(id);
        when(event.getLoginResult()).thenReturn(AsyncPlayerPreLoginEvent.Result.ALLOWED);
        when(repository.findById(id)).thenReturn(CompletableFuture.failedFuture(new SQLException("database is locked")));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void theSettingDecides() {
        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.ALLOW);
        listener.onPreLogin(event);
        verify(event, never()).disallow(any(AsyncPlayerPreLoginEvent.Result.class), any(Component.class));

        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.REFUSE);
        listener.onPreLogin(event);
        verify(event).disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("Try again"));
    }

    @Test
    void withoutAWhitelistNobodyIsAsked() {
        bukkit.when(Bukkit::hasWhitelist).thenReturn(false);

        listener.onPreLogin(event);

        verify(repository, never()).findById(any());
    }

    @Test
    void anEntryOfTheServerItselfLetsIn() {
        when(repository.findById(id)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));

        listener.onPreLogin(event);

        verify(event, never()).disallow(any(AsyncPlayerPreLoginEvent.Result.class), any(Component.class));
    }
}
