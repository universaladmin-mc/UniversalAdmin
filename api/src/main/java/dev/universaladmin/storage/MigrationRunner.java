package dev.universaladmin.storage;

import dev.universaladmin.core.id.Key;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sql.DataSource;

/**
 * Applies pending {@link Migration}s in version order and tracks what has
 * already run in a {@code schema_version} table.
 *
 * <p>Modules register theirs during {@code onLoad}
 * ({@code ModuleContext#registerMigration}); they run once every module had
 * the chance to, before the first one is enabled.
 */
public final class MigrationRunner {

    private static final String LOCK_NAME = "universaladmin_migrations";
    private static final int LOCK_TIMEOUT_SECONDS = 120;
    /** Of the ids of UniversalAdmin's own modules - no extension's module can have it. */
    private static final String BUILT_IN_NAMESPACE = "core";

    private final DataSource dataSource;
    private final Logger logger;
    private final List<Migration> migrations = new ArrayList<>();
    /** Migrations that failed since the server started - not tried again until their owner registers them again. */
    private final Set<String> failed = new HashSet<>();
    /** Who a migration was registered for - only what is known, a migration can also be registered without. */
    private final Map<String, Key> owners = new HashMap<>();
    private boolean ran;

    public MigrationRunner(DataSource dataSource, Logger logger) {
        this.dataSource = dataSource;
        this.logger = logger;
    }

    /**
     * Registers a migration. Registering the same migration class again (an
     * extension whose plugin was reloaded) replaces it, and tries it again if
     * it failed.
     *
     * <p>A migration registered after the migrations already ran - from a
     * module's {@code onEnable} instead of its {@code onLoad} - runs right
     * away, so its tables exist before the module uses them.
     *
     * @throws IllegalStateException if a <i>different</i> migration already uses the same version in the
     *                               same {@link Migration#namespace() namespace}
     */
    public synchronized void register(Migration migration) {
        register(migration, null);
    }

    /**
     * Like {@link #register(Migration)}, for the module {@code owner} - so a
     * failure can be put down to it, see {@link #runPendingByOwner()}. What
     * {@code ModuleContext#registerMigration} calls.
     *
     * @param owner the id of the module, {@code null} if there is none
     * @since 2.0
     */
    public synchronized void register(Migration migration, Key owner) {
        for (int i = 0; i < migrations.size(); i++) {
            Migration existing = migrations.get(i);
            if (existing.version() == migration.version() && existing.namespace().equals(migration.namespace())) {
                // By name: a reloaded plugin brings the same class from a new class loader.
                if (existing.getClass().getName().equals(migration.getClass().getName())) {
                    migrations.set(i, migration);
                    owners.put(id(migration), owner);
                    failed.remove(id(migration));
                    return;
                }
                throw new IllegalStateException("Migration version " + migration.version()
                        + (migration.namespace().isEmpty() ? "" : " of " + migration.namespace()) + " is used by both "
                        + existing.getClass().getName() + " and " + migration.getClass().getName());
            }
        }
        migrations.add(migration);
        owners.put(id(migration), owner);
        if (ran) {
            runPending();
        }
    }

    /**
     * Runs every registered migration that has not been applied yet, in
     * version order. Blocking JDBC work - must be called from a background
     * thread, never the Paper main thread. See docs/architecture/threading.md.
     *
     * <p>"Not applied yet" means: its version has no row in
     * {@code schema_version} - not "newer than the highest version applied".
     * A migration with a lower number can be added later (a new core
     * migration after the module migrations 1000+ ran, or an extension
     * installed afterwards) and must still run.
     *
     * <p>On MySQL/MariaDB several servers of a network may start at the same
     * time against one database; a named database lock makes them run the
     * migrations one after the other, so each one sees what the previous one
     * applied.
     *
     * <p>A failing migration with a {@link Migration#namespace() namespace}
     * ends that namespace only. It is reported once, to whoever triggered the
     * run it failed in, and then left out - the next extension to start does
     * not fail because of it.
     *
     * @throws IllegalStateException if a migration failed in this run
     */
    public synchronized void runPending() {
        run(null);
    }

    /**
     * Like {@link #runPending()}, for several modules at once: a failure in
     * the {@link Migration#namespace() namespace} of a module is returned
     * instead of thrown, so that whoever starts the modules can leave out
     * that one. A failure of the shared numbering, or of a migration
     * registered without an owner, is still thrown.
     *
     * @return the reason for every module whose migrations did not all run -
     *         empty if all is well
     * @throws IllegalStateException if a migration failed that belongs to nobody
     * @since 2.0
     */
    public synchronized Map<Key, RuntimeException> runPendingByOwner() {
        Map<Key, RuntimeException> failures = new LinkedHashMap<>();
        run(failures);
        return failures;
    }

