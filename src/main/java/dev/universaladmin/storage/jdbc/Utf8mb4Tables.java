package dev.universaladmin.storage.jdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import javax.sql.DataSource;

/**
 * Makes UniversalAdmin's own tables on MySQL/MariaDB store every character.
 *
 * <p>A table takes the character set of its database unless it names one, and
 * that is still {@code latin1} on many servers. Such a table refuses a whole
 * row for one character it does not know: a ban with an emoji or a Russian
 * word in its reason was not saved. {@link #convert()} therefore runs at every
 * start, after the migrations: it is the one place that gives new tables
 * their character set (they are empty then) and converts the ones from before.
 *
 * <p>Why a check and not a migration, and what happens to other servers of a
 * network meanwhile: docs/architecture/decisions/0042-utf8mb4-tables.md.
 */
final class Utf8mb4Tables {

    /**
     * Every table UniversalAdmin creates, by name: the ones from before 1.0
     * have no prefix, and {@code ua_} could belong to somebody else's. Tables
     * of extensions are not touched.
     */
    static final Set<String> OWN = Set.of(
            "audit_log", "player_profiles", "punishments", "schema_version", "server_maintenance_state", "staff_mode_snapshots",
            "vanish_state", "whitelist_entries",
            "ua_alerts_off", "ua_alt_key", "ua_chat_violations", "ua_extension_migrations", "ua_import_records", "ua_inventory_backups",
            "ua_inventory_handouts", "ua_inventory_restores", "ua_maintenance", "ua_network_messages", "ua_network_players",
            "ua_network_servers", "ua_nicks", "ua_player_addresses", "ua_player_notes", "ua_player_notices", "ua_punishment_notes",
            "ua_report_comments", "ua_reports", "ua_schedule_state", "ua_schedule_tasks", "ua_staff_ranks", "ua_staff_snapshots", "ua_whitelist", "ua_whitelist_state");

    /**
     * Up to 2.4 read in one {@code UNION}, which MySQL refuses if both are
     * utf8mb4 with different collations - and another server of the network may
     * still run such a version.
     */
    private static final Set<String> READ_TOGETHER = Set.of("staff_mode_snapshots", "ua_staff_snapshots");

    /**
     * From this size on (some 200 000 audit entries, a few seconds) a table is
     * only converted if other servers can write to it meanwhile, which MariaDB
     * can since 11.2. Until their audit entry is written, whoever did something
     * there waits for the answer.
     */
    static final long BIG_BYTES = 128L * 1024 * 1024;

    private static final String LOCK_NAME = "universaladmin_utf8mb4";
    private static final int LOCK_TIMEOUT_SECONDS = 10;
    /** Others queue up behind an {@code ALTER} that waits, for example for a running mysqldump. */
    private static final int TABLE_LOCK_TIMEOUT_SECONDS = 5;

    /** More than this many are only counted in the log. */
    private static final int NAMED_TABLES = 5;

    private static final int NO_RIGHT = 1142;
    private static final int INDEX_TOO_LONG = 1071;
    private static final int INDEX_COLUMN_TOO_LONG = 1709;
    private static final int NOT_WHILE_IN_USE = 1845;
    private static final int NOT_WHILE_IN_USE_WITH_REASON = 1846;

    private final DataSource dataSource;
    private final Logger logger;

    Utf8mb4Tables(DataSource dataSource, Logger logger) {
        this.dataSource = dataSource;
        this.logger = logger;
    }

    /**
     * Converts what is not utf8mb4 yet. Never throws: a table that cannot be
     * converted keeps working as before, with one line in the log.
     *
     * @return the character sets of the tables that still refuse some characters, by table; empty if there are none
     */
    Map<String, Set<String>> convert() {
        List<Table> tables = List.of();
        try (Connection pooled = dataSource.getConnection()) {
            // The driver's own: the pool closes a connection once the database answers "not supported", as it may below.
            Connection connection = pooled.unwrap(Connection.class);
            tables = read(connection);
            if (tables.stream().allMatch(Table::complete)) {
                return Map.of();
            }
            if (!lock(connection)) {
                logger.info("Another server is converting the database tables to utf8mb4 - leaving that to it.");
                return refusing(tables);
            }
            try {
                // Again: the server that had the lock may have done it.
                tables = read(connection);
                convert(connection, tables);
                tables = read(connection);
            } finally {
                unlock(connection);
            }
        } catch (SQLException e) {
            logger.warning("Could not make sure that the database tables store every character (utf8mb4): " + e.getMessage());
        }
        return refusing(tables);
    }

