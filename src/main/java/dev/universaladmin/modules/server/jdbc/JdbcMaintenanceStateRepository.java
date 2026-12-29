package dev.universaladmin.modules.server.jdbc;

import dev.universaladmin.modules.server.MaintenanceState;
import dev.universaladmin.modules.server.MaintenanceStateRepository;
import dev.universaladmin.modules.server.MaintenanceStorageException;
import dev.universaladmin.scheduler.TaskScheduler;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import javax.sql.DataSource;

/**
 * {@link MaintenanceState} per scope key in {@code ua_maintenance}.
 * {@code allowed_players} is stored as a comma-separated list rather than a
 * separate table - a handful of names at most, and this project takes no
 * JSON library dependency (see docs/user/audit-log.md's note on
 * {@code MetadataJson} for the same reasoning elsewhere). UniversalAdmin
 * Velocity reads the {@code network} row with the same layout.
 */
public final class JdbcMaintenanceStateRepository implements MaintenanceStateRepository {

    private final DataSource dataSource;
    private final TaskScheduler scheduler;

    public JdbcMaintenanceStateRepository(DataSource dataSource, TaskScheduler scheduler) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
    }

    @Override
    public CompletableFuture<Map<String, MaintenanceState>> load(Set<String> scopes) {
        List<String> keys = List.copyOf(scopes);
        return scheduler.supplyAsync(() -> {
            if (keys.isEmpty()) {
                return Map.of();
            }
            try (Connection connection = dataSource.getConnection()) {
                return read(connection, keys);
            } catch (SQLException e) {
                throw new MaintenanceStorageException("Failed to load maintenance state", e);
            }
        });
    }

    private Map<String, MaintenanceState> read(Connection connection, List<String> keys) throws SQLException {
        Map<String, MaintenanceState> states = new HashMap<>();
        String placeholders = keys.stream().map(key -> "?").collect(Collectors.joining(", "));
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM ua_maintenance WHERE scope IN (" + placeholders + ")")) {
            for (int i = 0; i < keys.size(); i++) {
                statement.setString(i + 1, keys.get(i));
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    states.put(resultSet.getString("scope"), map(resultSet));
                }
            }
        }
        return states;
    }

    @Override
    public CompletableFuture<Optional<MaintenanceState>> change(String scope, UnaryOperator<MaintenanceState> change) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                while (true) {
                    MaintenanceState stored = read(connection, List.of(scope)).get(scope);
                    MaintenanceState changed = change.apply(stored);
                    if (changed == null) {
                        return Optional.empty();
                    }
                    if (stored == null ? insert(connection, scope, changed) : replace(connection, scope, stored, changed)) {
                        return Optional.of(changed);
                    }
                }
            } catch (SQLException e) {
                throw new MaintenanceStorageException("Failed to save maintenance state", e);
            }
        });
    }

    /** @return {@code false} if another server changed the row since it was read */
    private static boolean replace(Connection connection, String scope, MaintenanceState stored, MaintenanceState state) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE ua_maintenance SET enabled = ?, reason = ?, message = ?, allowed_players = ?, updated_at = ?, updated_by = ?
                WHERE scope = ? AND updated_at = ?
                """)) {
            bind(statement, scope, state);
            statement.setLong(8, stored.updatedAt().toEpochMilli());
            return statement.executeUpdate() > 0;
        }
    }

    /** @return {@code false} if another server wrote the first row since */
    private boolean insert(Connection connection, String scope, MaintenanceState state) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO ua_maintenance (enabled, reason, message, allowed_players, updated_at, updated_by, scope)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            bind(statement, scope, state);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            // The drivers do not agree on what a key that is there already is called.
            if (read(connection, List.of(scope)).isEmpty()) {
                throw e;
            }
            return false;
        }
    }

    private static void bind(PreparedStatement statement, String scope, MaintenanceState state) throws SQLException {
        statement.setBoolean(1, state.enabled());
        statement.setString(2, state.reason());
        statement.setString(3, state.message());
        statement.setString(4, String.join(",", state.allowedPlayers()));
        statement.setLong(5, state.updatedAt().toEpochMilli());
        statement.setString(6, state.updatedBy());
        statement.setString(7, scope);
    }

    private MaintenanceState map(ResultSet resultSet) throws SQLException {
        String allowedPlayersRaw = resultSet.getString("allowed_players");
        Set<String> allowedPlayers = allowedPlayersRaw == null || allowedPlayersRaw.isBlank()
                ? Set.of()
                : Arrays.stream(allowedPlayersRaw.split(",")).filter(name -> !name.isBlank()).collect(Collectors.toSet());
        return new MaintenanceState(
                resultSet.getBoolean("enabled"),
                resultSet.getString("reason"),
                resultSet.getString("message"),
                allowedPlayers,
                Instant.ofEpochMilli(resultSet.getLong("updated_at")),
                resultSet.getString("updated_by"));
    }
}
