package dev.universaladmin.modules.notices.jdbc;

import dev.universaladmin.modules.notices.NoticeRecord;
import dev.universaladmin.modules.notices.NoticeRepository;
import dev.universaladmin.notice.NoticeReceipt;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.StorageException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

public final class JdbcNoticeRepository implements NoticeRepository {

    private static final String INSERT =
            "INSERT INTO ua_player_notices (kind, ref_id, player_id, happened_at, seen_at) VALUES (?, ?, ?, ?, ?) ";

    private final DataSource dataSource;
    private final TaskScheduler scheduler;

    public JdbcNoticeRepository(DataSource dataSource, TaskScheduler scheduler) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
    }

    /** What is done with a connection; closed and translated into a {@link StorageException} in one place. */
    private interface Work<T> {
        T on(Connection connection) throws SQLException;
    }

    private <T> CompletableFuture<T> run(String what, Work<T> work) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                return work.on(connection);
            } catch (SQLException e) {
                throw new StorageException("Failed to " + what, e);
            }
        });
    }

    @Override
    public CompletableFuture<Void> add(NoticeRecord notice) {
        return insert(notice, "ON CONFLICT (kind, ref_id) DO NOTHING", "ON DUPLICATE KEY UPDATE kind = kind");
    }

    @Override
    public CompletableFuture<Void> seen(NoticeRecord notice) {
        return insert(notice, "ON CONFLICT (kind, ref_id) DO UPDATE SET seen_at = COALESCE(seen_at, excluded.seen_at)",
                "ON DUPLICATE KEY UPDATE seen_at = COALESCE(seen_at, VALUES(seen_at))");
    }

    private CompletableFuture<Void> insert(NoticeRecord notice, String sqlite, String mysql) {
        return run("save a notice for " + notice.playerId(), connection -> {
            boolean isSqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
            try (PreparedStatement statement = connection.prepareStatement(INSERT + (isSqlite ? sqlite : mysql))) {
                statement.setString(1, notice.kind());
                statement.setLong(2, notice.ref());
                statement.setString(3, notice.playerId().toString());
                statement.setLong(4, notice.happenedAt().toEpochMilli());
                if (notice.receipt().seen()) {
                    statement.setLong(5, notice.receipt().seenAt().toEpochMilli());
                } else {
                    statement.setNull(5, Types.BIGINT);
                }
                statement.executeUpdate();
                return null;
            }
        });
    }

    @Override
    public CompletableFuture<List<NoticeRecord>> findWaiting(UUID playerId, Instant since, int limit) {
        return run("read the notices of " + playerId, connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT * FROM ua_player_notices WHERE player_id = ? AND seen_at IS NULL AND happened_at >= ?
                    ORDER BY happened_at DESC, ref_id DESC LIMIT ?
                    """)) {
                statement.setString(1, playerId.toString());
                statement.setLong(2, since.toEpochMilli());
                statement.setInt(3, limit);
                return read(statement);
            }
        });
    }

    @Override
    public CompletableFuture<List<NoticeRecord>> find(String kind, Collection<Long> refs) {
        if (refs.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }
        return run("read notices", connection -> {
            String places = String.join(", ", Collections.nCopies(refs.size(), "?"));
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM ua_player_notices WHERE kind = ? AND ref_id IN (" + places + ")")) {
                statement.setString(1, kind);
                int index = 2;
                for (long ref : refs) {
                    statement.setLong(index++, ref);
                }
                return read(statement);
            }
        });
    }

    private static List<NoticeRecord> read(PreparedStatement statement) throws SQLException {
        List<NoticeRecord> notices = new ArrayList<>();
        try (ResultSet row = statement.executeQuery()) {
            while (row.next()) {
                notices.add(new NoticeRecord(row.getString("kind"), row.getLong("ref_id"), UUID.fromString(row.getString("player_id")),
                        Instant.ofEpochMilli(row.getLong("happened_at")), new NoticeReceipt(time(row, "seen_at"), time(row, "confirmed_at"))));
            }
        }
        return notices;
    }

    private static Instant time(ResultSet row, String column) throws SQLException {
        long time = row.getLong(column);
        return row.wasNull() ? null : Instant.ofEpochMilli(time);
    }

    @Override
    public CompletableFuture<List<NoticeRecord>> claim(List<NoticeRecord> notices, Instant at) {
        // All or none: one that was marked but not returned would never be shown.
        return run("mark notices as seen", connection -> {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE ua_player_notices SET seen_at = ? WHERE kind = ? AND ref_id = ? AND seen_at IS NULL")) {
                List<NoticeRecord> claimed = new ArrayList<>();
                for (NoticeRecord notice : notices) {
                    statement.setLong(1, at.toEpochMilli());
                    statement.setString(2, notice.kind());
                    statement.setLong(3, notice.ref());
                    if (statement.executeUpdate() == 1) {
                        claimed.add(notice);
                    }
                }
                connection.commit();
                return claimed;
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(autoCommit);
            }
        });
    }

    @Override
    public CompletableFuture<Void> release(List<NoticeRecord> notices, Instant at) {
        return each("release notices", "UPDATE ua_player_notices SET seen_at = NULL WHERE seen_at = ? AND kind = ? AND ref_id = ?", at, notices);
    }

    @Override
    public CompletableFuture<Void> confirm(List<NoticeRecord> notices, Instant at) {
        return each("confirm notices",
                "UPDATE ua_player_notices SET confirmed_at = COALESCE(confirmed_at, ?) WHERE kind = ? AND ref_id = ?", at, notices);
    }

    private CompletableFuture<Void> each(String what, String sql, Instant at, List<NoticeRecord> notices) {
        return run(what, connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (NoticeRecord notice : notices) {
                    statement.setLong(1, at.toEpochMilli());
                    statement.setString(2, notice.kind());
                    statement.setLong(3, notice.ref());
                    statement.executeUpdate();
                }
                return null;
            }
        });
    }

    @Override
    public CompletableFuture<Void> delete(List<NoticeRecord> notices) {
        return run("delete notices", connection -> {
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM ua_player_notices WHERE kind = ? AND ref_id = ?")) {
                for (NoticeRecord notice : notices) {
                    statement.setString(1, notice.kind());
                    statement.setLong(2, notice.ref());
                    statement.executeUpdate();
                }
                return null;
            }
        });
    }

    @Override
    public CompletableFuture<Void> deleteOlderThan(Instant happenedBefore) {
        return run("clean up notices", connection -> {
            try (PreparedStatement statement = connection.prepareStatement("DELETE FROM ua_player_notices WHERE happened_at < ?")) {
                statement.setLong(1, happenedBefore.toEpochMilli());
                statement.executeUpdate();
                return null;
            }
        });
    }
}
