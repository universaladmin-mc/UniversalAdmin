package dev.universaladmin.modules.schedule.jdbc;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.ScheduleRepository;
import dev.universaladmin.modules.schedule.ScheduledTask;
import dev.universaladmin.modules.schedule.TaskState;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.StorageException;
import java.lang.reflect.Type;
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
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;

/** JDBC {@link ScheduleRepository} over {@code ua_schedule_tasks} and {@code ua_schedule_state}. */
public final class JdbcScheduleRepository implements ScheduleRepository {

    private static final Gson GSON = new Gson();
    private static final Type VALUES = new TypeToken<Map<String, String>>() { }.getType();
    private static final Type PARTS = new TypeToken<List<String>>() { }.getType();
    private static final String TASK_COLUMNS =
            "name, server, enabled, time_plan, task_kind, task_options, created_by, created_at, updated_at";
    private static final String STATE_COLUMNS =
            "task_id, server_key, time_plan, last_planned, skip_until, deferred_until, last_run, last_status, last_result, task_memory";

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
                if (task.id() == 0) {
                    return insert(connection, task);
                }
                update(connection, task);
                return task;
            } catch (SQLException e) {
                throw new StorageException("Failed to save the scheduled task " + task.name(), e);
            }
        });
    }

    @Override
    public CompletableFuture<Boolean> update(ScheduledTask task) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                return update(connection, task);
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
                statement.setString(9, state.outcome() == null ? null : encode(state.outcome()));
                statement.setInt(10, state.memory());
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
                        last_status = excluded.last_status, last_result = excluded.last_result, task_memory = excluded.task_memory
                    """;
        }
        return insert + """
                ON DUPLICATE KEY UPDATE time_plan = VALUES(time_plan),
                    last_planned = VALUES(last_planned), skip_until = VALUES(skip_until),
                    deferred_until = VALUES(deferred_until), last_run = VALUES(last_run),
                    last_status = VALUES(last_status), last_result = VALUES(last_result), task_memory = VALUES(task_memory)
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

    private static boolean update(Connection connection, ScheduledTask task) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE ua_schedule_tasks SET name = ?, server = ?, enabled = ?, time_plan = ?, task_kind = ?, task_options = ?,
                    created_by = ?, created_at = ?, updated_at = ?
                WHERE id = ?
                """)) {
            bind(statement, task);
            statement.setLong(10, task.id());
            return statement.executeUpdate() > 0;
        }
    }

    private static void bind(PreparedStatement statement, ScheduledTask task) throws SQLException {
        statement.setString(1, task.name());
        statement.setString(2, task.server());
        statement.setBoolean(3, task.enabled());
        statement.setString(4, task.plan().encode());
        statement.setString(5, task.kind().toString());
        statement.setString(6, GSON.toJson(task.options().values()));
        statement.setString(7, task.createdBy());
        statement.setLong(8, task.createdAt().toEpochMilli());
        statement.setLong(9, task.updatedAt().toEpochMilli());
    }

    /**
     * Empty for a row this version cannot read (written by a newer one) - the
     * other tasks still run. A kind nobody offers is no such case: the
     * extension may come back.
     */
    private Optional<ScheduledTask> mapTask(ResultSet resultSet) throws SQLException {
        long id = resultSet.getLong("id");
        try {
            return Optional.of(new ScheduledTask(id, resultSet.getString("name"), resultSet.getString("server"),
                    resultSet.getBoolean("enabled"), SchedulePlan.parse(resultSet.getString("time_plan")),
                    kind(resultSet.getString("task_kind")), options(resultSet.getString("task_options")), resultSet.getString("created_by"),
                    Instant.ofEpochMilli(resultSet.getLong("created_at")), Instant.ofEpochMilli(resultSet.getLong("updated_at"))));
        } catch (IllegalArgumentException e) {
            logger.log(Level.WARNING, e, () -> "Scheduled task #" + id + " cannot be read and is left out: " + e.getMessage());
            return Optional.empty();
        }
    }

    private static Key kind(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) {
            throw new IllegalArgumentException("Not a kind of task: " + id);
        }
        return Key.of(id.substring(0, colon), id.substring(colon + 1));
    }

    private static TaskOptions options(String json) {
        try {
            Map<String, String> values = GSON.fromJson(json, VALUES);
            return values == null ? TaskOptions.NONE : new TaskOptions(values);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("Not the options of a task: " + json, e);
        }
    }

    private static TaskState mapState(ResultSet resultSet) throws SQLException {
        return new TaskState(resultSet.getLong("task_id"), resultSet.getString("server_key"), resultSet.getString("time_plan"),
                instant(resultSet, "last_planned"), instant(resultSet, "skip_until"), instant(resultSet, "deferred_until"),
                instant(resultSet, "last_run"), outcome(resultSet), resultSet.getInt("task_memory"));
    }

    /** The text key and its values: read later in the language of whoever looks. */
    private static String encode(TaskOutcome outcome) {
        List<String> parts = new ArrayList<>();
        parts.add(outcome.key().value());
        parts.addAll(outcome.args());
        return GSON.toJson(parts);
    }

    private static TaskOutcome outcome(ResultSet resultSet) throws SQLException {
        String status = resultSet.getString("last_status");
        String result = resultSet.getString("last_result");
        if (status == null || result == null) {
            return null;
        }
        try {
            List<String> parts = GSON.fromJson(result, PARTS);
            return new TaskOutcome(TaskOutcome.Status.valueOf(status.toUpperCase(Locale.ROOT)),
                    MessageKey.of(parts.getFirst()), parts.subList(1, parts.size()));
        } catch (RuntimeException e) {
            // Only what happened last is lost, and the next run says it anew.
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
