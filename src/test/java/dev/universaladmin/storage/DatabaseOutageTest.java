package dev.universaladmin.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ConnectException;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the log says while the database is gone. */
class DatabaseOutageTest {

    private static final Throwable GONE = new CompletionException(new StorageException("Failed to read the nicks",
            new SQLNonTransientConnectionException("Socket fail to connect to 10.0.0.5:3306.\nSee the documentation", "08000",
                    new ConnectException("Connection refused"))));

    private final Logger plugin = Logger.getAnonymousLogger();
    private final Logger module = Logger.getAnonymousLogger();
    private final List<LogRecord> log = new ArrayList<>();
    private Instant now = Instant.parse("2026-01-01T12:00:00Z");
    private final DatabaseOutage outage = new DatabaseOutage(plugin, new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    });

    @BeforeEach
    void setUp() {
        plugin.setFilter(outage.filter(null));
        module.setFilter(plugin.getFilter());
        for (Logger logger : List.of(plugin, module)) {
            logger.setUseParentHandlers(false);
            logger.addHandler(new Handler() {
                @Override
                public void publish(LogRecord entry) {
                    log.add(entry);
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            });
        }
    }

    private List<String> lines() {
        return log.stream().map(LogRecord::getMessage).toList();
    }

    @Test
    void anOutageIsOneWarningWithTheReasonAndOneLineWhenItIsOver() {
        for (int minute = 0; minute < 3; minute++) {
            module.log(Level.WARNING, "Could not reload the nicks", GONE);
            plugin.log(Level.WARNING, "Could not read the staff ranks.", GONE);
            outage.lost(GONE);
            now = now.plusSeconds(60);
        }

        assertEquals(1, log.size(), lines()::toString);
        LogRecord warning = log.getFirst();
        assertEquals(Level.WARNING, warning.getLevel());
        assertNull(warning.getThrown());
        assertTrue(warning.getMessage().startsWith("The database cannot be reached: Socket fail to connect to 10.0.0.5:3306 - Connection refused. "),
                warning.getMessage());

        outage.answered();
        outage.answered();

        assertEquals(2, log.size(), lines()::toString);
        assertEquals(Level.INFO, log.getLast().getLevel());
        assertEquals("The database answers again, after 180 seconds. What failed meanwhile (6): "
                + "Could not reload the nicks; Could not read the staff ranks.", log.getLast().getMessage());

        outage.lost(GONE);
        assertEquals(3, log.size(), "the next outage is another one");
    }

    /** Whoever hears first that there is no connection has waited for one for ten seconds. */
    @Test
    void theSecondsCountFromTheBeginningOfTheFirstAttempt() {
        now = now.plusSeconds(10);
        outage.lost(GONE, Duration.ofSeconds(10));
        now = now.plusSeconds(2);
        outage.lost(GONE, Duration.ofSeconds(10));
        now = now.plusSeconds(2);
        outage.answered();

        assertEquals("The database answers again, after 14 seconds.", log.getLast().getMessage());
    }

    /** The pool found a connection dead: a setting that does not fit, or the first sign of an outage. */
    @Test
    void aHintIsSaidOnceTheDatabaseIsKnownToAnswer() {
        List<String> said = new ArrayList<>();
        outage.sayUnlessLost(() -> said.add("a hint"));
        now = now.plusMillis(300);
        outage.answered();
        assertEquals(List.of(), said, "a connection right after it is no proof");

        now = now.plusSeconds(1);
        outage.answered();
        outage.answered();
        assertEquals(List.of("a hint"), said);
        assertEquals(List.of(), lines());
    }

    @Test
    void aHintIsNotSaidIfTheDatabaseIsGoneNorAboutTheConnectionsFromBefore() {
        List<String> said = new ArrayList<>();
        outage.sayUnlessLost(() -> said.add("before"));
        outage.lost(GONE);
        outage.sayUnlessLost(() -> said.add("during"));
        now = now.plusSeconds(60);
        outage.answered();
        outage.sayUnlessLost(() -> said.add("right after"));
        now = now.plusSeconds(60);
        outage.answered();
        assertEquals(List.of(), said);

        now = now.plusSeconds(600);
        outage.sayUnlessLost(() -> said.add("later"));
        now = now.plusSeconds(60);
        outage.answered();
        assertEquals(List.of("later"), said, "that one has another reason");
    }

    @Test
    void everyOtherErrorKeepsItsStackTrace() {
        Throwable wrong = new StorageException("Failed to read the nicks", new SQLException("Unknown column 'nick'", "42S22"));
        Throwable locked = new StorageException("Failed to read the nicks", new SQLException("[SQLITE_BUSY] The database file is locked"));
        outage.lost(GONE);
        module.log(Level.WARNING, "Could not reload the nicks", wrong);
        module.log(Level.WARNING, "Could not reload the nicks", locked);

        assertEquals(3, log.size(), lines()::toString);
        assertSame(wrong, log.get(1).getThrown());
        assertSame(locked, log.get(2).getThrown());
    }

    /** That a backup is lost is worth a line of its own, whatever the reason. */
    @Test
    void somethingSevereIsSaidWithoutTheStackTrace() {
        module.log(Level.SEVERE, "The inventory backup of Steve could not be stored", GONE);

        assertEquals(2, log.size(), lines()::toString);
        assertEquals("The inventory backup of Steve could not be stored - the database cannot be reached", log.getLast().getMessage());
        assertNull(log.getLast().getThrown());
    }

    /** The pool hands out a connection that was just in use without a look at it - the database may be gone all the same. */
    @Test
    void aConnectionRightAfterAFailureIsNoProof() {
        outage.lost(GONE);
        now = now.plusMillis(300);
        outage.answered();
        outage.lost(GONE);
        assertEquals(1, log.size(), lines()::toString);

        now = now.plusSeconds(2);
        outage.answered();
        assertEquals("The database answers again, after 2 seconds.", log.getLast().getMessage());
    }

    @Test
    void whoLooksForTheDetailsFindsThem() {
        plugin.setLevel(Level.FINE);

        module.log(Level.WARNING, "Could not reload the nicks", GONE);

        assertSame(GONE, log.getLast().getThrown());
        assertEquals(Level.FINE, log.getLast().getLevel());
    }

    @Test
    void aFilterThatWasThereBeforeStillCounts() {
        module.setFilter(outage.filter(entry -> !entry.getMessage().contains("secret")));

        module.warning("secret");
        module.warning("public");

        assertEquals(List.of("public"), lines());
    }
}
