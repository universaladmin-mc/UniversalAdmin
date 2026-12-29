package dev.universaladmin.storage.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import dev.universaladmin.storage.DatabaseOutage;
import java.net.SocketException;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** What the connection pool writes, through the Log4j of the server - with the names and texts of the HikariCP in use. */
class PoolLogTest {

    private static final org.apache.logging.log4j.Logger POOL = LogManager.getLogger("com.zaxxer.hikari.pool.PoolBase");
    private static final org.apache.logging.log4j.Logger CONNECTION = LogManager.getLogger("com.zaxxer.hikari.pool.ProxyConnection");
    private static final String DEAD = "{} - Failed to validate connection {} ({}). Possibly consider using a shorter maxLifetime value.";
    private static final String BROKEN = "{} - Connection {} marked as broken because of SQLSTATE({}), ErrorCode({})";

    private final DatabaseOutage outage = mock(DatabaseOutage.class);
    private final LoggerContext context = (LoggerContext) LogManager.getContext(false);
    private final List<String> log = new ArrayList<>();
    private final AbstractAppender server = new AbstractAppender("server", null, null, true, Property.EMPTY_ARRAY) {
        @Override
        public void append(LogEvent event) {
            log.add(event.getLevel() + " " + event.getLoggerName() + ": " + event.getMessage().getFormattedMessage());
        }
    };
    private final LoggerConfig root = context.getConfiguration().getRootLogger();
    private final boolean additiveBefore = root.isAdditive();
    private Level levelBefore;
    private PoolLog pool;

    @BeforeEach
    void setUp() {
        server.start();
        context.getRootLogger().addAppender(server);
        levelBefore = context.getRootLogger().getLevel();
        // As on a server, whose root logger comes from a file.
        Configurator.setRootLevel(Level.INFO);
        root.setAdditive(false);
        forgetTheSettingOfThePool(); // other tests open a storage, too
        pool = PoolLog.install(outage, Logger.getAnonymousLogger());
    }

    @AfterEach
    void tearDown() {
        pool.close();
        context.getRootLogger().removeAppender(server);
        Configurator.setRootLevel(levelBefore);
        root.setAdditive(additiveBefore);
        forgetTheSettingOfThePool();
    }

    private void forgetTheSettingOfThePool() {
        context.getConfiguration().removeLogger("com.zaxxer.hikari");
        context.updateLoggers();
    }

    @Test
    void aConnectionThatBreaksIsTheOutageAndNotAStackTrace() {
        SQLException gone = new SQLNonTransientConnectionException("(conn=27) Socket error", "08000", new SocketException("Connection reset"));

        CONNECTION.warn(BROKEN, "universaladmin-pool", "a connection", "08000", -1, gone);

        assertEquals(List.of(), log);
        verify(outage).lost(gone);
    }

    @Test
    void theHintAboutMaxLifetimeWaitsUntilItIsKnownToBeOne() {
        POOL.warn(DEAD, "universaladmin-pool", "a connection", "Connection.setNetworkTimeout cannot be called on a closed connection");

        assertEquals(List.of(), log);
        ArgumentCaptor<Runnable> hint = ArgumentCaptor.forClass(Runnable.class);
        verify(outage).sayUnlessLost(hint.capture());
        verify(outage, never()).lost(any());

        hint.getValue().run();
        assertEquals(1, log.size(), log::toString);
        assertTrue(log.getFirst().startsWith("WARN com.zaxxer.hikari.pool.PoolBase: universaladmin-pool - Failed to validate connection a connection "
                + "(Connection.setNetworkTimeout cannot"), log::toString);
    }

    @Test
    void everythingElseIsSaidAsAlways() {
        CONNECTION.warn(BROKEN, "universaladmin-pool", "a connection", "0A000", 7, new SQLException("not supported", "0A000"));
        LogManager.getLogger("com.zaxxer.hikari.pool.HikariPool").warn("{} - Thread starvation or clock leap detected", "universaladmin-pool");
        LogManager.getLogger("org.example.Other").warn(DEAD, "other-pool", "a connection", "closed");

        assertEquals(3, log.size(), log::toString);
        verify(outage, never()).lost(any());
        verify(outage, never()).sayUnlessLost(any());
    }

    @Test
    void whoeverConfiguredThisLoggerOnTheServerKeepsTheirSetting() {
        pool.close();
        LoggerConfig own = new LoggerConfig("com.zaxxer.hikari", Level.ERROR, false);
        forgetTheSettingOfThePool();
        context.getConfiguration().addLogger("com.zaxxer.hikari", own);
        context.updateLoggers();

        pool = PoolLog.install(outage, Logger.getAnonymousLogger());

        assertFalse(own.isAdditive());
        assertEquals(Level.ERROR, POOL.getLevel());
    }

    @Test
    void afterTheEndOfThePluginNothingIsLeft() {
        pool.close();

        POOL.warn(DEAD, "universaladmin-pool", "a connection", "closed");

        assertEquals(1, log.size(), log::toString);
        verify(outage, never()).sayUnlessLost(any());
    }
}
