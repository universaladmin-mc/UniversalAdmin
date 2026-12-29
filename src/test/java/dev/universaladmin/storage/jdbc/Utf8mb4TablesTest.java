package dev.universaladmin.storage.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.Migration;
import dev.universaladmin.storage.MigrationRunner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Against a stand-in that knows tables, their collations and what an {@code ALTER} does to them. */
class Utf8mb4TablesTest {

    private static final long MEGABYTE = 1024 * 1024;
    private static final Pattern ALTER = Pattern.compile(
            "ALTER TABLE (\\w+) CONVERT TO CHARACTER SET utf8mb4 COLLATE (\\w+)(, LOCK=NONE)?(, ROW_FORMAT=DYNAMIC)?");

    /** Name to collation, size and what an ALTER of it fails with. */
    private final Map<String, String> collations = new TreeMap<>();
    private final Map<String, Long> sizes = new HashMap<>();
    private final Map<String, SQLException> refusals = new HashMap<>();
    private final Set<String> unknownCollations = new TreeSet<>();
    private final List<String> executed = new ArrayList<>();
    private final List<LogRecord> logged = new ArrayList<>();
    private Runnable whenLocked = () -> { };
    private int lockAnswer = 1;
    private int unlocked;
    private Utf8mb4Tables tables;

