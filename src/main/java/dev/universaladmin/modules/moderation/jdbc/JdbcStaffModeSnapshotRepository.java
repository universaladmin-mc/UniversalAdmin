package dev.universaladmin.modules.moderation.jdbc;

import dev.universaladmin.modules.moderation.StaffModeSnapshot;
import dev.universaladmin.modules.moderation.StaffModeSnapshotRepository;
import dev.universaladmin.network.ScopeKeys;
import dev.universaladmin.scheduler.TaskScheduler;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.bukkit.GameMode;

/**
 * {@code ua_staff_snapshots} rows of this server. The scope is asked for on
 * every call: an unnamed network server's own key changes once the proxy
 * tells its real name. A {@code local} row counts here as well - from before
 * network mode was switched on.
 *
 * <p>So does one in {@code staff_mode_snapshots}, the table up to 1.10, which
 * never says whose server it is from. Nothing is written there any more, but a
 * server of the network that still runs 1.10 does, and its staff must find
 * their inventory after its update.
 */
public final class JdbcStaffModeSnapshotRepository implements StaffModeSnapshotRepository {

    private static final String COLUMNS =
            "player_id, inventory_data, gamemode, exp, level, allow_flight, flying, created_at";

    private final DataSource dataSource;
    private final TaskScheduler scheduler;
    private final Supplier<String> scope;

    public JdbcStaffModeSnapshotRepository(DataSource dataSource, TaskScheduler scheduler, Supplier<String> scope) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
        this.scope = scope;
    }

    @Override
    public CompletableFuture<Optional<StaffModeSnapshot>> findById(UUID id) {
        String key = scope.get();
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement("""
                            SELECT %1$s, CASE WHEN scope = ? THEN 0 ELSE 1 END AS preference
                            FROM ua_staff_snapshots WHERE player_id = ? AND scope IN (?, ?)
                            UNION ALL
                            SELECT %1$s, 2 AS preference FROM staff_mode_snapshots WHERE player_id = ?
                            ORDER BY preference
                            """.formatted(COLUMNS))) {
                statement.setString(1, key);
                statement.setString(2, id.toString());
                statement.setString(3, key);
                statement.setString(4, ScopeKeys.LOCAL);
                statement.setString(5, id.toString());
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next() ? Optional.of(map(resultSet)) : Optional.empty();
                }
            } catch (SQLException e) {
                throw new StaffModeStorageException("Failed to load staff-mode snapshot for " + id, e);
            }
        });
    }

    @Override
    public CompletableFuture<List<StaffModeSnapshot>> findAll() {
        String key = scope.get();
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement("""
                            SELECT %1$s FROM ua_staff_snapshots WHERE scope IN (?, ?)
                            UNION ALL
                            SELECT %1$s FROM staff_mode_snapshots
                            """.formatted(COLUMNS))) {
                statement.setString(1, key);
                statement.setString(2, ScopeKeys.LOCAL);
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<StaffModeSnapshot> snapshots = new ArrayList<>();
                    while (resultSet.next()) {
                        snapshots.add(map(resultSet));
                    }
                    return snapshots;
                }
            } catch (SQLException e) {
                throw new StaffModeStorageException("Failed to load staff-mode snapshots", e);
            }
        });
    }

    /** Always an insert in practice - {@code StaffModeService#enter} only calls this after confirming no row exists. */
    @Override
    public CompletableFuture<StaffModeSnapshot> save(StaffModeSnapshot entity) {
        String key = scope.get();
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(upsertSql(connection))) {
                statement.setString(1, key);
                statement.setString(2, entity.playerId().toString());
                statement.setBytes(3, entity.inventoryData());
                statement.setString(4, entity.gameMode().name());
                statement.setFloat(5, entity.experience());
                statement.setInt(6, entity.level());
                statement.setBoolean(7, entity.allowFlight());
                statement.setBoolean(8, entity.flying());
                statement.setLong(9, entity.createdAt().toEpochMilli());
                statement.executeUpdate();
                return entity;
            } catch (SQLException e) {
                throw new StaffModeStorageException("Failed to save staff-mode snapshot for " + entity.playerId(), e);
            }
        });
    }

    private static String upsertSql(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
        if (sqlite) {
            return """
                    INSERT INTO ua_staff_snapshots
                        (scope, player_id, inventory_data, gamemode, exp, level, allow_flight, flying, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (scope, player_id) DO UPDATE SET
                        inventory_data = excluded.inventory_data, gamemode = excluded.gamemode,
                        exp = excluded.exp, level = excluded.level, allow_flight = excluded.allow_flight,
                        flying = excluded.flying, created_at = excluded.created_at
                    """;
        }
        return """
                INSERT INTO ua_staff_snapshots
                    (scope, player_id, inventory_data, gamemode, exp, level, allow_flight, flying, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    inventory_data = VALUES(inventory_data), gamemode = VALUES(gamemode),
                    exp = VALUES(exp), level = VALUES(level), allow_flight = VALUES(allow_flight),
                    flying = VALUES(flying), created_at = VALUES(created_at)
                """;
    }

    /** Without the scope - the player and the creation time tell it apart, and the scope may have changed since it was saved. */
    @Override
    public CompletableFuture<Void> delete(StaffModeSnapshot snapshot) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                for (String table : List.of("ua_staff_snapshots", "staff_mode_snapshots")) {
                    try (PreparedStatement statement = connection.prepareStatement(
                            "DELETE FROM " + table + " WHERE player_id = ? AND created_at = ?")) {
                        statement.setString(1, snapshot.playerId().toString());
                        statement.setLong(2, snapshot.createdAt().toEpochMilli());
                        statement.executeUpdate();
                    }
                }
                return null;
            } catch (SQLException e) {
                throw new StaffModeStorageException("Failed to delete staff-mode snapshot for " + snapshot.playerId(), e);
            }
        });
    }

    @Override
    public CompletableFuture<Void> deleteById(UUID id) {
        String key = scope.get();
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(
                            "DELETE FROM ua_staff_snapshots WHERE player_id = ? AND scope IN (?, ?)");
                    PreparedStatement old = connection.prepareStatement("DELETE FROM staff_mode_snapshots WHERE player_id = ?")) {
                statement.setString(1, id.toString());
                statement.setString(2, key);
                statement.setString(3, ScopeKeys.LOCAL);
                statement.executeUpdate();
                old.setString(1, id.toString());
                old.executeUpdate();
                return null;
            } catch (SQLException e) {
                throw new StaffModeStorageException("Failed to delete staff-mode snapshot for " + id, e);
            }
        });
    }

    private StaffModeSnapshot map(ResultSet resultSet) throws SQLException {
        return new StaffModeSnapshot(
                UUID.fromString(resultSet.getString("player_id")),
                resultSet.getBytes("inventory_data"),
                GameMode.valueOf(resultSet.getString("gamemode")),
                resultSet.getFloat("exp"),
                resultSet.getInt("level"),
                resultSet.getBoolean("allow_flight"),
                resultSet.getBoolean("flying"),
                Instant.ofEpochMilli(resultSet.getLong("created_at")));
    }
}
