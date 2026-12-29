package dev.universaladmin.modules.chat.protection.jdbc;

import dev.universaladmin.modules.chat.protection.ProtectionRule;
import dev.universaladmin.modules.chat.protection.Reaction;
import dev.universaladmin.modules.chat.protection.Surface;
import dev.universaladmin.modules.chat.protection.Violation;
import dev.universaladmin.modules.chat.protection.ViolationRepository;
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
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

/** JDBC {@link ViolationRepository} over {@code ua_chat_violations}. */
public final class JdbcViolationRepository implements ViolationRepository {

    private static final int MAX_MESSAGE = 512;
    private static final int MAX_DETAIL = 128;

    private final DataSource dataSource;
    private final TaskScheduler scheduler;

    public JdbcViolationRepository(DataSource dataSource, TaskScheduler scheduler) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
    }

    @Override
    public CompletableFuture<Void> save(Violation violation) {
        return scheduler.runAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement("INSERT INTO ua_chat_violations "
                            + "(server, player_id, player_name, shown_name, rule_id, surface, reaction, message, detail, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                statement.setString(1, violation.server());
                statement.setString(2, violation.playerId().toString());
                statement.setString(3, violation.playerName());
                statement.setString(4, violation.shownName());
                statement.setString(5, violation.rule().id());
                statement.setString(6, violation.surface().id());
                statement.setString(7, violation.reaction().id());
                statement.setString(8, cut(violation.text(), MAX_MESSAGE));
                statement.setString(9, cut(violation.detail(), MAX_DETAIL));
                statement.setLong(10, violation.createdAt().toEpochMilli());
                statement.executeUpdate();
            } catch (SQLException e) {
                throw new StorageException("Failed to save a chat violation", e);
            }
        });
    }

    @Override
    public CompletableFuture<List<Violation>> recent(ProtectionRule rule, int limit) {
        if (rule == null) {
            return query("SELECT * FROM ua_chat_violations ORDER BY created_at DESC, id DESC LIMIT ?", statement -> statement.setInt(1, limit));
        }
        return query("SELECT * FROM ua_chat_violations WHERE rule_id = ? ORDER BY created_at DESC, id DESC LIMIT ?", statement -> {
            statement.setString(1, rule.id());
            statement.setInt(2, limit);
        });
    }

    @Override
    public CompletableFuture<List<Violation>> byPlayer(UUID playerId, int limit) {
        return query("SELECT * FROM ua_chat_violations WHERE player_id = ? ORDER BY created_at DESC, id DESC LIMIT ?", statement -> {
            statement.setString(1, playerId.toString());
            statement.setInt(2, limit);
        });
    }

    @Override
    public CompletableFuture<Integer> deleteBefore(Instant cutoff) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement("DELETE FROM ua_chat_violations WHERE created_at < ?")) {
                statement.setLong(1, cutoff.toEpochMilli());
                return statement.executeUpdate();
            } catch (SQLException e) {
                throw new StorageException("Failed to delete old chat violations", e);
            }
        });
    }

    private CompletableFuture<List<Violation>> query(String sql, Binder binder) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(sql)) {
                binder.bind(statement);
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<Violation> violations = new ArrayList<>();
                    while (resultSet.next()) {
                        map(resultSet).ifPresent(violations::add);
                    }
                    return violations;
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to read chat violations", e);
            }
        });
    }

    /** Empty for a rule this version does not know - another server of the network may run a newer one. */
    private static Optional<Violation> map(ResultSet row) throws SQLException {
        Optional<ProtectionRule> rule = ProtectionRule.byId(row.getString("rule_id"));
        if (rule.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Violation(row.getLong("id"), row.getString("server"), UUID.fromString(row.getString("player_id")),
                row.getString("player_name"), row.getString("shown_name"), rule.get(), Surface.byId(row.getString("surface")), Reaction.byId(row.getString("reaction")),
                row.getString("message"), row.getString("detail"), Instant.ofEpochMilli(row.getLong("created_at"))));
    }

    /** At most {@code length} characters, without cutting an emoji in half. */
    private static String cut(String text, int length) {
        if (text.length() <= length) {
            return text;
        }
        return text.substring(0, Character.isHighSurrogate(text.charAt(length - 1)) ? length - 1 : length);
    }

    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement statement) throws SQLException;
    }
}
