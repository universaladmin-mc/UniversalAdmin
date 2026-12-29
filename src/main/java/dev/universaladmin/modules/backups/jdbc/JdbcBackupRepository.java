package dev.universaladmin.modules.backups.jdbc;

import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupRepository;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.DeathDrops;
import dev.universaladmin.modules.backups.StoredInventory;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.StorageException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

/** JDBC {@link BackupRepository} over {@code ua_inventory_backups}; every call runs off the main thread. */
public final class JdbcBackupRepository implements BackupRepository {

    /** Everything but the items. */
    private static final String SUMMARY = "id, player_id, player_name, cause, created_at, server, world, x, y, z, "
            + "xp_level, xp_progress, health, food, game_mode, item_count, slot_count, ender_slots, drops, death_message, "
            + "killer, taken_by, restore_count, restored_at, restored_by";
    private static final String NEWEST_FIRST = " ORDER BY created_at DESC, id DESC LIMIT ?";
    private static final String NOT_WAITING = "id NOT IN (SELECT backup_id FROM ua_inventory_restores)";

    /** Rows deleted per statement, so cleaning up a large table never blocks it for long. */
    private static final int DELETE_BATCH = 250;
    private static final int MAX_MESSAGE = 512;
    private static final int MAX_NAME = 255;

    private final DataSource dataSource;
    private final TaskScheduler scheduler;

