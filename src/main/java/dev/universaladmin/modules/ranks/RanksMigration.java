package dev.universaladmin.modules.ranks;

import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Creates {@code ua_staff_ranks}: what each member of the staff was when a
 * server last saw them - one row per server, because permissions and
 * operators can differ between the servers of a network.
 */
public final class RanksMigration implements Migration {

    @Override
    public int version() {
        return 1;
    }

    @Override
    public String namespace() {
        return RanksModule.ID.toString();
    }

    @Override
    public String description() {
        return "Create ua_staff_ranks";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_staff_ranks (
                        player_id VARCHAR(36) NOT NULL,
                        server VARCHAR(128) NOT NULL,
                        name VARCHAR(64) NOT NULL,
                        standing VARCHAR(32) NOT NULL,
                        known_since BIGINT NOT NULL,
                        confirmed_at BIGINT NOT NULL,
                        PRIMARY KEY (player_id, server)
                    )
                    """);
        }
    }
}
