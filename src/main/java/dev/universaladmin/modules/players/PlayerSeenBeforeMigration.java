package dev.universaladmin.modules.players;

import dev.universaladmin.module.ModuleId;
import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Adds {@code player_profiles.seen_before}, see
 * {@link PlayerProfile#seenBefore}. {@code NULL} until the player joins a
 * server that knows the column. The first migration of this module in a
 * numbering of its own.
 */
public final class PlayerSeenBeforeMigration implements Migration {

    private static final String MODULE = ModuleId.core("players").toString();

    @Override
    public String namespace() {
        return MODULE;
    }

    @Override
    public int version() {
        return 1;
    }

    @Override
    public String description() {
        return "Add player_profiles.seen_before";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE player_profiles ADD COLUMN seen_before BIGINT");
        }
    }
}
