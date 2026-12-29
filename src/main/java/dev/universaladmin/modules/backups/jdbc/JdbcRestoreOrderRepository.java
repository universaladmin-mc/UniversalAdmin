package dev.universaladmin.modules.backups.jdbc;

import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreOrderRepository;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.StorageException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

/** JDBC {@link RestoreOrderRepository} over {@code ua_inventory_restores}; every call runs off the main thread. */
public final class JdbcRestoreOrderRepository implements RestoreOrderRepository {

    /** Exactly this one, not a later one for the same player. */
    private static final String THIS_ORDER = "player_id = ? AND backup_id = ? AND requested_at = ?";

    private final DataSource dataSource;
    private final TaskScheduler scheduler;

    public JdbcRestoreOrderRepository(DataSource dataSource, TaskScheduler scheduler) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
    }

    @Override
    public CompletableFuture<Boolean> add(RestoreOrder order) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                try {
                    insert(connection, order);
                    return true;
                } catch (SQLException e) {
                    // The player is the primary key: a second order is refused by the database itself,
                    // also when two servers try in the same moment.
                    if (load(connection, order.playerId()).isPresent()) {
                        return false;
                    }
                    throw e;
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to store the restore for " + order.playerName(), e);
            }
        });
    }

    private static void insert(Connection connection, RestoreOrder order) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO ua_inventory_restores
                    (player_id, player_name, backup_id, scope, server, requested_by, requested_by_id, requested_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setString(1, order.playerId().toString());
            statement.setString(2, order.playerName());
            statement.setLong(3, order.backupId());
            statement.setString(4, order.scope().name());
            statement.setString(5, order.server());
            statement.setString(6, order.requestedBy());
            statement.setString(7, order.requestedById() == null ? null : order.requestedById().toString());
            statement.setLong(8, order.requestedAt().toEpochMilli());
            statement.executeUpdate();
        }
    }

    @Override
    public CompletableFuture<Optional<RestoreOrder>> find(UUID playerId) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                return load(connection, playerId);
            } catch (SQLException e) {
                throw new StorageException("Failed to load the waiting restore of " + playerId, e);
            }
        });
    }

    private static Optional<RestoreOrder> load(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM ua_inventory_restores WHERE player_id = ?")) {
            statement.setString(1, playerId.toString());
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                String requestedById = row.getString("requested_by_id");
                return Optional.of(new RestoreOrder(
                        playerId, row.getString("player_name"), row.getLong("backup_id"),
                        RestoreScope.valueOf(row.getString("scope")), row.getString("server"), row.getString("requested_by"),
                        requestedById == null ? null : UUID.fromString(requestedById),
                        Instant.ofEpochMilli(row.getLong("requested_at"))));
            }
        }
    }

    @Override
    public CompletableFuture<Boolean> claim(RestoreOrder order, String server) {
        return run("claim the waiting restore of " + order.playerName(), connection -> update(connection,
                "UPDATE ua_inventory_restores SET running_on = ? WHERE " + THIS_ORDER + " AND (running_on IS NULL OR running_on = ?)",
                statement -> {
                    statement.setString(1, server);
                    bind(statement, 2, order);
                    statement.setString(5, server);
                }));
    }

    @Override
    public CompletableFuture<Void> release(RestoreOrder order, String server) {
        return run("release the waiting restore of " + order.playerName(), connection -> {
            update(connection, "UPDATE ua_inventory_restores SET running_on = NULL WHERE " + THIS_ORDER + " AND running_on = ?", statement -> {
                bind(statement, 1, order);
                statement.setString(4, server);
            });
            return null;
        });
    }

    @Override
    public CompletableFuture<Void> releaseAll(String server) {
        return run("release the waiting restores of " + server, connection -> {
            update(connection, "UPDATE ua_inventory_restores SET running_on = NULL WHERE running_on = ?",
                    statement -> statement.setString(1, server));
            return null;
        });
    }

    @Override
    public CompletableFuture<Boolean> remove(RestoreOrder order, Set<String> others) {
        List<String> busy = List.copyOf(others);
        String free = busy.isEmpty() ? ""
                : " AND (running_on IS NULL OR running_on NOT IN (" + String.join(", ", Collections.nCopies(busy.size(), "?")) + "))";
        return run("remove the waiting restore of " + order.playerName(), connection -> update(connection,
                "DELETE FROM ua_inventory_restores WHERE " + THIS_ORDER + free, statement -> {
                    bind(statement, 1, order);
                    for (int i = 0; i < busy.size(); i++) {
                        statement.setString(4 + i, busy.get(i));
                    }
                }));
    }

    @Override
    public CompletableFuture<Boolean> finish(RestoreOrder order, Instant at) {
        return run("finish the waiting restore of " + order.playerName(), connection -> {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                boolean mine = update(connection, "DELETE FROM ua_inventory_restores WHERE " + THIS_ORDER,
                        statement -> bind(statement, 1, order));
                if (mine) {
                    update(connection, """
                            UPDATE ua_inventory_backups SET restore_count = restore_count + 1, restored_at = ?, restored_by = ?
                            WHERE id = ?
                            """, statement -> {
                                statement.setLong(1, at.toEpochMilli());
                                statement.setString(2, order.requestedBy());
                                statement.setLong(3, order.backupId());
                            });
                }
                connection.commit();
                return mine;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(autoCommit);
            }
        });
    }

    private static void bind(PreparedStatement statement, int first, RestoreOrder order) throws SQLException {
        statement.setString(first, order.playerId().toString());
        statement.setLong(first + 1, order.backupId());
        statement.setLong(first + 2, order.requestedAt().toEpochMilli());
    }

    private static boolean update(Connection connection, String sql, Binder binder) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            return statement.executeUpdate() == 1;
        }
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
