package dev.universaladmin.storage;

import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLRecoverableException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.logging.Filter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Says once that the database is gone, with the reason, and once that it is
 * back - for the whole plugin. Every module that reads or saves something
 * notices an outage, and each for itself would write the same stack trace
 * again and again.
 *
 * <p>Nobody has to think of it: the connection pool reports whether it has
 * connections to give ({@link #lost}, {@link #answered}), and {@link #filter}
 * keeps back what is logged about a lost connection meanwhile. A module logs
 * the failure of its own work as always, with the exception. Any other error
 * stays in the log as it is.
 */
public final class DatabaseOutage {

    /**
     * For half a second the pool hands out a connection unchecked that was
     * just in use, although the database is gone.
     */
    private static final Duration UNCERTAIN = Duration.ofSeconds(1);
    /** How many different messages are named when the outage is over. */
    private static final int NAMED = 8;

    private final Logger logger;
    private final Clock clock;
    private final Set<String> failures = new LinkedHashSet<>();
    private int keptBack;
    private Instant lastFailure;
    /** {@code null} while the database answers. */
    private volatile Instant since;

    public DatabaseOutage(Logger logger) {
        this(logger, Clock.systemUTC());
    }

    DatabaseOutage(Logger logger, Clock clock) {
        this.logger = logger;
        this.clock = clock;
    }

    /** Whether the database was gone when it was last asked. */
    public boolean lasting() {
        return since != null;
    }

    /** The database cannot be reached because of {@code error}. */
    public void lost(Throwable error) {
        synchronized (this) {
            lastFailure = clock.instant();
            if (since != null) {
                return;
            }
            since = lastFailure;
        }
        logger.warning("The database cannot be reached: " + reason(error) + ". Until it can, nothing is read or saved, and in network "
                + "mode the other servers see this one as offline. Errors with this cause are not logged one by one - a line "
                + "follows as soon as the database answers again.");
    }

    /** The database has given a connection. */
    public void answered() {
        if (since == null) {
            return;
        }
        String line;
        synchronized (this) {
            Instant now = clock.instant();
            if (since == null || now.isBefore(lastFailure.plus(UNCERTAIN))) {
                return;
            }
            line = "The database answers again, after " + Math.max(1, Duration.between(since, now).toSeconds()) + " seconds." + summary();
            since = null;
            keptBack = 0;
            failures.clear();
        }
        logger.info(line);
    }

    private String summary() {
        if (keptBack == 0) {
            return "";
        }
        return " What failed meanwhile (" + keptBack + "): "
                + failures.stream().limit(NAMED).collect(Collectors.joining("; ", "", failures.size() > NAMED ? "; ..." : "."));
    }

    /**
     * Whether {@code error} means that there is no connection to the
     * database - and not that the database refused something.
     */
    public static boolean isLostConnection(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLNonTransientConnectionException || cause instanceof SQLRecoverableException
                    || cause instanceof SQLException sql && sql.getSQLState() != null && sql.getSQLState().startsWith("08")) {
                return true;
            }
        }
        return false;
    }

    /**
     * For the logger of the plugin and of every module: a warning about a
     * lost connection goes to {@link Level#FINE} and is counted. Something
     * severe is said even then, without the stack trace.
     *
     * @param before the filter the logger had, {@code null} for none
     */
    public Filter filter(Filter before) {
        return entry -> (entry.getThrown() == null || !isLostConnection(entry.getThrown()) || lostWith(entry))
                && (before == null || before.isLoggable(entry));
    }

    /** @return whether {@code entry} is logged all the same */
    private boolean lostWith(LogRecord entry) {
        lost(entry.getThrown());
        if (entry.getLevel().intValue() > Level.WARNING.intValue()) {
            entry.setMessage(entry.getMessage() + " - the database cannot be reached");
            entry.setThrown(null);
            return true;
        }
        if (entry.getLevel().intValue() == Level.WARNING.intValue()) {
            synchronized (this) {
                keptBack++;
                if (failures.size() <= NAMED) {
                    failures.add(entry.getMessage());
                }
            }
            entry.setLevel(Level.FINE);
        }
        return logger.isLoggable(entry.getLevel());
    }

    /**
     * What the driver says and why - "Socket fail to connect to 10.0.0.5:3306
     * - Connection refused" - without the pool's message around it.
     */
    private static String reason(Throwable error) {
        Throwable driver = error;
        Throwable innermost = error;
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            driver = cause instanceof SQLException ? cause : driver;
            innermost = cause;
        }
        String said = text(driver);
        return said.contains(text(innermost)) ? said : said + " - " + text(innermost);
    }

    /** One line, without the full stop. */
    private static String text(Throwable error) {
        String line = error.getMessage() == null ? "" : error.getMessage().lines().findFirst().orElse("").strip();
        return line.isEmpty() ? error.getClass().getSimpleName() : line.endsWith(".") ? line.substring(0, line.length() - 1) : line;
    }
}
