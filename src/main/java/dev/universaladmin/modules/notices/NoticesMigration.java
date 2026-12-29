package dev.universaladmin.modules.notices;

import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

/**
 * Creates {@code ua_player_notices}: what waits for a player, and what they
 * have seen. It starts out empty on purpose - nobody is told about warnings
 * from before the update - and holds no texts, only what they are about.
 */
public final class NoticesMigration implements Migration {

    @Override
    public int version() {
        return 1;
    }

    @Override
    public String namespace() {
        return NoticesModule.ID.toString();
    }

    @Override
    public String description() {
        return "Create ua_player_notices";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("sqlite");
        // MySQL knows no CREATE INDEX IF NOT EXISTS: there, table and index are one statement, so that
        // a migration that was interrupted can simply run again. Asked once for every player who joins.
        String index = sqlite ? "" : ", INDEX idx_player_notices_player (player_id)";
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_player_notices (
                        kind VARCHAR(32) NOT NULL,
                        ref_id BIGINT NOT NULL,
                        player_id VARCHAR(36) NOT NULL,
                        happened_at BIGINT NOT NULL,
                        seen_at BIGINT,
                        confirmed_at BIGINT,
                        PRIMARY KEY (kind, ref_id)%s
                    )
                    """.formatted(index));
            if (sqlite) {
                statement.execute("CREATE INDEX IF NOT EXISTS idx_player_notices_player ON ua_player_notices (player_id)");
            }
        }
    }
}
