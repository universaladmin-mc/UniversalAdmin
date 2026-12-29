package dev.universaladmin.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.junit.jupiter.api.Test;

/** How long a login waits for the database, and what happens without an answer. */
class LoginGuardTest {

    private final SettingsService settings = mock(SettingsService.class);
    private final MessageService messages = mock(MessageService.class);
    private final List<LogRecord> log = new ArrayList<>();
    private final Logger logger = Logger.getAnonymousLogger();

    LoginGuardTest() {
        when(messages.get(MessageKey.of("login.unchecked"))).thenReturn("Try again");
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                log.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    private LoginGuard guard(Duration patience) {
        return new LoginGuard(settings, messages, logger, patience);
    }

    private static AsyncPlayerPreLoginEvent login(String name) {
        AsyncPlayerPreLoginEvent event = mock(AsyncPlayerPreLoginEvent.class);
        when(event.getName()).thenReturn(name);
        return event;
    }

    @Test
    void anAnswerIsPassedOn() throws Exception {
        assertEquals("yes", guard(Duration.ofSeconds(5)).await(CompletableFuture.supplyAsync(() -> "yes")));
    }

    @Test
    void aFailureNamesWhatWentWrongInTheDatabase() {
        CompletableFuture<String> failed = CompletableFuture.supplyAsync(() -> {
            throw new IllegalStateException("Failed to look up active BAN", new SQLException("database is locked"));
        });

        NoAnswerException e = assertThrows(NoAnswerException.class, () -> guard(Duration.ofSeconds(5)).await(failed));

        assertEquals("database is locked", e.getMessage());
    }

    @Test
    void aDatabaseThatDoesNotAnswerIsNotWaitedForLongerThanAllowed() {
        long start = System.nanoTime();

        assertThrows(NoAnswerException.class, () -> guard(Duration.ofMillis(100)).await(new CompletableFuture<>()));

        assertTrue(System.nanoTime() - start < Duration.ofSeconds(5).toNanos());
    }

    /** One login asks up to six times - with the full patience every time, Minecraft would drop it first. */
    @Test
    void afterAWaitInVainTheNextChecksOnlyLookWhetherItIsBack() throws Exception {
        LoginGuard guard = guard(Duration.ofSeconds(3));
        assertThrows(NoAnswerException.class, () -> guard.await(new CompletableFuture<>()));

        long start = System.nanoTime();
        assertThrows(NoAnswerException.class, () -> guard.await(new CompletableFuture<>()));
        assertTrue(System.nanoTime() - start < Duration.ofMillis(2900).toNanos(), "waited the full time again");

        // Back: the next answer may take its time again.
        assertEquals("yes", guard.await(CompletableFuture.completedFuture("yes")));
        assertEquals("slow", guard.await(CompletableFuture.supplyAsync(() -> "slow",
                CompletableFuture.delayedExecutor(700, java.util.concurrent.TimeUnit.MILLISECONDS))));
    }

    @Test
    void refuseTurnsThePlayerAwayWithAFriendlyScreenAndOneLineInTheLog() {
        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.REFUSE);
        LoginGuard guard = guard(Duration.ofMillis(100));
        NoAnswerException why = assertThrows(NoAnswerException.class, () -> guard.await(new CompletableFuture<>()));
        AsyncPlayerPreLoginEvent event = login("Steve");

        guard.unchecked(event, "bans", why);

        assertTrue(guard.refusesUnchecked());
        verify(event).disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("Try again"));
        assertEquals(1, log.size());
        assertEquals(Level.WARNING, log.get(0).getLevel());
        assertTrue(log.get(0).getMessage().startsWith("Refused the login of Steve"), log.get(0).getMessage());
        assertEquals(null, log.get(0).getThrown());
    }

    @Test
    void allowLetsThePlayerInAndSaysSoOncePerLogin() {
        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.ALLOW);
        LoginGuard guard = guard(Duration.ofMillis(100));
        NoAnswerException why = assertThrows(NoAnswerException.class, () -> guard.await(new CompletableFuture<>()));
        AsyncPlayerPreLoginEvent event = login("Steve");

        guard.unchecked(event, "bans", why);
        guard.unchecked(event, "temporary whitelist entries", why);
        guard.incomplete(event, "Could not load the nick of Steve - they join without it", why);
        guard.unchecked(login("Alex"), "bans", why);

        assertFalse(guard.refusesUnchecked());
        verify(event, never()).disallow(eq(AsyncPlayerPreLoginEvent.Result.KICK_OTHER), any(Component.class));
        assertEquals(List.of("Let Steve in unchecked", "Let Alex in unchecked"),
                log.stream().map(line -> line.getMessage().substring(0, line.getMessage().indexOf(':'))).toList());
    }
}