    @BeforeEach
    void setUp() throws SQLException {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.execute(anyString())).thenAnswer(call -> execute(call.getArgument(0)));
        when(statement.executeQuery(anyString())).thenAnswer(call -> query(call.getArgument(0)));
        when(connection.prepareStatement(anyString())).thenAnswer(call -> {
            PreparedStatement lock = mock(PreparedStatement.class);
            boolean release = call.<String>getArgument(0).contains("RELEASE_LOCK");
            when(lock.executeQuery()).thenAnswer(ignored -> {
                if (release) {
                    unlocked++;
                } else {
                    whenLocked.run();
                }
                return rows(List.of(List.of(lockAnswer)));
            });
            return lock;
        });
        DataSource dataSource = mock(DataSource.class);
        // Only good for unwrapping: the pool's connection is closed after "not supported" (SQLState 0A000).
        Connection pooled = mock(Connection.class);
        when(pooled.unwrap(Connection.class)).thenReturn(connection);
        when(dataSource.getConnection()).thenReturn(pooled);
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord logRecord) {
                logged.add(logRecord);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        tables = new Utf8mb4Tables(dataSource, logger);
    }

    @Test
    void leavesADatabaseAloneThatStoresEveryCharacter() {
        collations.putAll(Map.of("punishments", "utf8mb4_0900_ai_ci", "audit_log", "utf8mb4_general_ci"));

        assertEquals(Map.of(), tables.convert());

        assertEquals(List.of(), executed);
        assertEquals(List.of(), logged);
        assertEquals(0, unlocked);
    }

    /** Names and ids have to compare as before: with a broader collation two keys could become the same one. */
    @Test
    void keepsHowATableComparesTexts() {
        collations.putAll(Map.of("punishments", "latin1_swedish_ci", "audit_log", "utf8mb3_general_ci", "ua_reports", "utf8_unicode_ci",
                "ua_nicks", "latin1_german1_ci", "ua_whitelist", "latin1_bin", "vanish_state", "latin1_general_cs"));
        unknownCollations.addAll(Set.of("utf8mb4_german1_ci", "utf8mb4_general_cs"));

        assertEquals(Map.of(), tables.convert());

        assertEquals(Map.of("punishments", "utf8mb4_swedish_ci", "audit_log", "utf8mb4_general_ci", "ua_reports", "utf8mb4_unicode_ci",
                "ua_nicks", "utf8mb4_unicode_ci", "ua_whitelist", "utf8mb4_bin", "vanish_state", "utf8mb4_bin"), collations);
        assertEquals(1, unlocked);
    }

    @Test
    void touchesNoTableOfSomebodyElse() {
        collations.putAll(Map.of("punishments", "latin1_swedish_ci", "litebans_bans", "latin1_swedish_ci", "ua_discord_links", "latin1_swedish_ci"));

        tables.convert();

        assertEquals(List.of("punishments"), altered());
    }

    /** An older version on another server reads both in one UNION, which fails with two collations of utf8mb4. */
    @Test
    void theSnapshotTablesGetTheSameCollation() {
        collations.putAll(Map.of("staff_mode_snapshots", "utf8mb4_general_ci", "ua_staff_snapshots", "latin1_swedish_ci"));
        tables.convert();
        assertEquals("utf8mb4_general_ci", collations.get("ua_staff_snapshots"));

        collations.putAll(Map.of("staff_mode_snapshots", "latin1_swedish_ci", "ua_staff_snapshots", "utf8mb3_general_ci"));
        tables.convert();
        assertEquals(collations.get("staff_mode_snapshots"), collations.get("ua_staff_snapshots"));
        assertTrue(collations.get("ua_staff_snapshots").startsWith("utf8mb4_"), collations.toString());
    }

    /** With the row formats from before MySQL 5.7 an index over 191 characters is too long. */
    @Test
    void triesAnotherRowFormatIfAnIndexGetsTooLong() {
        collations.put("audit_log", "latin1_swedish_ci");
        refusals.put("audit_log", new SQLException("Specified key was too long; max key length is 767 bytes", "42000", 1071));

        assertEquals(Map.of(), tables.convert());

        assertTrue(executed.contains("ALTER TABLE audit_log CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_swedish_ci, ROW_FORMAT=DYNAMIC"),
                executed.toString());
    }

    @Test
    void withoutTheRightToAlterEverythingStaysWithOneLineInTheLog() {
        collations.putAll(Map.of("punishments", "latin1_swedish_ci", "audit_log", "latin1_swedish_ci", "ua_reports", "utf8mb4_general_ci"));
        for (String table : List.of("punishments", "audit_log")) {
            refusals.put(table, new SQLException("(conn=7) ALTER command denied to user 'ua'@'%' for table `ua`.`" + table + "`", "42000", 1142));
        }

        assertEquals(Map.of("punishments", Set.of("latin1"), "audit_log", Set.of("latin1")), tables.convert());

        List<LogRecord> warnings = logged.stream().filter(line -> line.getLevel() == Level.WARNING).toList();
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).getMessage().contains(
                "audit_log, punishments (ALTER command denied to user 'ua'@'%' for table `ua`.`...`)"), warnings.get(0).getMessage());
        assertEquals(1, executed.stream().filter(sql -> sql.startsWith("ALTER")).count(), executed.toString());
        assertTrue(executed.get(executed.size() - 1).startsWith("SET SESSION sql_mode = @ua_sql_mode"), executed.toString());
        assertEquals(1, unlocked);
    }

    /** Nobody can write to a table while most databases convert it - for a big audit log that takes too long. */
    @Test
    void theSmallTablesComeFirstAndABigOneOnlyWhileItStaysInUse() {
        collations.putAll(Map.of("audit_log", "latin1_swedish_ci", "punishments", "latin1_swedish_ci", "ua_reports", "latin1_swedish_ci"));
        sizes.putAll(Map.of("audit_log", Utf8mb4Tables.BIG_BYTES + 1, "punishments", 9 * MEGABYTE, "ua_reports", MEGABYTE));
        refusals.put("audit_log", new SQLException("LOCK=NONE is not supported. Reason: Cannot change column type INPLACE. Try LOCK=SHARED",
                "0A000", 1846));

        assertEquals(Map.of("audit_log", Set.of("latin1")), tables.convert());

        assertEquals(List.of("ua_reports", "punishments", "audit_log"), altered());
        assertEquals(List.of(false, false, true), executed.stream().filter(sql -> sql.startsWith("ALTER")).map(sql -> sql.endsWith(", LOCK=NONE")).toList());
        assertTrue(logged.get(logged.size() - 1).getMessage().contains("audit_log (129 MB, and nobody could write to it meanwhile"),
                logged.get(logged.size() - 1).getMessage());
    }

    @Test
    void leavesItToTheServerThatIsAtIt() {
        collations.put("punishments", "latin1_swedish_ci");
        lockAnswer = 0;

        assertEquals(Map.of("punishments", Set.of("latin1")), tables.convert());

        assertEquals(List.of(), executed);
        assertEquals(0, unlocked);
    }

    @Test
    void doesNotDoAgainWhatAnotherServerJustDid() {
        collations.put("punishments", "latin1_swedish_ci");
        whenLocked = () -> collations.put("punishments", "utf8mb4_swedish_ci");

        assertEquals(Map.of(), tables.convert());

        assertEquals(List.of(), executed);
        assertEquals(1, unlocked);
    }

    /** Whoever adds a table adds it to {@link Utf8mb4Tables#OWN}: it would refuse some characters otherwise. */
    @Test
    void knowsEveryTableUniversalAdminCreates(@TempDir Path dir) throws Exception {
        DataSource sqlite = DataSourceFactory.create(DatabaseConfig.sqlite("tables.db"), dir);
        Set<String> created = new TreeSet<>();
        try {
            MigrationRunner runner = new MigrationRunner(sqlite, Logger.getAnonymousLogger());
            for (Migration migration : migrations()) {
                runner.register(migration);
            }
            runner.runPending();
            try (Connection connection = sqlite.getConnection();
                    Statement statement = connection.createStatement();
                    ResultSet result = statement.executeQuery(
                            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'")) {
                while (result.next()) {
                    created.add(result.getString(1));
                }
            }
        } finally {
            ((AutoCloseable) sqlite).close();
        }

        assertEquals(created, new TreeSet<>(Utf8mb4Tables.OWN));
    }

    /** Every {@code implements Migration} on disk, so that a new one is looked at, too. */
    private static List<Migration> migrations() throws Exception {
        Path sources = Path.of("src/main/java");
        List<Migration> migrations = new ArrayList<>();
        try (Stream<Path> tree = Files.walk(sources)) {
            for (Path file : tree.filter(path -> path.toString().endsWith("Migration.java") || path.toString().contains("MigrationV")).toList()) {
                String name = sources.relativize(file).toString().replaceAll("[/\\\\]", ".").replaceAll("\\.java$", "");
                Class<?> type = Class.forName(name);
                if (Migration.class.isAssignableFrom(type) && !type.isInterface()) {
                    var constructor = type.getDeclaredConstructor();
                    constructor.setAccessible(true);
                    migrations.add((Migration) constructor.newInstance());
                }
            }
        }
        assertTrue(migrations.size() >= 26, "Looked in the wrong place: " + migrations);
        return migrations;
    }

    private List<String> altered() {
        return executed.stream().map(ALTER::matcher).filter(Matcher::matches).map(alter -> alter.group(1)).toList();
    }

    private boolean execute(String sql) throws SQLException {
        executed.add(sql);
        Matcher alter = ALTER.matcher(sql);
        if (alter.matches()) {
            SQLException refusal = refusals.get(alter.group(1));
            if (refusal != null && !(refusal.getErrorCode() == 1071 && alter.group(4) != null)) {
                throw refusal;
            }
            collations.put(alter.group(1), alter.group(2));
        } else {
            assertTrue(sql.startsWith("SET "), sql);
        }
        return false;
    }

    private ResultSet query(String sql) throws SQLException {
        if (sql.startsWith("SELECT _utf8mb4'' COLLATE ")) {
            if (unknownCollations.contains(sql.substring(sql.lastIndexOf(' ') + 1))) {
                throw new SQLException("Unknown collation", "HY000", 1273);
            }
            return rows(List.of());
        }
        List<List<Object>> rows = new ArrayList<>();
        collations.forEach((table, collation) -> {
            String charset = collation.substring(0, collation.indexOf('_'));
            if (!sql.contains("'" + table + "'")) {
                return;
            }
            if (sql.contains("information_schema.TABLES")) {
                rows.add(List.of(table, collation, sizes.getOrDefault(table, 0L)));
            } else if (!charset.equals("utf8mb4")) {
                rows.add(List.of(table, charset, collation));
            }
        });
        return rows(rows);
    }

    private static ResultSet rows(List<List<Object>> rows) throws SQLException {
        Iterator<List<Object>> iterator = rows.iterator();
        List<List<Object>> current = new ArrayList<>();
        ResultSet result = mock(ResultSet.class);
        when(result.next()).thenAnswer(call -> {
            current.clear();
            return iterator.hasNext() && current.add(iterator.next());
        });
        when(result.getString(anyInt())).thenAnswer(call -> current.get(0).get(call.<Integer>getArgument(0) - 1));
        when(result.getLong(anyInt())).thenAnswer(call -> current.get(0).get(call.<Integer>getArgument(0) - 1));
        when(result.getInt(anyInt())).thenAnswer(call -> current.get(0).get(call.<Integer>getArgument(0) - 1));
        return result;
    }
}
