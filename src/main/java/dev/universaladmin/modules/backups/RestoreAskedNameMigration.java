package dev.universaladmin.modules.backups;

import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Adds {@code ua_inventory_restores.asked_as}, the name the player had for
 * whoever ordered the restore: the answer that comes later must not tell them
 * another one. {@code NULL} for the orders from before.
 */
public final class RestoreAskedNameMigration implements Migration {

    @Override
    public String namespace() {
        return BackupsModule.ID.toString();
    }

    @Override
    public int version() {
        return 2;
    }

    @Override
    public String description() {
        return "Add ua_inventory_restores.asked_as";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE ua_inventory_restores ADD COLUMN asked_as VARCHAR(64)");
        }
    }
}
