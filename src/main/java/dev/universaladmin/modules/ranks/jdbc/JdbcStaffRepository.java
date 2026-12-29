package dev.universaladmin.modules.ranks.jdbc;

import dev.universaladmin.modules.ranks.Standing;
import dev.universaladmin.modules.ranks.StaffRecord;
import dev.universaladmin.modules.ranks.StaffRepository;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.StorageException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import javax.sql.DataSource;

public final class JdbcStaffRepository implements StaffRepository {

    private final DataSource dataSource;
    private final TaskScheduler scheduler;
    private final Logger logger;
    /** Read again every few seconds, said once. */
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    public JdbcStaffRepository(DataSource dataSource, TaskScheduler scheduler, Logger logger) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    @Override
    public CompletableFuture<List<StaffRecord>> findAll() {
        return query("SELECT * FROM ua_staff_ranks");
    }

    @Override
    public CompletableFuture<List<StaffRecord>> findByPlayer(UUID playerId) {
        return query("SELECT * FROM ua_staff_ranks WHERE player_id = ?", playerId.toString());
    }

    private CompletableFuture<List<StaffRecord>> query(String sql, String... parameters) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, parameters);
                List<StaffRecord> records = new ArrayList<>();
                try (ResultSet row = statement.executeQuery()) {
                    while (row.next()) {
                        Optional<UUID> player = player(row.getString("player_id"));
                        if (player.isPresent()) {
                            records.add(new StaffRecord(player.get(), row.getString("server"), row.getString("name"),
                                    standing(row.getString("standing")), Instant.ofEpochMilli(row.getLong("known_since")),
                                    Instant.ofEpochMilli(row.getLong("confirmed_at"))));
                        }
                    }
                }
                return records;
            } catch (SQLException e) {
                throw new StorageException("Failed to read the staff ranks", e);
            }
        });
    }

    /** One line nobody can read must not keep all the others from being read. */
    private Optional<UUID> player(String id) {
        try {
            return Optional.of(UUID.fromString(id));
        } catch (RuntimeException e) {
            warn("Skipped a line of ua_staff_ranks without a valid player id: " + id);
            return Optional.empty();
        }
    }

    /** What this version does not know was written by a newer one. Counted as the highest rank, or it would protect nobody. */
    private Standing standing(String name) {
        try {
            return Standing.valueOf(name);
        } catch (RuntimeException e) {
            warn("ua_staff_ranks has the rank " + name + " this version does not know, probably from a newer version of UniversalAdmin. "
                    + "It counts as owner until the player was here again.");
            return Standing.OWNER;
        }
    }

    private void warn(String problem) {
        if (warned.add(problem)) {
            logger.warning(problem);
        }
    }

    @Override
    public CompletableFuture<Void> save(StaffRecord entry) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(upsertSql(connection))) {
                statement.setString(1, entry.playerId().toString());
                statement.setString(2, entry.server());
                statement.setString(3, entry.name());
                statement.setString(4, entry.standing().name());
                statement.setLong(5, entry.knownSince().toEpochMilli());
                statement.setLong(6, entry.confirmedAt().toEpochMilli());
                statement.executeUpdate();
                return null;
            } catch (SQLException e) {
                throw new StorageException("Failed to save the rank of " + entry.playerId(), e);
            }
        });
    }

    private static String upsertSql(Connection connection) throws SQLException {
        boolean sqlite = connection.getMetaData().getDatabaseProductName().toLowerCase().contains("sqlite");
        if (sqlite) {
            return """
                    INSERT INTO ua_staff_ranks (player_id, server, name, standing, known_since, confirmed_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT (player_id, server) DO UPDATE SET name = excluded.name, standing = excluded.standing,
                        known_since = excluded.known_since, confirmed_at = excluded.confirmed_at
                    """;
        }
        return """
                INSERT INTO ua_staff_ranks (player_id, server, name, standing, known_since, confirmed_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE name = VALUES(name), standing = VALUES(standing),
                    known_since = VALUES(known_since), confirmed_at = VALUES(confirmed_at)
                """;
    }

    @Override
    public CompletableFuture<Void> delete(UUID playerId, String server) {
        return update("DELETE FROM ua_staff_ranks WHERE player_id = ? AND server = ?", playerId.toString(), server);
    }

    @Override
    public CompletableFuture<Void> deleteOthers(UUID playerId, String server) {
        return update("DELETE FROM ua_staff_ranks WHERE player_id = ? AND server <> ?", playerId.toString(), server);
    }

    @Override
    public CompletableFuture<Void> deleteAll(UUID playerId) {
        return update("DELETE FROM ua_staff_ranks WHERE player_id = ?", playerId.toString());
    }

    private CompletableFuture<Void> update(String sql, String... parameters) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, parameters);
                statement.executeUpdate();
                return null;
            } catch (SQLException e) {
                throw new StorageException("Failed to change the staff ranks", e);
            }
        });
    }

    private static void bind(PreparedStatement statement, String... parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            statement.setString(i + 1, parameters[i]);
        }
    }
}
