package dev.universaladmin.modules.backups.jdbc;

import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupRepository;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.DeathDrops;
import dev.universaladmin.modules.backups.Handout;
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
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

/** JDBC {@link BackupRepository} over {@code ua_inventory_backups}; every call runs off the main thread. */
public final class JdbcBackupRepository implements BackupRepository {

    /** Everything but the items. */
    private static final String SUMMARY = "id, player_id, player_name, cause, created_at, server, world, x, y, z, "
            + "xp_level, xp_progress, health, food, game_mode, item_count, slot_count, ender_slots, drops, death_message, "
            + "killer, taken_by, restore_count, restored_at, restored_by, "
            + "(SELECT COALESCE(SUM(times), 0) FROM ua_inventory_handouts WHERE backup_id = ua_inventory_backups.id) AS handed_out";
    private static final String NEWEST_FIRST = " ORDER BY created_at DESC, id DESC LIMIT ?";
    private static final String NOT_WAITING = "id NOT IN (SELECT backup_id FROM ua_inventory_restores)";

    /**
     * Rows deleted per step, with a pause before the next one: SQLite has a
     * single connection, and a login must not wait for a large clean-up.
     */
    private static final int DELETE_BATCH = 250;
    private static final long PAUSE_MILLIS = 50;
    /** What a MySQL {@code MEDIUMBLOB} holds, with some room for the rest of the statement. */
    static final long MOST_BYTES = 15L * 1024 * 1024;
    private static final int MAX_MESSAGE = 512;
    private static final int MAX_NAME = 255;

