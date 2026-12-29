package dev.universaladmin.modules.backups;

import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Creates {@code ua_inventory_backups}, {@code ua_inventory_restores} and
 * {@code ua_inventory_handouts}.
 *
 * <p>The items are the last two columns: SQLite then reads a row of a list
 * without touching them. On MySQL they are {@code MEDIUMBLOB}s (16 MB - a
 * plain {@code BLOB} ends at 64 KB, which an inventory of filled shulker
 * boxes exceeds), and the table is utf8mb4 whatever the database's default
 * is, because an emoji in a death message must not cost the backup.
 *
 * <p>Can run again after MySQL was cut off in it: everything is only created if it is
 * not there yet. MySQL knows no {@code CREATE INDEX IF NOT EXISTS}, so there
 * the indexes are part of the table.
 */
public final class BackupsMigration implements Migration {

    @Override
    public String namespace() {
        return BackupsModule.ID.toString();
    }

    @Override
    public int version() {
        return 1;
    }

    @Override
    public String description() {
        return "Create ua_inventory_backups, ua_inventory_restores and ua_inventory_handouts tables";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
        String idColumn = sqlite ? "id INTEGER PRIMARY KEY AUTOINCREMENT" : "id BIGINT AUTO_INCREMENT PRIMARY KEY";
        String items = sqlite ? "BLOB" : "MEDIUMBLOB";
        String options = sqlite ? "" : " CHARACTER SET utf8mb4";
        String indexes = sqlite ? "" : """
                ,
                        INDEX ua_inventory_backups_player (player_id, created_at),
                        INDEX ua_inventory_backups_created (created_at)""";
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_inventory_backups (
                        %s,
                        player_id VARCHAR(36) NOT NULL,
                        player_name VARCHAR(64) NOT NULL,
                        cause VARCHAR(16) NOT NULL,
                        created_at BIGINT NOT NULL,
                        server VARCHAR(255),
                        world VARCHAR(255),
                        x DOUBLE,
                        y DOUBLE,
                        z DOUBLE,
                        xp_level INTEGER NOT NULL,
                        xp_progress DOUBLE NOT NULL,
                        health DOUBLE NOT NULL,
                        food INTEGER NOT NULL,
                        game_mode VARCHAR(16),
                        item_count INTEGER NOT NULL,
                        slot_count INTEGER NOT NULL,
                        ender_slots INTEGER NOT NULL,
                        drops VARCHAR(16),
                        death_message VARCHAR(512),
                        killer VARCHAR(255),
                        taken_by VARCHAR(255),
                        restore_count INTEGER NOT NULL DEFAULT 0,
                        restored_at BIGINT,
                        restored_by VARCHAR(255),
                        fingerprint VARCHAR(64) NOT NULL,
                        stored_bytes INTEGER NOT NULL,
                        inventory %s NOT NULL,
                        ender_chest %s NOT NULL%s
                    )%s
                    """.formatted(idColumn, items, items, indexes, options));
            if (sqlite) {
                statement.execute("CREATE INDEX IF NOT EXISTS ua_inventory_backups_player ON ua_inventory_backups (player_id, created_at)");
                statement.execute("CREATE INDEX IF NOT EXISTS ua_inventory_backups_created ON ua_inventory_backups (created_at)");
            }
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_inventory_restores (
                        player_id VARCHAR(36) NOT NULL PRIMARY KEY,
                        player_name VARCHAR(64) NOT NULL,
                        backup_id BIGINT NOT NULL,
                        scope VARCHAR(16) NOT NULL,
                        server VARCHAR(255),
                        requested_by VARCHAR(255) NOT NULL,
                        requested_by_id VARCHAR(36),
                        requested_at BIGINT NOT NULL,
                        running_on VARCHAR(255)
                    )%s
                    """.formatted(options));
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_inventory_handouts (
                        backup_id BIGINT NOT NULL,
                        ender_chest BOOLEAN NOT NULL,
                        slot INTEGER NOT NULL,
                        times INTEGER NOT NULL,
                        given_by VARCHAR(255) NOT NULL,
                        given_at BIGINT NOT NULL,
                        PRIMARY KEY (backup_id, ender_chest, slot)
                    )%s
                    """.formatted(options));
        }
    }
}
