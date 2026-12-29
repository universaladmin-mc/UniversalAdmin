package dev.universaladmin.storage.jdbc;

import com.zaxxer.hikari.HikariConfig;
import dev.universaladmin.storage.DatabaseOutage;
import java.util.logging.Logger;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/**
 * Brings what the connection pool writes under {@link DatabaseOutage}.
 * HikariCP does not write to the plugin's logger but, through SLF4J, straight
 * to the Log4j of the server, so this is a filter in there, on HikariCP's
 * (relocated) package only. It holds back two messages, everything else
 * passes:
 * <ul>
 *   <li>a connection that broke, with its stack trace: that is the outage;</li>
 *   <li>a connection that was found dead, with the advice to change
 *       {@code maxLifetime}: only said once the database is known to answer.
 *       Then it is what it says it is.</li>
 * </ul>
 *
 * <p>Log4j's core is part of every Paper server, but not of its API.
 * {@link #install} may therefore throw a {@link LinkageError} as well.
 */
final class PoolLog extends AbstractFilter {

    /** The pool's words, checked by the end-to-end tests. If a new version changes them, it is only no longer held back. */
    private static final String DEAD_CONNECTION = "Failed to validate connection";

    private final DatabaseOutage outage;
    private final Logger logger;
    private final org.apache.logging.log4j.core.Logger pool;
    /** Set while a message that was held back is said after all. */
    private final ThreadLocal<Boolean> saying = ThreadLocal.withInitial(() -> false);

    private PoolLog(DatabaseOutage outage, Logger logger, org.apache.logging.log4j.core.Logger pool) {
        this.outage = outage;
        this.logger = logger;
        this.pool = pool;
    }

    /** @param logger the plugin's, for whoever looks for the details */
    static PoolLog install(DatabaseOutage outage, Logger logger) {
        var pool = (org.apache.logging.log4j.core.Logger) LogManager.getLogger(HikariConfig.class.getPackageName());
        PoolLog filter = new PoolLog(outage, logger, pool);
        if (!pool.get().getName().equals(pool.getName())) {
            // The filter needs a setting of its own for this logger. Made by Log4j, that one passes nothing on to the
            // server's log, as it copies this from the root logger, for which it means nothing.
            pool.setAdditive(true);
        }
        pool.addFilter(filter);
        return filter;
    }

    void close() {
        pool.getContext().getConfiguration().getLoggerConfig(pool.getName()).removeFilter(this);
    }

    @Override
    public Result filter(LogEvent event) {
        if (saying.get() || !event.getLevel().isMoreSpecificThan(Level.WARN)) {
            return Result.NEUTRAL;
        }
        String text = event.getMessage().getFormattedMessage();
        if (event.getThrown() != null && DatabaseOutage.isLostConnection(event.getThrown())) {
            outage.lost(event.getThrown());
            logger.log(java.util.logging.Level.FINE, text, event.getThrown());
            return Result.DENY;
        }
        if (text.contains(DEAD_CONNECTION)) {
            String name = event.getLoggerName();
            Level level = event.getLevel();
            outage.sayUnlessLost(() -> say(name, level, text));
            logger.fine(text);
            return Result.DENY;
        }
        return Result.NEUTRAL;
    }

    private void say(String name, Level level, String text) {
        saying.set(true);
        try {
            LogManager.getLogger(name).log(level, text);
        } finally {
            saying.remove();
        }
    }
}