    /** @param byOwner takes the failures that have an owner; {@code null} to throw every failure */
    private void run(Map<Key, RuntimeException> byOwner) {
        ran = true;
        // The shared numbering (UniversalAdmin's own tables) first - an
        // extension's migrations may build on them.
        List<Migration> ordered = new ArrayList<>(migrations);
        ordered.sort(Comparator.comparing((Migration migration) -> !migration.namespace().isEmpty())
                .thenComparing(Migration::namespace)
                .thenComparingInt(Migration::version));

        RuntimeException failure = null;
        try (Connection connection = dataSource.getConnection()) {
            boolean locked = lock(connection);
            try {
                ensureSchemaVersionTable(connection);
                Set<String> applied = appliedVersions(connection);
                // Namespaces that end here, with the reason if it came up in this run.
                Map<String, Optional<RuntimeException>> stopped = new HashMap<>();
                for (Migration migration : ordered) {
                    if (applied.contains(id(migration))) {
                        continue;
                    }
                    Key owner = byOwner == null ? null : owners.get(id(migration));
                    if (stopped.containsKey(migration.namespace())) {
                        if (owner != null) {
                            stopped.get(migration.namespace()).ifPresent(reason -> byOwner.putIfAbsent(owner, reason));
                        }
                        continue;
                    }
                    if (failed.contains(id(migration))) {
                        stopAfter(migration, Optional.empty(), stopped);
                        continue;
                    }
                    logger.info(() -> "Applying migration " + name(migration) + ": " + migration.description());
                    try {
                        apply(connection, migration);
                    } catch (SQLException | RuntimeException | LinkageError e) {
                        failed.add(id(migration));
                        if (migration.namespace().isEmpty()) {
                            throw e;
                        }
                        IllegalStateException named = new IllegalStateException("Migration " + name(migration) + " failed", e);
                        stopAfter(migration, Optional.of(named), stopped);
                        if (owner != null) {
                            byOwner.putIfAbsent(owner, named);
                        } else if (failure == null) {
                            failure = named;
                        } else {
                            failure.addSuppressed(named);
                        }
                    }
                }
            } finally {
                if (locked) {
                    unlock(connection);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to run database migrations", e);
        }
        if (failure != null) {
            throw new IllegalStateException("Failed to run database migrations", failure);
        }
    }

    /** An extension's later migrations build on the one that failed; the shared numbering has no such owner. */
    private static void stopAfter(Migration migration, Optional<RuntimeException> reason, Map<String, Optional<RuntimeException>> stopped) {
        if (!migration.namespace().isEmpty()) {
            stopped.put(migration.namespace(), reason);
        }
    }

    /**
     * Runs one migration and notes it as applied. With SQLite - which can
     * take a schema change back - both in one transaction for UniversalAdmin's
     * own ones, whichever numbering they use: a server killed halfway through
     * starts it again from the beginning, instead of failing on "duplicate
     * column" at every start from then on. MySQL/MariaDB commit every schema
     * change on their own.
     */
    private void apply(Connection connection, Migration migration) throws SQLException {
        boolean transaction = builtIn(migration) && product(connection).contains("sqlite");
        if (!transaction) {
            migration.migrate(connection);
            recordVersion(connection, migration);
            return;
        }
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            migration.migrate(connection);
            recordVersion(connection, migration);
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
        } catch (SQLException | RuntimeException | LinkageError e) {
            if (!connection.getAutoCommit()) {
                connection.rollback();
            }
            throw e;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    private boolean builtIn(Migration migration) {
        Key owner = owners.get(id(migration));
        return migration.namespace().isEmpty() || (owner != null && BUILT_IN_NAMESPACE.equals(owner.namespace()));
    }

    private static String product(Connection connection) throws SQLException {
        return connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
    }

    /** MySQL/MariaDB only - SQLite is one file for one server. */
    private boolean lock(Connection connection) throws SQLException {
        String product = product(connection);
        if (!product.contains("mysql") && !product.contains("mariadb")) {
            return false;
        }
        try (PreparedStatement statement = connection.prepareStatement("SELECT GET_LOCK(?, ?)")) {
            statement.setString(1, LOCK_NAME);
            statement.setInt(2, LOCK_TIMEOUT_SECONDS);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next() || result.getInt(1) != 1) {
                    throw new SQLException("Another server held the migration lock for more than " + LOCK_TIMEOUT_SECONDS + "s");
                }
            }
        }
        return true;
    }

    private void unlock(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            statement.setString(1, LOCK_NAME);
            statement.executeQuery().close();
        } catch (SQLException e) {
            // The lock also ends with the connection.
            logger.log(Level.FINE, "Could not release the migration lock", e);
        }
    }

    private void ensureSchemaVersionTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS schema_version (
                        version INTEGER PRIMARY KEY,
                        description VARCHAR(255) NOT NULL,
                        applied_at BIGINT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS ua_extension_migrations (
                        namespace VARCHAR(64) NOT NULL,
                        version INTEGER NOT NULL,
                        description VARCHAR(255) NOT NULL,
                        applied_at BIGINT NOT NULL,
                        PRIMARY KEY (namespace, version)
                    )
                    """);
        }
    }

    private static String id(String namespace, int version) {
        return namespace + ":" + version;
    }

    private static String id(Migration migration) {
        return id(migration.namespace(), migration.version());
    }

    private static String name(Migration migration) {
        return migration.namespace().isEmpty() ? Integer.toString(migration.version()) : id(migration);
    }

    private Set<String> appliedVersions(Connection connection) throws SQLException {
        Set<String> applied = new HashSet<>();
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT version FROM schema_version")) {
            while (resultSet.next()) {
                applied.add(id("", resultSet.getInt(1)));
            }
        }
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT namespace, version FROM ua_extension_migrations")) {
            while (resultSet.next()) {
                applied.add(id(resultSet.getString(1), resultSet.getInt(2)));
            }
        }
        return applied;
    }

    private void recordVersion(Connection connection, Migration migration) throws SQLException {
        if (migration.namespace().isEmpty()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO schema_version (version, description, applied_at) VALUES (?, ?, ?)")) {
                statement.setInt(1, migration.version());
                statement.setString(2, migration.description());
                statement.setLong(3, System.currentTimeMillis());
                statement.executeUpdate();
            }
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO ua_extension_migrations (namespace, version, description, applied_at) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, migration.namespace());
            statement.setInt(2, migration.version());
            statement.setString(3, migration.description());
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }
}
