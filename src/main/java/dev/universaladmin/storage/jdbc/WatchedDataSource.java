package dev.universaladmin.storage.jdbc;

import dev.universaladmin.storage.DatabaseOutage;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLTransientConnectionException;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;
import javax.sql.DataSource;

/**
 * The connection pool, telling {@link DatabaseOutage} whether it has
 * connections to give. A pool that got none reports a time-out whatever the
 * reason; here it gets the SQL state for "cannot connect" (08001), unless all
 * its connections are simply in use.
 */
final class WatchedDataSource implements DataSource {

    private static final String CANNOT_CONNECT = "08001";

    private final DataSource pool;
    private final BooleanSupplier exhausted;
    private final DatabaseOutage outage;

    /** @param exhausted whether every connection of the pool is in use right now */
    WatchedDataSource(DataSource pool, BooleanSupplier exhausted, DatabaseOutage outage) {
        this.pool = pool;
        this.exhausted = exhausted;
        this.outage = outage;
    }

    @Override
    public Connection getConnection() throws SQLException {
        Connection connection;
        try {
            connection = pool.getConnection();
        } catch (SQLException e) {
            if (!cannotConnect(e)) {
                throw e;
            }
            outage.lost(e);
            throw DatabaseOutage.isLostConnection(e) ? e
                    : new SQLTransientConnectionException(e.getMessage(), CANNOT_CONNECT, e.getErrorCode(), e);
        }
        outage.answered();
        return connection;
    }

    private boolean cannotConnect(SQLException error) {
        if (DatabaseOutage.isLostConnection(error)) {
            return true;
        }
        // The pool names the reason to one of those who wait for a connection, the others get the time-out alone.
        return error instanceof SQLTransientConnectionException
                && (error.getCause() != null || outage.lasting() || !exhausted.getAsBoolean());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return pool.getConnection(username, password);
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        return type.isInstance(this) ? type.cast(this) : pool.unwrap(type);
    }

    @Override
    public boolean isWrapperFor(Class<?> type) throws SQLException {
        return type.isInstance(this) || pool.isWrapperFor(type);
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return pool.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter writer) throws SQLException {
        pool.setLogWriter(writer);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        pool.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return pool.getLoginTimeout();
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return pool.getParentLogger();
    }
}
