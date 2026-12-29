package dev.universaladmin.modules.alerts;

import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Creates {@code ua_alerts_off}: one line per alert somebody switched off for themselves. */
public final class AlertsMigration implements Migration {

    @Override
    public int version() {
        return 1;
    }

    @Override
    public String namespace() {
        return AlertsModule.ID.toString();
    }

    @Override
    public String description() {
        return "Create ua_alerts_off";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_alerts_off (
                        player_id VARCHAR(36) NOT NULL,
                        kind VARCHAR(128) NOT NULL,
                        PRIMARY KEY (player_id, kind)
                    )
                    """);
        }
    }
}
