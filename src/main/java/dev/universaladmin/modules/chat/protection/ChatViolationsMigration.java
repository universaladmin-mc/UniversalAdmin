package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.storage.migration.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Creates {@code ua_chat_violations}, the messages the chat protection reacted to (see ADR 0031). */
public final class ChatViolationsMigration implements Migration {

    @Override
    public int version() {
        return 1031;
    }

    @Override
    public String description() {
        return "Create ua_chat_violations table";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
        String idColumn = sqlite ? "id INTEGER PRIMARY KEY AUTOINCREMENT" : "id BIGINT AUTO_INCREMENT PRIMARY KEY";
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_chat_violations (
                        %s,
                        server VARCHAR(64),
                        player_id VARCHAR(36) NOT NULL,
                        player_name VARCHAR(32) NOT NULL,
                        rule_id VARCHAR(32) NOT NULL,
                        surface VARCHAR(16) NOT NULL,
                        reaction VARCHAR(16) NOT NULL,
                        message VARCHAR(512) NOT NULL,
                        detail VARCHAR(128) NOT NULL,
                        created_at BIGINT NOT NULL
                    )
                    """.formatted(idColumn));
            statement.execute("CREATE INDEX ua_chat_violations_created ON ua_chat_violations (created_at)");
            statement.execute("CREATE INDEX ua_chat_violations_player ON ua_chat_violations (player_id)");
        }
    }
}