    private void convert(Connection connection, List<Table> tables) throws SQLException {
        // The small and important ones first - only the audit log gets big.
        List<Table> pending = tables.stream().filter(table -> !table.complete())
                .sorted(Comparator.comparingLong(Table::bytes).thenComparing(Table::name)).toList();
        if (pending.isEmpty()) {
            return;
        }
        Map<String, String> utf8mb4 = tables.stream().filter(Table::complete)
                .collect(Collectors.toMap(Table::name, Table::collation));
        logger.info("Converting " + count(pending.size()) + " to utf8mb4, so that every character can be stored ("
                + megabytes(pending.stream().mapToLong(Table::bytes).sum()) + ").");
        long started = System.nanoTime();
        Map<String, List<String>> failures = new LinkedHashMap<>();
        try (Statement statement = connection.createStatement()) {
            // Strict: rather no conversion than one that changes a text.
            statement.execute("SET @ua_sql_mode = @@SESSION.sql_mode, @ua_lock_wait = @@SESSION.lock_wait_timeout");
            statement.execute("SET SESSION sql_mode = CONCAT(@@SESSION.sql_mode, ',STRICT_ALL_TABLES'), "
                    + "SESSION lock_wait_timeout = " + TABLE_LOCK_TIMEOUT_SECONDS);
            try {
                for (Table table : pending) {
                    try {
                        String collation = collation(statement, table, utf8mb4);
                        alter(statement, table, collation);
                        utf8mb4.put(table.name(), collation);
                    } catch (SQLException e) {
                        List<String> failed = failures.computeIfAbsent(reason(table, e), reason -> new ArrayList<>());
                        if (e.getErrorCode() == NO_RIGHT) {
                            // The others would fail the same way, each with a warning of the driver.
                            pending.subList(pending.indexOf(table), pending.size()).forEach(other -> failed.add(other.name()));
                            break;
                        }
                        failed.add(table.name());
                    }
                }
            } finally {
                statement.execute("SET SESSION sql_mode = @ua_sql_mode, SESSION lock_wait_timeout = @ua_lock_wait");
            }
        }
        int failed = failures.values().stream().mapToInt(List::size).sum();
        if (failed < pending.size()) {
            logger.info("Converted " + count(pending.size() - failed) + " in " + (System.nanoTime() - started) / 1_000_000 + " ms.");
        }
        if (failed > 0) {
            logger.warning("Could not convert to utf8mb4: "
                    + failures.entrySet().stream().map(entry -> names(entry.getValue()) + " (" + entry.getKey() + ")")
                            .collect(Collectors.joining("; "))
                    + ". Everything works as before, but a character these database tables do not know, such as an emoji, is saved "
                    + "as '?'. See docs/user/database.md#every-character.");
        }
    }

    private static void alter(Statement statement, Table table, String collation) throws SQLException {
        String sql = "ALTER TABLE " + table.name() + " CONVERT TO CHARACTER SET utf8mb4 COLLATE " + collation
                + (table.big() ? ", LOCK=NONE" : "");
        try {
            statement.execute(sql);
        } catch (SQLException e) {
            if (e.getErrorCode() != INDEX_TOO_LONG && e.getErrorCode() != INDEX_COLUMN_TOO_LONG) {
                throw e;
            }
            // The row formats from before MySQL 5.7 and MariaDB 10.2 index only 767 bytes: 191 of these characters.
            statement.execute(sql + ", ROW_FORMAT=DYNAMIC");
        }
    }

