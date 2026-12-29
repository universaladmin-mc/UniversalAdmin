package dev.universaladmin.audit.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditEventType;
import dev.universaladmin.audit.AuditQuery;
import dev.universaladmin.audit.AuditSchemaMigration;
import dev.universaladmin.audit.AuditSchemaMigrationV2;
import dev.universaladmin.audit.AuditSlice;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The audit log can be read back to its first entry, page by page, without counting or sorting it. */
class AuditLogPagesTest {

    private static final Instant NOW = Instant.parse("2027-03-10T12:00:00Z");

    private final Actor sarah = Actor.player(UUID.randomUUID(), "Sarah_K", PermissionEvaluator.denyAll());
    private final Actor tom = Actor.player(UUID.randomUUID(), "Tom", PermissionEvaluator.denyAll());
    private final UUID ben = UUID.randomUUID();

    /** Every SELECT the repository sends. */
    private final List<String> queries = new ArrayList<>();
    private DataSource database;
    private JdbcAuditEventRepository repository;

    @BeforeEach
    void open(@TempDir Path folder) {
        database = DataSourceFactory.create(DatabaseConfig.sqlite("log.db"), folder);
        MigrationRunner migrations = new MigrationRunner(database, Logger.getLogger("test"));
        migrations.register(new AuditSchemaMigration());
        migrations.register(new AuditSchemaMigrationV2());
        migrations.runPending();
        repository = new JdbcAuditEventRepository(listening(database), new ImmediateScheduler());
    }

    @AfterEach
    void close() throws Exception {
        ((AutoCloseable) database).close();
    }

    @Test
    void theListGoesBackToTheFirstEntryHoweverLongItIs() {
        IntStream.range(0, 250).forEach(i -> save(sarah, "players", true, NOW.minusSeconds(250 - i)));

        List<Long> seen = new ArrayList<>();
        Long before = null;
        int pages = 0;
        AuditSlice slice;
        do {
            slice = repository.newest(AuditQuery.builder().pageSize(36).build(), before).join();
            slice.items().forEach(entry -> seen.add(entry.id()));
            before = slice.oldestId();
            pages++;
            // Somebody does something while the list is being read: the pages stay where they are.
            save(tom, "players", true, NOW);
        } while (slice.more());

        assertEquals(7, pages);
        assertEquals(LongStream.iterate(250, id -> id - 1).limit(250).boxed().toList(), seen);
    }

    @Test
    void aFullLastPageHasNoNextOne() {
        IntStream.range(0, 4).forEach(i -> save(sarah, "players", true, NOW));

        assertTrue(repository.newest(AuditQuery.builder().pageSize(3).build(), null).join().more());
        assertFalse(repository.newest(AuditQuery.builder().pageSize(4).build(), null).join().more());
        assertEquals(List.of(), repository.newest(AuditQuery.builder().build(), 1L).join().items());
    }

    @Test
    void everyPartOfTheFilterCounts() {
        save(sarah, "moderation", true, NOW.minus(1, ChronoUnit.DAYS));
        long wanted = save(sarah, "moderation", false, NOW.minus(1, ChronoUnit.DAYS));
        save(tom, "moderation", false, NOW.minus(1, ChronoUnit.DAYS));
        save(sarah, "worlds", false, NOW.minus(1, ChronoUnit.DAYS));
        save(sarah, "moderation", false, NOW);
        save(sarah, "moderation", false, NOW.minus(3, ChronoUnit.DAYS));

        AuditQuery query = AuditQuery.builder().actorId(sarah.playerId()).targetId(ben.toString()).module("moderation").success(false)
                .timeRange(NOW.minus(36, ChronoUnit.HOURS), NOW.minus(12, ChronoUnit.HOURS)).build();

        assertEquals(List.of(wanted), repository.newest(query, null).join().items().stream().map(AuditEvent::id).toList());
    }

    /** In a network each server has its own clock, and the one that is fast writes its entries "later". */
    @Test
    void anEntryFromAServerWhoseClockIsOffIsNotLost() {
        save(sarah, "players", true, NOW.minus(2, ChronoUnit.HOURS));
        long early = save(sarah, "players", true, NOW.plusSeconds(90));
        long late = save(tom, "players", true, NOW.plusSeconds(1));

        List<Long> found = repository.newest(AuditQuery.builder().timeRange(NOW, null).build(), null).join().items().stream().map(AuditEvent::id).toList();

        assertEquals(List.of(late, early), found);
    }

    @Test
    void nothingIsSortedAndTheIndexesAreUsed() throws Exception {
        IntStream.range(0, 50).forEach(i -> save(sarah, "players", true, NOW.minusSeconds(i)));
        queries.clear();

        repository.newest(AuditQuery.builder().build(), 40L).join();
        repository.newest(AuditQuery.builder().actorId(sarah.playerId()).build(), 40L).join();
        repository.newest(AuditQuery.builder().targetId(ben.toString()).build(), 40L).join();

        for (String sql : queries) {
            String plan = plan(sql);
            assertFalse(plan.contains("TEMP B-TREE"), sql + ": " + plan);
            assertTrue(plan.startsWith("SEARCH"), sql + ": " + plan);
        }
        assertTrue(plan(queries.get(1)).contains("idx_audit_log_actor"), plan(queries.get(1)));
        assertTrue(plan(queries.get(2)).contains("idx_audit_log_target"), plan(queries.get(2)));

        // One day of a long log: only that day is read.
        repository.newest(AuditQuery.builder().timeRange(NOW.minusSeconds(30), NOW).build(), 40L).join();
        assertTrue(plan(queries.getLast()).contains("idx_audit_log_occurred_at"), plan(queries.getLast()));
        assertTrue(queries.stream().noneMatch(sql -> sql.contains("COUNT") || sql.contains("OFFSET")), queries.toString());
    }

    private String plan(String sql) throws Exception {
        try (Connection connection = database.getConnection();
                PreparedStatement statement = connection.prepareStatement("EXPLAIN QUERY PLAN " + sql);
                ResultSet plan = statement.executeQuery()) {
            List<String> steps = new ArrayList<>();
            while (plan.next()) {
                steps.add(plan.getString("detail"));
            }
            return String.join("; ", steps);
        }
    }

    private long save(Actor actor, String module, boolean success, Instant time) {
        AuditEvent entry = AuditEvent.builder(AuditEventType.core("players.kick"), actor, Source.GUI, "test")
                .module(module).success(success).target(ActionTarget.player(ben, "Ben")).build();
        return repository.save(new AuditEvent(null, time, entry.actor(), entry.type(), entry.module(), entry.target(), entry.source(),
                entry.success(), null, null, null, null, null, entry.summary(), entry.metadata(), null)).join().id();
    }

    private DataSource listening(DataSource source) {
        return (DataSource) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {DataSource.class}, (proxy, method, args) -> {
            Object result = invoke(method, source, args);
            return !(result instanceof Connection connection) ? result
                    : Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Connection.class}, (ignored, call, values) -> {
                        if (call.getName().equals("prepareStatement") && values[0].toString().startsWith("SELECT")) {
                            queries.add(values[0].toString());
                        }
                        return invoke(call, connection, values);
                    });
        });
    }

    private static Object invoke(java.lang.reflect.Method method, Object target, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
