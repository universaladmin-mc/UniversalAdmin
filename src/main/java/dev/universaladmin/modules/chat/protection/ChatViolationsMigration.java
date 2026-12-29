package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.module.ModuleId;
import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

/**
 * Creates {@code ua_chat_violations}, the messages the chat protection
 * reacted to (see ADR 0031). Numbered apart from the other modules: if it
 * fails, only this one goes without its table. On MySQL the table is utf8mb4
 * whatever the database's default is: people write emojis.
 */
public final class ChatViolationsMigration implements Migration {

    private static final String MODULE = ModuleId.core("chat").toString();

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
        return "Create ua_chat_violations table";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("sqlite");
        String idColumn = sqlite ? "id INTEGER PRIMARY KEY AUTOINCREMENT" : "id BIGINT AUTO_INCREMENT PRIMARY KEY";
        // MySQL knows no CREATE INDEX IF NOT EXISTS: there, table and indexes are one statement, so that
        // a migration that was interrupted can simply run again.
        String indexes = sqlite ? "" : ", INDEX ua_chat_violations_created (created_at), INDEX ua_chat_violations_player (player_id)";
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_chat_violations (
                        %s,
                        server VARCHAR(64),
                        player_id VARCHAR(36) NOT NULL,
                        player_name VARCHAR(32) NOT NULL,
                        shown_name VARCHAR(32) NOT NULL,
                        rule_id VARCHAR(32) NOT NULL,
                        surface VARCHAR(16) NOT NULL,
                        reaction VARCHAR(16) NOT NULL,
                        message VARCHAR(512) NOT NULL,
                        detail VARCHAR(128) NOT NULL,
                        created_at BIGINT NOT NULL%s
                    )%s
                    """.formatted(idColumn, indexes, sqlite ? "" : " CHARACTER SET utf8mb4"));
            if (sqlite) {
                statement.execute("CREATE INDEX IF NOT EXISTS ua_chat_violations_created ON ua_chat_violations (created_at)");
                statement.execute("CREATE INDEX IF NOT EXISTS ua_chat_violations_player ON ua_chat_violations (player_id)");
            }
        }
    }
}
