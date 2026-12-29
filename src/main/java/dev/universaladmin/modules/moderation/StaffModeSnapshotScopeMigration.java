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
 * <p>What is open in the old table stays there and is given back from there
 * ({@link dev.universaladmin.modules.moderation.jdbc.JdbcStaffModeSnapshotRepository}).
 * Moving it once would not be enough: while the servers of a network are
 * updated one after another, the ones that wait still use the old table.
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
    }
}
