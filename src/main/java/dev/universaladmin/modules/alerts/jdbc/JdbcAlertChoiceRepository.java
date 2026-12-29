package dev.universaladmin.modules.alerts.jdbc;

import dev.universaladmin.modules.alerts.AlertChoiceRepository;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.StorageException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

public final class JdbcAlertChoiceRepository implements AlertChoiceRepository {

    private final DataSource dataSource;
    private final TaskScheduler scheduler;

    public JdbcAlertChoiceRepository(DataSource dataSource, TaskScheduler scheduler) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
    }

    @Override
    public CompletableFuture<Map<UUID, Set<String>>> findAll() {
        return read("SELECT player_id, kind FROM ua_alerts_off");
    }

    @Override
    public CompletableFuture<Set<String>> findByPlayer(UUID playerId) {
        return read("SELECT player_id, kind FROM ua_alerts_off WHERE player_id = ?", playerId.toString())
                .thenApply(found -> found.getOrDefault(playerId, Set.of()));
    }

    private CompletableFuture<Map<UUID, Set<String>>> read(String sql, String... parameters) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, parameters);
                Map<UUID, Set<String>> found = new HashMap<>();
                try (ResultSet row = statement.executeQuery()) {
                    while (row.next()) {
                        found.computeIfAbsent(UUID.fromString(row.getString("player_id")), id -> new HashSet<>()).add(row.getString("kind"));
                    }
                }
                return found;
            } catch (SQLException e) {
                throw new StorageException("Failed to read who switched off which alerts", e);
            }
        });
    }

    /** Switched off on two servers at once: the second one finds it done. */
    @Override
    public CompletableFuture<Void> switchOff(UUID playerId, String kind) {
        return write(playerId, kind, "INSERT INTO ua_alerts_off (player_id, kind) VALUES (?, ?) ON CONFLICT (player_id, kind) DO NOTHING",
                "INSERT INTO ua_alerts_off (player_id, kind) VALUES (?, ?) ON DUPLICATE KEY UPDATE kind = VALUES(kind)");
    }

    @Override
    public CompletableFuture<Void> switchOn(UUID playerId, String kind) {
        String delete = "DELETE FROM ua_alerts_off WHERE player_id = ? AND kind = ?";
        return write(playerId, kind, delete, delete);
    }

    private CompletableFuture<Void> write(UUID playerId, String kind, String sqlite, String mysql) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                boolean isSqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
                try (PreparedStatement statement = connection.prepareStatement(isSqlite ? sqlite : mysql)) {
                    bind(statement, playerId.toString(), kind);
                    statement.executeUpdate();
                    return null;
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to save the alerts of " + playerId, e);
            }
        });
    }

    private static void bind(PreparedStatement statement, String... parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            statement.setString(i + 1, parameters[i]);
        }
    }
}
