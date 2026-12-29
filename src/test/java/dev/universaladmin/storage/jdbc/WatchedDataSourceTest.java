package dev.universaladmin.storage.jdbc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.universaladmin.storage.DatabaseOutage;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.concurrent.CountDownLatch;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(60)
class WatchedDataSourceTest {

    private static final SQLException TIME_OUT = new SQLTransientConnectionException("Connection is not available, request timed out");

    private final DatabaseOutage outage = mock(DatabaseOutage.class);
    private final DataSource pool = mock(DataSource.class);
    private boolean exhausted;
    private final WatchedDataSource watched = new WatchedDataSource(pool, () -> exhausted, outage);

    /** What the pool really says when nobody listens on the other side. */
    @Test
    void aDatabaseServerThatIsDownIsAnOutage() throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = free.getLocalPort();
        }
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:mariadb://127.0.0.1:" + port + "/universaladmin");
        config.setDriverClassName("org.mariadb.jdbc.Driver");
        config.setConnectionTimeout(1000);
        config.setInitializationFailTimeout(-1);
        try (HikariDataSource down = new HikariDataSource(config)) {
            DataSource real = new WatchedDataSource(down, () -> DataSourceFactory.exhausted(down), new DatabaseOutage(Logger.getAnonymousLogger()));
            SQLException error = assertThrows(SQLException.class, real::getConnection);
            assertTrue(DatabaseOutage.isLostConnection(error), error::toString);
        }
    }

    @Test
    void aPoolWithAllItsConnectionsInUseIsNone() throws SQLException {
        when(pool.getConnection()).thenThrow(TIME_OUT);
        exhausted = true;

        SQLException error = assertThrows(SQLException.class, watched::getConnection);

        assertSame(TIME_OUT, error);
        assertFalse(DatabaseOutage.isLostConnection(error));
        verify(outage, never()).lost(any(), any());
    }

    /** The pool names the reason once, to whoever is first. */
    @Test
    void theOthersWhoWaitHearOfTheOutageToo() throws SQLException {
        when(pool.getConnection()).thenThrow(TIME_OUT);
        when(outage.lasting()).thenReturn(true);
        exhausted = true;

        assertTrue(DatabaseOutage.isLostConnection(assertThrows(SQLException.class, watched::getConnection)));
    }

    @Test
    void aRefusedLoginIsAnOutage() throws SQLException {
        when(pool.getConnection()).thenThrow(new SQLTransientConnectionException("Connection is not available, request timed out", "28000",
                1045, new SQLException("Access denied for user 'ua'", "28000", 1045)));

        SQLException error = assertThrows(SQLException.class, watched::getConnection);

        assertTrue(DatabaseOutage.isLostConnection(error));
        verify(outage).lost(any(), any());
    }

    @Test
    void theOutageBeganWhenTheFirstOneAskedForAConnection() throws SQLException {
        when(pool.getConnection()).thenAnswer(call -> {
            Thread.sleep(50);
            throw new SQLTransientConnectionException("Connection is not available", "08000");
        });

        assertThrows(SQLException.class, watched::getConnection);

        verify(outage).lost(any(), argThat(waited -> waited.toMillis() >= 50));
    }

    /** The doctor asks after five seconds, the pool gives up after ten. */
    @Test
    void theDatabaseIsSilentBeforeAnybodyHasGivenUp() throws Exception {
        CountDownLatch answer = new CountDownLatch(1);
        when(pool.getConnection()).thenAnswer(call -> {
            answer.await();
            return mock(Connection.class);
        });
        assertFalse(watched.silent());

        Thread waiting = Thread.ofPlatform().daemon().start(() -> assertDoesNotThrow(() -> watched.getConnection()));
        assertFalse(watched.silent(), "everybody waits for a moment");
        while (!watched.silent()) {
            Thread.sleep(20);
        }
        exhausted = true;
        assertFalse(watched.silent(), "it is busy, not gone");
        exhausted = false;
        assertTrue(watched.silent());

        answer.countDown();
        waiting.join();
        assertFalse(watched.silent());

        when(outage.lasting()).thenReturn(true);
        assertTrue(watched.silent());
    }

    @Test
    void aConnectionIsAnAnswer() throws SQLException {
        when(pool.getConnection()).thenReturn(mock(Connection.class));

        assertDoesNotThrow(() -> watched.getConnection());

        verify(outage).answered();
    }
}
