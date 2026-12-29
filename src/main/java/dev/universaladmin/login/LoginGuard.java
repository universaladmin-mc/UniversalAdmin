package dev.universaladmin.login;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

/**
 * For the few checks a player has to wait for the database: the ones at
 * login. Bounds the wait, and applies the server owner's rule
 * ({@code database.when-login-check-fails}) when no answer comes - a login
 * listener that throws has refused nothing, so without this a database
 * hiccup let banned players in. See ADR 0033.
 *
 * <p>Never on the main thread: {@link #await} blocks.
 */
public final class LoginGuard {

    /** As long as the proxy plugins wait. Minecraft itself gives up on a login after 30 seconds, and a login asks several times. */
    private static final Duration PATIENCE = Duration.ofSeconds(5);
    /** After a wait in vain, the next checks only look whether the database is back. */
    private static final Duration SHORT_PATIENCE = Duration.ofMillis(500);
    /** How long after a wait in vain. */
    private static final Duration SILENCE = Duration.ofSeconds(10);

    private final SettingsService settings;
    private final MessageService messages;
    private final Logger logger;
    private final Duration patience;
    private volatile long silentUntil;
    /** Logins with a line in the log already - the other checks of the same login fail for the same reason. */
    private final Set<AsyncPlayerPreLoginEvent> reported =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    public LoginGuard(SettingsService settings, MessageService messages, Logger logger) {
        this(settings, messages, logger, PATIENCE);
    }

    LoginGuard(SettingsService settings, MessageService messages, Logger logger, Duration patience) {
        this.settings = settings;
        this.messages = messages;
        this.logger = logger;
        this.patience = patience;
    }

    /**
     * Waits for {@code answer}, a few seconds at most.
     *
     * @throws NoAnswerException if it failed or did not come in time
     */
    public <T> T await(CompletableFuture<T> answer) throws NoAnswerException {
        boolean silent = System.currentTimeMillis() < silentUntil;
        Duration limit = silent && SHORT_PATIENCE.compareTo(patience) < 0 ? SHORT_PATIENCE : patience;
        try {
            T value = answer.get(limit.toMillis(), TimeUnit.MILLISECONDS);
            silentUntil = 0;
            return value;
        } catch (TimeoutException e) {
            // Only a full wait counts: a database that is merely slow gets its full time again in between.
            if (!silent) {
                silentUntil = System.currentTimeMillis() + SILENCE.toMillis();
            }
            throw new NoAnswerException("no answer within " + (silent ? limit.toMillis() + " ms" : limit.toSeconds() + " seconds"), e);
        } catch (ExecutionException e) {
            throw new NoAnswerException(reason(e.getCause()), e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NoAnswerException("the server is stopping", e);
        }
    }

    /** Whether what cannot be checked is refused. */
    public boolean refusesUnchecked() {
        return settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS) == UncheckedLogin.REFUSE;
    }

    /**
     * {@code check} decides who may join and has no answer: refuses the login
     * or lets it go on, as the server owner chose.
     *
     * @param check what could not be checked, for the log - "bans"
     */
    public void unchecked(AsyncPlayerPreLoginEvent event, String check, NoAnswerException why) {
        boolean refuse = refusesUnchecked();
        if (refuse) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    ComponentMessages.renderScreen(messages.get(MessageKey.of("login.unchecked"))));
        }
        report(event, (refuse ? "Refused the login of " + event.getName() : "Let " + event.getName() + " in unchecked")
                + ": the database could not be asked about " + check + " (" + why.getMessage()
                + "). See database.when-login-check-fails in config.yml.", why);
    }

    /** Something that does not decide who may join could not be loaded - {@code line} says what they join without. */
    public void incomplete(AsyncPlayerPreLoginEvent event, String line, NoAnswerException why) {
        report(event, line + " (" + why.getMessage() + ")", why);
    }

    /** One line per login; the stack trace only for who looks for it. */
    private void report(AsyncPlayerPreLoginEvent event, String line, NoAnswerException why) {
        logger.log(reported.add(event) ? Level.WARNING : Level.FINE, line);
        logger.log(Level.FINE, "Login check of " + event.getName(), why.getCause());
    }

    /** The innermost cause: "[SQLITE_BUSY] The database file is locked", not "Failed to look up ...". */
    private static String reason(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }
}
