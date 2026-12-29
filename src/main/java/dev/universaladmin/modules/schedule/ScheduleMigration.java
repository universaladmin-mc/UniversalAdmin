package dev.universaladmin.modules.schedule;

import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Creates {@code ua_schedule_tasks} and {@code ua_schedule_state}. The state
 * has one row per task and server: a network-wide task is run by every server
 * on its own. Numbered on its own from 1, so if it fails, only the schedule
 * is missing.
 */
public final class ScheduleMigration implements Migration {

    @Override
    public String namespace() {
        return ScheduleModule.ID.toString();
    }

    @Override
    public int version() {
        return 1;
    }

    @Override
    public String description() {
        return "Create ua_schedule_tasks and ua_schedule_state (schedule)";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
        String idColumn = sqlite ? "id INTEGER PRIMARY KEY AUTOINCREMENT" : "id BIGINT AUTO_INCREMENT PRIMARY KEY";
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_schedule_tasks (
                        %s,
                        name VARCHAR(64) NOT NULL,
                        server VARCHAR(64),
                        enabled BOOLEAN NOT NULL,
                        time_plan VARCHAR(255) NOT NULL,
                        task_kind VARCHAR(128) NOT NULL,
                        task_options TEXT NOT NULL,
                        created_by VARCHAR(255),
                        created_at BIGINT NOT NULL,
                        updated_at BIGINT NOT NULL
                    )
                    """.formatted(idColumn));
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_schedule_state (
                        task_id BIGINT NOT NULL,
                        server_key VARCHAR(80) NOT NULL,
                        time_plan VARCHAR(255),
                        last_planned BIGINT,
                        skip_until BIGINT,
                        deferred_until BIGINT,
                        last_run BIGINT,
                        last_status VARCHAR(16),
                        last_result TEXT,
                        recent_runs TEXT,
                        task_memory INTEGER NOT NULL,
                        PRIMARY KEY (task_id, server_key)
                    )
                    """);
        }
    }
}
