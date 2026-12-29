package dev.universaladmin.modules.moderation.punishmentnotes;

import dev.universaladmin.module.ModuleId;
import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

/**
 * Creates {@code ua_punishment_notes} - see {@link PunishmentNote} and ADR
 * 0040. The first migration of this module in a numbering of its own. On
 * MySQL the table is utf8mb4 whatever the database's default is, because
 * people write emojis, and its index is part of the table: there is no
 * {@code CREATE INDEX IF NOT EXISTS} there, and a migration that was cut off
 * has to be able to run again.
 */
public final class PunishmentNotesMigration implements Migration {

    private static final String MODULE = ModuleId.core("moderation").toString();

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
        return "Create ua_punishment_notes table";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("sqlite");
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_punishment_notes (
                        %s,
                        punishment_id BIGINT NOT NULL,
                        author_id VARCHAR(36),
                        author_name VARCHAR(255) NOT NULL,
                        note VARCHAR(512) NOT NULL,
                        created_at BIGINT NOT NULL%s
                    )%s
                    """.formatted(sqlite ? "id INTEGER PRIMARY KEY AUTOINCREMENT" : "id BIGINT AUTO_INCREMENT PRIMARY KEY",
                    sqlite ? "" : ", INDEX ua_punishment_notes_punishment (punishment_id)", sqlite ? "" : " CHARACTER SET utf8mb4"));
            if (sqlite) {
                statement.execute("CREATE INDEX IF NOT EXISTS ua_punishment_notes_punishment ON ua_punishment_notes (punishment_id)");
            }
        }
    }
}