    /** Without the name of the table: one reason for several of them is one reason in the log. */
    private static String reason(Table table, SQLException error) {
        if (table.big() && (error.getErrorCode() == NOT_WHILE_IN_USE || error.getErrorCode() == NOT_WHILE_IN_USE_WITH_REASON)) {
            return megabytes(table.bytes()) + ", and nobody could write to it meanwhile: convert it by hand at a quiet time";
        }
        // The driver starts with the number of the connection.
        return String.valueOf(error.getMessage()).replaceFirst("^\\(conn=\\d+\\) ", "").replace(table.name(), "...");
    }

    private static String count(int tables) {
        return tables + (tables == 1 ? " database table" : " database tables");
    }

    private static String names(List<String> tables) {
        return tables.size() > NAMED_TABLES ? tables.size() + " tables" : String.join(", ", tables);
    }

    /**
     * The collation of the same name, so that names and ids compare as they
     * did: {@code latin1_swedish_ci} becomes {@code utf8mb4_swedish_ci}. The
     * default of utf8mb4 treats more letters as the same, and two rows whose
     * key only differed in one of them would collide.
     */
    private static String collation(Statement statement, Table table, Map<String, String> utf8mb4) {
        if (READ_TOGETHER.contains(table.name())) {
            for (String partner : READ_TOGETHER) {
                if (utf8mb4.containsKey(partner)) {
                    return utf8mb4.get(partner);
                }
            }
        }
        String kind = table.collation().substring(table.collation().indexOf('_') + 1);
        String same = "utf8mb4_" + kind;
        try (ResultSet known = statement.executeQuery("SELECT _utf8mb4'' COLLATE " + same)) {
            return same;
        } catch (SQLException e) {
            return kind.endsWith("bin") || kind.endsWith("_cs") ? "utf8mb4_bin" : "utf8mb4_unicode_ci";
        }
    }

    private static List<Table> read(Connection connection) throws SQLException {
        String own = OWN.stream().map(name -> "'" + name + "'").collect(Collectors.joining(", "));
        // Two statements instead of a join: old versions look through every database for one.
        Map<String, Set<String>> charsets = new TreeMap<>();
        Map<String, String> collations = new TreeMap<>();
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("SELECT TABLE_NAME, CHARACTER_SET_NAME, COLLATION_NAME "
                        + "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN (" + own + ") "
                        + "AND CHARACTER_SET_NAME <> 'utf8mb4'")) {
            while (result.next()) {
                charsets.computeIfAbsent(result.getString(1), table -> new TreeSet<>()).add(result.getString(2));
                collations.put(result.getString(1), result.getString(3));
            }
        }
        List<Table> tables = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("SELECT TABLE_NAME, TABLE_COLLATION, COALESCE(DATA_LENGTH, 0) + COALESCE(INDEX_LENGTH, 0) "
                        + "FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE' "
                        + "AND TABLE_NAME IN (" + own + ")")) {
            while (result.next()) {
                String name = result.getString(1);
                tables.add(new Table(name, collations.getOrDefault(name, result.getString(2)),
                        charsets.getOrDefault(name, Set.of()), result.getLong(3)));
            }
        }
        return tables;
    }

    private static Map<String, Set<String>> refusing(List<Table> tables) {
        return tables.stream().filter(table -> !table.charsets().isEmpty()).collect(Collectors.toMap(Table::name, Table::charsets));
    }

    /** One server at a time - not the lock of the migrations, whose holder others wait for only so long before they give up. */
    private static boolean lock(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT GET_LOCK(?, ?)")) {
            statement.setString(1, LOCK_NAME);
            statement.setInt(2, LOCK_TIMEOUT_SECONDS);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getInt(1) == 1;
            }
        }
    }

    private static void unlock(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            statement.setString(1, LOCK_NAME);
            statement.executeQuery().close();
        }
    }

    private static String megabytes(long bytes) {
        return Math.ceilDiv(bytes, 1024 * 1024) + " MB";
    }

    /**
     * @param collation of a column that is not utf8mb4, else of the table
     * @param charsets  of the columns that are not utf8mb4
     */
    private record Table(String name, String collation, Set<String> charsets, long bytes) {

        /** The collation of the table counts, too: it is what a column added later gets. */
        boolean complete() {
            return charsets.isEmpty() && (collation.startsWith("utf8mb4_") || collation.equals("binary"));
        }

        boolean big() {
            return bytes > BIG_BYTES;
        }
    }
}
