package dev.universaladmin.modules.schedule.jdbc;

import dev.universaladmin.modules.schedule.RunOutcome;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.ScheduleRepository;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskActionCodec;
import dev.universaladmin.modules.schedule.TaskKind;
import dev.universaladmin.modules.schedule.TaskState;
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
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;

/** JDBC {@link ScheduleRepository} over {@code ua_schedule_tasks} and {@code ua_schedule_state}. */
public final class JdbcScheduleRepository implements ScheduleRepository {

    private static final String TASK_COLUMNS =
            "name, server, enabled, time_plan, action_type, action_data, created_by, created_at, updated_at";
    private static final String STATE_COLUMNS =
            "task_id, server_key, time_plan, last_planned, skip_until, deferred_until, last_run, last_status, last_result, rotation";

    private final DataSource dataSource;
    private final TaskScheduler scheduler;
    private final Logger logger;

    public JdbcScheduleRepository(DataSource dataSource, TaskScheduler scheduler, Logger logger) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    @Override
    public CompletableFuture<Optional<ScheduledTask>> findById(Long id) {
        return queryTasks("SELECT * FROM ua_schedule_tasks WHERE id = ?", id).thenApply(tasks -> tasks.stream().findFirst());
    }

    @Override
    public CompletableFuture<List<ScheduledTask>> findAll() {
        return queryTasks("SELECT * FROM ua_schedule_tasks ORDER BY id", null);
    }

