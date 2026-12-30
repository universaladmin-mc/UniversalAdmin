package dev.universaladmin.storage.jdbc;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Several statements as one transaction, for repositories that have the
 * {@link Connection} already or want to know which {@link SQLException} it
 * was. Otherwise see {@link dev.universaladmin.storage.Transactions}.
 */
public final class AllOrNothing {

    private AllOrNothing() {
    }

    public static <T> T run(Connection connection, Work<T> work) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        T result;
        try {
            result = work.run();
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            // On a lost connection this fails as well, and only with "Connection is closed": the reason is the first one.
            try {
                connection.rollback();
                connection.setAutoCommit(autoCommit);
            } catch (SQLException more) {
                e.addSuppressed(more);
            }
            throw e;
        }
        connection.setAutoCommit(autoCommit);
        return result;
    }

    @FunctionalInterface
    public interface Work<T> {
        T run() throws SQLException;
    }
}
