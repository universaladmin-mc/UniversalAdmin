package dev.universaladmin.modules.moderation;

import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Creates {@code ua_staff_snapshots} - staff-mode snapshots per server
 * ({@code scope}, see {@link dev.universaladmin.network.ScopeKeys}) instead
 * of {@code staff_mode_snapshots}, which held one per player for the whole
 * network: whoever switched servers in staff mode got the other server's
 * inventory back. Version 1020.
 *
 * <p>Open snapshots move over with the {@code local} scope, which every
 * server accepts - which server they belong to was never stored. They are
 * taken out of the old table, so none can be given back twice.
 */
public final class StaffModeSnapshotScopeMigration implements Migration {

    @Override
    public int version() {
        return 1020;
    }

    @Override
    public String description() {
        return "Create ua_staff_snapshots (staff-mode snapshots per server)";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
        String blobColumn = sqlite ? "BLOB" : "MEDIUMBLOB";
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_staff_snapshots (
                        scope VARCHAR(100) NOT NULL,
                        player_id VARCHAR(36) NOT NULL,
                        inventory_data %s NOT NULL,
                        gamemode VARCHAR(16) NOT NULL,
                        exp FLOAT NOT NULL,
                        level INT NOT NULL,
                        allow_flight BOOLEAN NOT NULL,
                        flying BOOLEAN NOT NULL,
                        created_at BIGINT NOT NULL,
                        PRIMARY KEY (scope, player_id)
                    )
                    """.formatted(blobColumn));
        }
        move(connection);
    }

    /** Both halves or none: a snapshot in both tables would be given back twice. */
    private static void move(Connection connection) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO ua_staff_snapshots
                        (scope, player_id, inventory_data, gamemode, exp, level, allow_flight, flying, created_at)
                    SELECT 'local', player_id, inventory_data, gamemode, exp, level, allow_flight, flying, created_at
                    FROM staff_mode_snapshots
                    """);
            statement.executeUpdate("DELETE FROM staff_mode_snapshots");
            connection.commit();
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }
}