    private CompletableFuture<List<ScheduledTask>> queryTasks(String sql, Long id) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(sql)) {
                if (id != null) {
                    statement.setLong(1, id);
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<ScheduledTask> tasks = new ArrayList<>();
                    while (resultSet.next()) {
                        mapTask(resultSet).ifPresent(tasks::add);
                    }
                    return tasks;
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to load the scheduled tasks", e);
            }
        });
    }

    @Override
    public CompletableFuture<ScheduledTask> save(ScheduledTask task) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                return task.id() == 0 ? insert(connection, task) : update(connection, task);
            } catch (SQLException e) {
                throw new StorageException("Failed to save the scheduled task " + task.name(), e);
            }
        });
    }

    @Override
    public CompletableFuture<Void> deleteById(Long id) {
        return scheduler.runAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                for (String sql : List.of("DELETE FROM ua_schedule_tasks WHERE id = ?", "DELETE FROM ua_schedule_state WHERE task_id = ?")) {
                    try (PreparedStatement statement = connection.prepareStatement(sql)) {
                        statement.setLong(1, id);
                        statement.executeUpdate();
                    }
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to delete the scheduled task " + id, e);
            }
        });
    }

    @Override
    public CompletableFuture<List<TaskState>> findStates(String serverKey) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement("SELECT * FROM ua_schedule_state WHERE server_key = ?")) {
                statement.setString(1, serverKey);
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<TaskState> states = new ArrayList<>();
                    while (resultSet.next()) {
                        states.add(mapState(resultSet));
                    }
                    return states;
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to load the state of the scheduled tasks", e);
            }
        });
    }

    @Override
    public CompletableFuture<Void> saveState(TaskState state) {
        return scheduler.runAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(upsertState(connection))) {
                statement.setLong(1, state.taskId());
                statement.setString(2, state.serverKey());
                statement.setString(3, state.plan());
                setInstant(statement, 4, state.lastPlanned());
                setInstant(statement, 5, state.skipUntil());
                setInstant(statement, 6, state.deferredUntil());
                setInstant(statement, 7, state.lastRun());
                statement.setString(8, state.outcome() == null ? null : state.outcome().status().id());
                statement.setString(9, state.outcome() == null ? null : state.outcome().encode());
                statement.setInt(10, state.rotation());
                statement.executeUpdate();
            } catch (SQLException e) {
                throw new StorageException("Failed to save the state of the scheduled task " + state.taskId(), e);
            }
        });
    }

    private static String upsertState(Connection connection) throws SQLException {
        String insert = "INSERT INTO ua_schedule_state (" + STATE_COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ";
        if (connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("sqlite")) {
            return insert + """
                    ON CONFLICT (task_id, server_key) DO UPDATE SET time_plan = excluded.time_plan,
                        last_planned = excluded.last_planned, skip_until = excluded.skip_until,
                        deferred_until = excluded.deferred_until, last_run = excluded.last_run,
                        last_status = excluded.last_status, last_result = excluded.last_result, rotation = excluded.rotation
                    """;
        }
        return insert + """
                ON DUPLICATE KEY UPDATE time_plan = VALUES(time_plan),
                    last_planned = VALUES(last_planned), skip_until = VALUES(skip_until),
                    deferred_until = VALUES(deferred_until), last_run = VALUES(last_run),
                    last_status = VALUES(last_status), last_result = VALUES(last_result), rotation = VALUES(rotation)
                """;
    }

    private static ScheduledTask insert(Connection connection, ScheduledTask task) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO ua_schedule_tasks (" + TASK_COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            bind(statement, task);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("The database returned no id for the new task");
                }
                return task.withId(keys.getLong(1));
            }
        }
    }

    private static ScheduledTask update(Connection connection, ScheduledTask task) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE ua_schedule_tasks SET name = ?, server = ?, enabled = ?, time_plan = ?, action_type = ?, action_data = ?,
                    created_by = ?, created_at = ?, updated_at = ?
                WHERE id = ?
                """)) {
            bind(statement, task);
            statement.setLong(10, task.id());
            statement.executeUpdate();
            return task;
        }
    }

    private static void bind(PreparedStatement statement, ScheduledTask task) throws SQLException {
        statement.setString(1, task.name());
        statement.setString(2, task.server());
        statement.setBoolean(3, task.enabled());
        statement.setString(4, task.plan().encode());
        statement.setString(5, task.action().kind().id());
        statement.setString(6, TaskActionCodec.encode(task.action()));
        statement.setString(7, task.createdBy());
        statement.setLong(8, task.createdAt().toEpochMilli());
        statement.setLong(9, task.updatedAt().toEpochMilli());
    }

    /** Empty for a row this version cannot read (written by a newer one) - the other tasks still run. */
    private Optional<ScheduledTask> mapTask(ResultSet resultSet) throws SQLException {
        long id = resultSet.getLong("id");
        String type = resultSet.getString("action_type");
        try {
            TaskKind kind = TaskKind.byId(type).orElseThrow(() -> new IllegalArgumentException("Unknown action type " + type));
            return Optional.of(new ScheduledTask(id, resultSet.getString("name"), resultSet.getString("server"),
                    resultSet.getBoolean("enabled"), SchedulePlan.parse(resultSet.getString("time_plan")),
                    TaskActionCodec.decode(kind, resultSet.getString("action_data")), resultSet.getString("created_by"),
                    Instant.ofEpochMilli(resultSet.getLong("created_at")), Instant.ofEpochMilli(resultSet.getLong("updated_at"))));
        } catch (IllegalArgumentException e) {
            logger.log(Level.WARNING, e, () -> "Scheduled task #" + id + " cannot be read and is left out: " + e.getMessage());
            return Optional.empty();
        }
    }

    private static TaskState mapState(ResultSet resultSet) throws SQLException {
        return new TaskState(resultSet.getLong("task_id"), resultSet.getString("server_key"), resultSet.getString("time_plan"),
                instant(resultSet, "last_planned"), instant(resultSet, "skip_until"), instant(resultSet, "deferred_until"),
                instant(resultSet, "last_run"), outcome(resultSet), resultSet.getInt("rotation"));
    }

    private static RunOutcome outcome(ResultSet resultSet) throws SQLException {
        String status = resultSet.getString("last_status");
        String result = resultSet.getString("last_result");
        try {
            return status == null || result == null ? null
                    : RunOutcome.decode(RunOutcome.Status.valueOf(status.toUpperCase(Locale.ROOT)), result);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void setInstant(PreparedStatement statement, int index, Instant value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.BIGINT);
        } else {
            statement.setLong(index, value.toEpochMilli());
        }
    }

    private static Instant instant(ResultSet resultSet, String column) throws SQLException {
        long value = resultSet.getLong(column);
        return resultSet.wasNull() ? null : Instant.ofEpochMilli(value);
    }
}
