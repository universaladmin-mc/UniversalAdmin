package dev.universaladmin.modules.reports;

import dev.universaladmin.storage.Migration;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Creates {@code ua_report_comments}, what staff write down while they work on a report. */
public final class ReportCommentsMigration implements Migration {

    @Override
    public int version() {
        return 1021;
    }

    @Override
    public String description() {
        return "Create ua_report_comments table";
    }

    @Override
    public void migrate(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
        String idColumn = sqlite ? "id INTEGER PRIMARY KEY AUTOINCREMENT" : "id BIGINT AUTO_INCREMENT PRIMARY KEY";
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_report_comments (
                        %s,
                        report_id BIGINT NOT NULL,
                        author_id VARCHAR(36),
                        author_name VARCHAR(255) NOT NULL,
                        text VARCHAR(512) NOT NULL,
                        created_at BIGINT NOT NULL
                    )
                    """.formatted(idColumn));
            statement.execute("CREATE INDEX ua_report_comments_report ON ua_report_comments (report_id)");
        }
    }
}
