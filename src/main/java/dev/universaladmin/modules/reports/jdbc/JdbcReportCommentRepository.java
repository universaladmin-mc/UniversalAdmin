package dev.universaladmin.modules.reports.jdbc;

import dev.universaladmin.modules.reports.ReportComment;
import dev.universaladmin.modules.reports.ReportCommentRepository;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.StorageException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

/** {@link ReportCommentRepository} over {@code ua_report_comments}. */
public final class JdbcReportCommentRepository implements ReportCommentRepository {

    private final DataSource dataSource;
    private final TaskScheduler scheduler;

    public JdbcReportCommentRepository(DataSource dataSource, TaskScheduler scheduler) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
    }

    @Override
    public CompletableFuture<Void> add(ReportComment comment) {
        return scheduler.runAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(
                            "INSERT INTO ua_report_comments (report_id, author_id, author_name, text, created_at) VALUES (?, ?, ?, ?, ?)")) {
                statement.setLong(1, comment.reportId());
                statement.setString(2, comment.authorId() == null ? null : comment.authorId().toString());
                statement.setString(3, comment.authorName());
                statement.setString(4, comment.text());
                statement.setLong(5, comment.createdAt().toEpochMilli());
                statement.executeUpdate();
            } catch (SQLException e) {
                throw new StorageException("Failed to save a comment on report " + comment.reportId(), e);
            }
        });
    }

    @Override
    public CompletableFuture<List<ReportComment>> of(long reportId) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(
                            "SELECT * FROM ua_report_comments WHERE report_id = ? ORDER BY created_at, id")) {
                statement.setLong(1, reportId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<ReportComment> comments = new ArrayList<>();
                    while (resultSet.next()) {
                        String authorId = resultSet.getString("author_id");
                        comments.add(new ReportComment(resultSet.getLong("id"), reportId, authorId == null ? null : UUID.fromString(authorId),
                                resultSet.getString("author_name"), resultSet.getString("text"), Instant.ofEpochMilli(resultSet.getLong("created_at"))));
                    }
                    return comments;
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to read the comments on report " + reportId, e);
            }
        });
    }
}
