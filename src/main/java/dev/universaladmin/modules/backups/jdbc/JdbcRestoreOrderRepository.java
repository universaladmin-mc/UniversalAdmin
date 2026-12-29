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
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

/** JDBC {@link RestoreOrderRepository} over {@code ua_inventory_restores}; every call runs off the main thread. */
public final class JdbcRestoreOrderRepository implements RestoreOrderRepository {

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
    public CompletableFuture<Boolean> remove(RestoreOrder order) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(
                            "DELETE FROM ua_inventory_restores WHERE player_id = ? AND backup_id = ? AND requested_at = ?")) {
                statement.setString(1, order.playerId().toString());
                statement.setLong(2, order.backupId());
                statement.setLong(3, order.requestedAt().toEpochMilli());
                return statement.executeUpdate() == 1;
            } catch (SQLException e) {
                throw new StorageException("Failed to remove the waiting restore of " + order.playerName(), e);
            }
        });
    }
}