    public JdbcBackupRepository(DataSource dataSource, TaskScheduler scheduler) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
    }

    @Override
    public CompletableFuture<BackupSummary> insert(BackupSummary summary, String fingerprint, StoredInventory stored) {
        return run("store a backup of " + summary.playerName(), connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO ua_inventory_backups (player_id, player_name, cause, created_at, server, world, x, y, z,
                        xp_level, xp_progress, health, food, game_mode, item_count, slot_count, ender_slots, drops,
                        death_message, killer, taken_by, fingerprint, inventory, ender_chest)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                BackupSummary.Place place = summary.place();
                BackupSummary.Vitals vitals = summary.vitals();
                BackupSummary.Death death = summary.death();
                statement.setString(1, summary.playerId().toString());
                statement.setString(2, clip(summary.playerName(), 64));
                statement.setString(3, summary.cause().name());
                statement.setLong(4, summary.createdAt().toEpochMilli());
                statement.setString(5, clip(place.server(), MAX_NAME));
                statement.setString(6, clip(place.world(), MAX_NAME));
                setDouble(statement, 7, place.x());
                setDouble(statement, 8, place.y());
                setDouble(statement, 9, place.z());
                statement.setInt(10, vitals.level());
                statement.setDouble(11, vitals.progress());
                statement.setDouble(12, vitals.health());
                statement.setInt(13, vitals.food());
                statement.setString(14, vitals.gameMode());
                statement.setInt(15, summary.counts().items());
                statement.setInt(16, summary.counts().slots());
                statement.setInt(17, summary.counts().enderSlots());
                statement.setString(18, death == null || death.drops() == null ? null : death.drops().name());
                statement.setString(19, death == null ? null : clip(death.message(), MAX_MESSAGE));
                statement.setString(20, death == null ? null : clip(death.killer(), MAX_NAME));
                statement.setString(21, clip(summary.takenBy(), MAX_NAME));
                statement.setString(22, fingerprint);
                statement.setBytes(23, stored.inventory());
                statement.setBytes(24, stored.enderChest());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("the database returned no id");
                    }
                    return new BackupSummary(keys.getLong(1), summary.playerId(), summary.playerName(), summary.cause(),
                            summary.createdAt(), place, vitals, summary.counts(), death, summary.takenBy(), 0, null, null);
                }
            }
        });
    }

    @Override
    public CompletableFuture<List<BackupSummary>> find(UUID playerId, BackupCause cause, int limit) {
        List<String> conditions = new ArrayList<>();
        if (playerId != null) {
            conditions.add("player_id = ?");
        }
        if (cause != null) {
            conditions.add("cause = ?");
        }
        String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        return run("list backups", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT " + SUMMARY + " FROM ua_inventory_backups" + where + NEWEST_FIRST)) {
                int index = 1;
                if (playerId != null) {
                    statement.setString(index++, playerId.toString());
                }
                if (cause != null) {
                    statement.setString(index++, cause.name());
                }
                statement.setInt(index, limit);
                try (ResultSet rows = statement.executeQuery()) {
                    List<BackupSummary> found = new ArrayList<>();
                    while (rows.next()) {
                        summary(rows).ifPresent(found::add);
                    }
                    return found;
                }
            }
        });
    }

    @Override
    public CompletableFuture<Optional<BackupSummary>> findById(long id) {
        return run("load backup #" + id, connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT " + SUMMARY + " FROM ua_inventory_backups WHERE id = ?")) {
                statement.setLong(1, id);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next() ? summary(rows) : Optional.empty();
                }
            }
        });
    }

    @Override
    public CompletableFuture<Optional<Newest>> newest(UUID playerId) {
        return run("load the newest backup", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT " + SUMMARY + ", fingerprint FROM ua_inventory_backups WHERE player_id = ?" + NEWEST_FIRST)) {
                statement.setString(1, playerId.toString());
                statement.setInt(2, 1);
                try (ResultSet rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        return Optional.empty();
                    }
                    String fingerprint = rows.getString("fingerprint");
                    return summary(rows).map(summary -> new Newest(summary, fingerprint));
                }
            }
        });
    }

    @Override
    public CompletableFuture<Optional<StoredInventory>> loadItems(long id) {
        return run("load the items of backup #" + id, connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT inventory, ender_chest FROM ua_inventory_backups WHERE id = ?")) {
                statement.setLong(1, id);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next()
                            ? Optional.of(new StoredInventory(rows.getBytes("inventory"), rows.getBytes("ender_chest")))
                            : Optional.empty();
                }
            }
        });
    }

    @Override
    public CompletableFuture<Boolean> markRestored(BackupSummary backup, String by, Instant at) {
        return setRestored(backup.id(), backup.restores(), backup.restores() + 1, at, by);
    }

    @Override
    public CompletableFuture<Void> unmarkRestored(BackupSummary backup) {
        return setRestored(backup.id(), backup.restores() + 1, backup.restores(), backup.restoredAt(), backup.restoredBy())
                .thenApply(ignored -> null);
    }

    private CompletableFuture<Boolean> setRestored(long id, int expected, int count, Instant at, String by) {
        return run("mark backup #" + id + " as restored", connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE ua_inventory_backups SET restore_count = ?, restored_at = ?, restored_by = ?
                    WHERE id = ? AND restore_count = ?
                    """)) {
                statement.setInt(1, count);
                if (at == null) {
                    statement.setNull(2, Types.BIGINT);
                } else {
                    statement.setLong(2, at.toEpochMilli());
                }
                statement.setString(3, clip(by, MAX_NAME));
                statement.setLong(4, id);
                statement.setInt(5, expected);
                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public CompletableFuture<Integer> prune(UUID playerId, BackupCause cause, int keep) {
        return run("clean up backups", connection -> {
            List<Long> surplus = ids(connection, "SELECT id FROM ua_inventory_backups WHERE player_id = ? AND cause = ?"
                    + NEWEST_FIRST + " OFFSET ?", statement -> {
                        statement.setString(1, playerId.toString());
                        statement.setString(2, cause.name());
                        statement.setInt(3, DELETE_BATCH);
                        statement.setInt(4, keep);
                    });
            return delete(connection, surplus);
        });
    }

    @Override
    public CompletableFuture<Integer> deleteOlderThan(Instant limit) {
        return run("clean up old backups", connection -> {
            int deleted = 0;
            while (true) {
                List<Long> old = ids(connection, "SELECT id FROM ua_inventory_backups WHERE created_at < ? AND " + NOT_WAITING
                        + " LIMIT ?", statement -> {
                            statement.setLong(1, limit.toEpochMilli());
                            statement.setInt(2, DELETE_BATCH);
                        });
                int removed = delete(connection, old);
                deleted += removed;
                if (old.size() < DELETE_BATCH || removed == 0) {
                    return deleted;
                }
            }
        });
    }

    private static List<Long> ids(Connection connection, String sql, Binder binder) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet rows = statement.executeQuery()) {
                List<Long> ids = new ArrayList<>();
                while (rows.next()) {
                    ids.add(rows.getLong(1));
                }
                return ids;
            }
        }
    }

    private static int delete(Connection connection, List<Long> ids) throws SQLException {
        if (ids.isEmpty()) {
            return 0;
        }
        String placeholders = String.join(", ", Collections.nCopies(ids.size(), "?"));
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM ua_inventory_backups WHERE id IN (" + placeholders + ") AND " + NOT_WAITING)) {
            for (int i = 0; i < ids.size(); i++) {
                statement.setLong(i + 1, ids.get(i));
            }
            return statement.executeUpdate();
        }
    }

    /** Empty for a cause this version does not know (a newer one wrote it to a shared database). */
    private static Optional<BackupSummary> summary(ResultSet row) throws SQLException {
        Optional<BackupCause> cause = BackupCause.of(row.getString("cause"));
        if (cause.isEmpty()) {
            return Optional.empty();
        }
        String drops = row.getString("drops");
        BackupSummary.Death death = cause.get() != BackupCause.DEATH ? null : new BackupSummary.Death(
                row.getString("death_message"), row.getString("killer"), drops == null ? DeathDrops.DROPPED : DeathDrops.valueOf(drops));
        long restoredAt = row.getLong("restored_at");
        Instant restored = row.wasNull() ? null : Instant.ofEpochMilli(restoredAt);
        return Optional.of(new BackupSummary(
                row.getLong("id"), UUID.fromString(row.getString("player_id")), row.getString("player_name"), cause.get(),
                Instant.ofEpochMilli(row.getLong("created_at")),
                new BackupSummary.Place(row.getString("server"), row.getString("world"),
                        nullableDouble(row, "x"), nullableDouble(row, "y"), nullableDouble(row, "z")),
                new BackupSummary.Vitals(row.getInt("xp_level"), (float) row.getDouble("xp_progress"), row.getDouble("health"),
                        row.getInt("food"), row.getString("game_mode")),
                new BackupSummary.Counts(row.getInt("item_count"), row.getInt("slot_count"), row.getInt("ender_slots")),
                death, row.getString("taken_by"), row.getInt("restore_count"), restored, row.getString("restored_by")));
    }

    private static Double nullableDouble(ResultSet row, String column) throws SQLException {
        double value = row.getDouble(column);
        return row.wasNull() ? null : value;
    }

    private static void setDouble(PreparedStatement statement, int index, Double value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.DOUBLE);
        } else {
            statement.setDouble(index, value);
        }
    }

    /** {@code text} cut to what its column holds, never in the middle of an emoji. */
    private static String clip(String text, int length) {
        if (text == null || text.length() <= length) {
            return text;
        }
        return text.substring(0, Character.isHighSurrogate(text.charAt(length - 1)) ? length - 1 : length);
    }

    private <T> CompletableFuture<T> run(String what, Work<T> work) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                return work.execute(connection);
            } catch (SQLException e) {
                throw new StorageException("Failed to " + what, e);
            }
        });
    }

    @FunctionalInterface
    private interface Work<T> {
        T execute(Connection connection) throws SQLException;
    }

    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement statement) throws SQLException;
    }
}