    private final DataSource dataSource;
    private final TaskScheduler scheduler;
    /** {@link #largest()}, once it is known. */
    private volatile long largest;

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
                        death_message, killer, taken_by, fingerprint, stored_bytes, inventory, ender_chest)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
                statement.setLong(23, stored.size());
                statement.setBytes(24, stored.inventory());
                statement.setBytes(25, stored.enderChest());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("the database returned no id");
                    }
                    return new BackupSummary(keys.getLong(1), summary.playerId(), summary.playerName(), summary.cause(),
                            summary.createdAt(), place, vitals, summary.counts(), death, summary.takenBy(), 0, null, null, 0);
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

    /**
     * MySQL takes no statement larger than its {@code max_allowed_packet} -
     * 4 MB before MySQL 8. The driver writes the items into the statement,
     * where some bytes need a second one: a sixteenth is far more than
     * compressed data ever has of those.
     */
    @Override
    public CompletableFuture<Long> largest() {
        if (largest > 0) {
            return CompletableFuture.completedFuture(largest);
        }
        return run("ask how large a backup can be", connection -> {
            long most = MOST_BYTES;
            if (!connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("sqlite")) {
                try (Statement statement = connection.createStatement();
                        ResultSet row = statement.executeQuery("SELECT @@max_allowed_packet")) {
                    if (row.next()) {
                        long packet = row.getLong(1);
                        most = Math.min(most, packet - packet / 16 - 4096);
                    }
                }
            }
            largest = most;
            return most;
        });
    }

    @Override
    public CompletableFuture<Boolean> markRestored(BackupSummary backup, String by, Instant at) {
        return setRestored(backup.id(), backup.restores(), backup.restores() + 1, at, by, backup.handedOut());
    }

    @Override
    public CompletableFuture<Void> unmarkRestored(BackupSummary backup) {
        return setRestored(backup.id(), backup.restores() + 1, backup.restores(), backup.restoredAt(), backup.restoredBy(), null)
                .thenApply(ignored -> null);
    }

    /** @param handedOut how often items of it may have been given out, {@code null} if it does not matter */
    private CompletableFuture<Boolean> setRestored(long id, int expected, int count, Instant at, String by, Integer handedOut) {
        return run("mark backup #" + id + " as restored", connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE ua_inventory_backups SET restore_count = ?, restored_at = ?, restored_by = ?
                    WHERE id = ? AND restore_count = ?
                    """ + (handedOut == null ? "" : " AND (SELECT COALESCE(SUM(times), 0) FROM ua_inventory_handouts WHERE backup_id = ?) = ?"))) {
                statement.setInt(1, count);
                if (at == null) {
                    statement.setNull(2, Types.BIGINT);
                } else {
                    statement.setLong(2, at.toEpochMilli());
                }
                statement.setString(3, clip(by, MAX_NAME));
                statement.setLong(4, id);
                statement.setInt(5, expected);
                if (handedOut != null) {
                    statement.setLong(6, id);
                    statement.setInt(7, handedOut);
                }
                return statement.executeUpdate() == 1;
            }
        });
    }

    @Override
    public CompletableFuture<List<Handout>> handouts(long id) {
        return run("load what was given out of backup #" + id, connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT ender_chest, slot, times, given_by, given_at FROM ua_inventory_handouts WHERE backup_id = ?")) {
                statement.setLong(1, id);
                try (ResultSet rows = statement.executeQuery()) {
                    List<Handout> found = new ArrayList<>();
                    while (rows.next()) {
                        found.add(new Handout(rows.getBoolean("ender_chest"), rows.getInt("slot"), rows.getInt("times"),
                                rows.getString("given_by"), Instant.ofEpochMilli(rows.getLong("given_at"))));
                    }
                    return found;
                }
            }
        });
    }

    @Override
    public CompletableFuture<Boolean> markHandedOut(BackupSummary backup, Handout next, Handout before) {
        return run("note an item given out of backup #" + backup.id(), connection -> {
            if (before != null) {
                return setHandedOut(connection, backup.id(), before.times(), next, backup.restores());
            }
            // Reading the backup in the same statement: whoever restores it in this moment comes before or after, never at once.
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO ua_inventory_handouts (backup_id, ender_chest, slot, times, given_by, given_at)
                    SELECT id, ?, ?, ?, ?, ? FROM ua_inventory_backups WHERE id = ? AND restore_count = ?
                    """)) {
                statement.setBoolean(1, next.enderChest());
                statement.setInt(2, next.slot());
                statement.setInt(3, next.times());
                statement.setString(4, clip(next.by(), MAX_NAME));
                statement.setLong(5, next.at().toEpochMilli());
                statement.setLong(6, backup.id());
                statement.setInt(7, backup.restores());
                return statement.executeUpdate() == 1;
            } catch (SQLException e) {
                // The slot is the primary key: the database itself refuses the second one of two in the same moment.
                if (handedOut(connection, backup.id(), next)) {
                    return false;
                }
                throw e;
            }
        });
    }

    @Override
    public CompletableFuture<Void> unmarkHandedOut(BackupSummary backup, Handout next, Handout before) {
        return run("take back an item given out of backup #" + backup.id(), connection -> {
            if (before != null) {
                setHandedOut(connection, backup.id(), next.times(), before, null);
                return null;
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM ua_inventory_handouts WHERE backup_id = ? AND ender_chest = ? AND slot = ? AND times = ?")) {
                statement.setLong(1, backup.id());
                statement.setBoolean(2, next.enderChest());
                statement.setInt(3, next.slot());
                statement.setInt(4, next.times());
                statement.executeUpdate();
                return null;
            }
        });
    }

    /** @param restores how often the backup may have been restored, {@code null} if it does not matter */
    private static boolean setHandedOut(Connection connection, long id, int expected, Handout to, Integer restores) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE ua_inventory_handouts SET times = ?, given_by = ?, given_at = ?
                WHERE backup_id = ? AND ender_chest = ? AND slot = ? AND times = ?
                """ + (restores == null ? "" : " AND EXISTS (SELECT 1 FROM ua_inventory_backups WHERE id = ? AND restore_count = ?)"))) {
            statement.setInt(1, to.times());
            statement.setString(2, clip(to.by(), MAX_NAME));
            statement.setLong(3, to.at().toEpochMilli());
            statement.setLong(4, id);
            statement.setBoolean(5, to.enderChest());
            statement.setInt(6, to.slot());
            statement.setInt(7, expected);
            if (restores != null) {
                statement.setLong(8, id);
                statement.setInt(9, restores);
            }
            return statement.executeUpdate() == 1;
        }
    }

    private static boolean handedOut(Connection connection, long id, Handout item) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM ua_inventory_handouts WHERE backup_id = ? AND ender_chest = ? AND slot = ?")) {
            statement.setLong(1, id);
            statement.setBoolean(2, item.enderChest());
            statement.setInt(3, item.slot());
            try (ResultSet row = statement.executeQuery()) {
                return row.next();
            }
        }
    }

    @Override
    public CompletableFuture<Integer> prune(UUID playerId, BackupCause cause, int keep, long mostBytes) {
        return run("clean up backups", connection -> {
            List<Long> surplus = ids(connection, "SELECT id FROM ua_inventory_backups WHERE player_id = ? AND cause = ?"
                    + NEWEST_FIRST + " OFFSET ?", statement -> {
                        statement.setString(1, playerId.toString());
                        statement.setString(2, cause.name());
                        statement.setInt(3, DELETE_BATCH);
                        statement.setInt(4, keep);
                    });
            int deleted = delete(connection, surplus);
            return mostBytes <= 0 ? deleted : deleted + delete(connection, tooMuch(connection, playerId, mostBytes));
        });
    }

    /** The oldest backups of a player that do not fit into {@code mostBytes} any more. */
    private static List<Long> tooMuch(Connection connection, UUID playerId, long mostBytes) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, stored_bytes FROM ua_inventory_backups WHERE player_id = ? ORDER BY created_at DESC, id DESC")) {
            statement.setString(1, playerId.toString());
            try (ResultSet rows = statement.executeQuery()) {
                List<Long> ids = new ArrayList<>();
                long bytes = 0;
                boolean newest = true;
                while (rows.next()) {
                    bytes += rows.getLong(2);
                    if (bytes > mostBytes && !newest) {
                        ids.add(rows.getLong(1));
                    }
                    newest = false;
                }
                return ids;
            }
        }
    }

    @Override
    public CompletableFuture<Void> delete(long id) {
        return run("delete backup #" + id, connection -> {
            delete(connection, List.of(id));
            return null;
        });
    }

    @Override
    public CompletableFuture<Integer> deleteOlderThan(Instant limit) {
        return scheduler.supplyAsync(() -> {
            int deleted = 0;
            while (true) {
                int found;
                int removed;
                // A connection of its own for every step - given back during the pause.
                try (Connection connection = dataSource.getConnection()) {
                    List<Long> old = ids(connection, "SELECT id FROM ua_inventory_backups WHERE created_at < ? AND " + NOT_WAITING
                            + " LIMIT ?", statement -> {
                                statement.setLong(1, limit.toEpochMilli());
                                statement.setInt(2, DELETE_BATCH);
                            });
                    found = old.size();
                    removed = delete(connection, old);
                } catch (SQLException e) {
                    throw new StorageException("Failed to clean up old backups", e);
                }
                deleted += removed;
                if (found < DELETE_BATCH || removed == 0 || !pause()) {
                    return deleted;
                }
            }
        });
    }

    /** {@code false} if the server stops - the rest goes next time. */
    private static boolean pause() {
        try {
            Thread.sleep(PAUSE_MILLIS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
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
        int deleted = delete(connection, "DELETE FROM ua_inventory_backups WHERE id IN (" + placeholders + ") AND " + NOT_WAITING, ids);
        delete(connection, "DELETE FROM ua_inventory_handouts WHERE backup_id IN (" + placeholders
                + ") AND NOT EXISTS (SELECT 1 FROM ua_inventory_backups WHERE id = ua_inventory_handouts.backup_id)", ids);
        return deleted;
    }

    private static int delete(Connection connection, String sql, List<Long> ids) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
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
                death, row.getString("taken_by"), row.getInt("restore_count"), restored, row.getString("restored_by"),
                row.getInt("handed_out")));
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
