package dev.universaladmin.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class MigrationRunnerTest {

    @Test
    void appliesMigrationsInOrderExactlyOnce(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            MigrationRunner runner = new MigrationRunner(dataSource, Logger.getLogger("test"));
            runner.register(createTableMigration());
            runner.register(insertRowMigration());

            runner.runPending();
            runner.runPending(); // must be idempotent

            try (Connection connection = dataSource.getConnection();
                    Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM widgets")) {
                resultSet.next();
                assertEquals(1, resultSet.getInt(1));
            }
            // Each migration is recorded exactly once in schema_version, even
            // though runPending() above ran twice - proves migrations don't
            // silently re-apply on every plugin start.
            try (Connection connection = dataSource.getConnection();
                    Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM schema_version")) {
                resultSet.next();
                assertEquals(2, resultSet.getInt(1));
            }
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    private Migration createTableMigration() {
        return new Migration() {
            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "create widgets table";
            }

            @Override
            public void migrate(Connection connection) throws SQLException {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("CREATE TABLE widgets (id INTEGER PRIMARY KEY)");
                }
            }
        };
    }

    private Migration insertRowMigration() {
        return new Migration() {
            @Override
            public int version() {
                return 2;
            }

            @Override
            public String description() {
                return "seed one widget";
            }

            @Override
            public void migrate(Connection connection) throws SQLException {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("INSERT INTO widgets (id) VALUES (1)");
                }
            }
        };
    }

    @Test
    void aMigrationWithALowerVersionAddedLaterStillRuns(@TempDir Path dir) throws Exception {
        // The upgrade case: a server already applied 1 and 2 (think: module
        // migrations 1000+), then an update brings a new migration whose
        // number is lower than the highest one applied (a new core migration).
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            MigrationRunner first = new MigrationRunner(dataSource, Logger.getLogger("test"));
            first.register(createTableMigration());
            first.register(new Migration() {
                @Override
                public int version() {
                    return 1000;
                }

                @Override
                public String description() {
                    return "a module table";
                }

                @Override
                public void migrate(Connection connection) {
                }
            });
            first.runPending();

            MigrationRunner afterUpdate = new MigrationRunner(dataSource, Logger.getLogger("test"));
            afterUpdate.register(createTableMigration());
            afterUpdate.register(insertRowMigration());
            afterUpdate.runPending();

            try (Connection connection = dataSource.getConnection();
                    Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM widgets")) {
                resultSet.next();
                assertEquals(1, resultSet.getInt(1), "migration 2 must run although 1000 was applied before it existed");
            }
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    @org.junit.jupiter.api.Test
    void refusesTwoDifferentMigrationsWithTheSameVersionButIgnoresARepeat() {
        MigrationRunner runner = new MigrationRunner(null, java.util.logging.Logger.getLogger("test"));
        runner.register(new VersionedMigration(4242));
        runner.register(new VersionedMigration(4242));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> runner.register(new Migration() {
            @Override
            public int version() {
                return 4242;
            }

            @Override
            public String description() {
                return "clash";
            }

            @Override
            public void migrate(java.sql.Connection connection) {
            }
        }));
    }

    @Test
    void extensionsCountInTheirOwnNamespaceAndNeverTakeEachOthersNumbers(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            java.util.List<String> ran = new java.util.ArrayList<>();
            MigrationRunner runner = new MigrationRunner(dataSource, Logger.getLogger("test"));
            runner.register(new NamespacedMigration("alpha", 1, ran));
            runner.register(new NamespacedMigration("beta", 1, ran));
            runner.register(new VersionedMigration(1));
            runner.runPending();
            assertEquals(java.util.List.of("alpha:1", "beta:1"), ran);

            // A restart, and a server that only had alpha so far gets beta later: only what is new runs.
            MigrationRunner restarted = new MigrationRunner(dataSource, Logger.getLogger("test"));
            restarted.register(new NamespacedMigration("alpha", 1, ran));
            restarted.register(new NamespacedMigration("alpha", 2, ran));
            restarted.register(new NamespacedMigration("beta", 1, ran));
            restarted.runPending();
            assertEquals(java.util.List.of("alpha:1", "beta:1", "alpha:2"), ran);
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    @Test
    void aMigrationRegisteredAfterTheRunRunsRightAway(@TempDir Path dir) throws Exception {
        // A module that registers its migration in onEnable, after the start-up run (the nick module up to 1.9.0).
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            java.util.List<String> ran = new java.util.ArrayList<>();
            MigrationRunner runner = new MigrationRunner(dataSource, Logger.getLogger("test"));
            runner.register(new NamespacedMigration("early", 1, ran));
            runner.runPending();
            runner.register(new NamespacedMigration("late", 1, ran));

            assertEquals(java.util.List.of("early:1", "late:1"), ran);
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** One broken extension used to take every extension enabled after it down with it. */
    @Test
    void aFailingExtensionMigrationDoesNotStopTheNextExtension(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            java.util.List<String> ran = new java.util.ArrayList<>();
            MigrationRunner runner = new MigrationRunner(dataSource, Logger.getLogger("test"));
            runner.runPending();
            java.util.concurrent.atomic.AtomicBoolean broken = new java.util.concurrent.atomic.AtomicBoolean(true);
            assertThrows(IllegalStateException.class, () -> runner.register(new BrokenMigration("broken", 1, broken)));

            // Its own next version builds on the failed one and waits; the other extension is not affected.
            runner.register(new NamespacedMigration("broken", 2, ran));
            runner.register(new NamespacedMigration("fine", 1, ran));
            runner.runPending();
            assertEquals(java.util.List.of("fine:1"), ran);

            // The plugin is fixed and enabled again: tried again.
            broken.set(false);
            runner.register(new BrokenMigration("broken", 1, broken));
            runner.runPending();
            assertEquals(java.util.List.of("fine:1", "broken:2"), ran);
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** The server was killed (or the disk was full) halfway through a migration on its first start. */
    @Test
    void aMigrationThatStoppedHalfwayStartsAgainFromTheBeginning(@TempDir Path dir) throws Exception {
        stopsHalfwayAndStartsAgain(dir, "");
    }

    @Test
    void soDoesOneOfABuiltInModuleWithItsOwnNumbering(@TempDir Path dir) throws Exception {
        stopsHalfwayAndStartsAgain(dir, "core:backups");
    }

    private static void stopsHalfwayAndStartsAgain(Path dir, String namespace) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            java.util.concurrent.atomic.AtomicBoolean interrupted = new java.util.concurrent.atomic.AtomicBoolean(true);
            Migration twoSteps = new Migration() {
                @Override
                public int version() {
                    return 1;
                }

                @Override
                public String namespace() {
                    return namespace;
                }

                @Override
                public String description() {
                    return "two schema changes";
                }

                @Override
                public void migrate(Connection connection) throws SQLException {
                    try (Statement statement = connection.createStatement()) {
                        statement.execute("CREATE TABLE widgets (id INTEGER PRIMARY KEY)");
                        if (interrupted.get()) {
                            throw new SQLException("disk full");
                        }
                        statement.execute("ALTER TABLE widgets ADD COLUMN name TEXT");
                    }
                }
            };
            MigrationRunner first = new MigrationRunner(dataSource, Logger.getLogger("test"));
            first.register(twoSteps, Key.core("backups"));
            assertThrows(IllegalStateException.class, first::runPending);

            interrupted.set(false);
            MigrationRunner restarted = new MigrationRunner(dataSource, Logger.getLogger("test"));
            restarted.register(twoSteps, Key.core("backups"));
            restarted.runPending();

            try (Connection connection = dataSource.getConnection();
                    Statement statement = connection.createStatement()) {
                assertTrue(connection.getAutoCommit());
                statement.execute("INSERT INTO widgets (id, name) VALUES (1, 'x')");
            }
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** A new built-in module counts for itself: its failure is put down to it, everyone else's tables are there. */
    @Test
    void aFailureIsPutDownToTheModuleItBelongsTo(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            java.util.List<String> ran = new java.util.ArrayList<>();
            var broken = new java.util.concurrent.atomic.AtomicBoolean(true);
            MigrationRunner runner = new MigrationRunner(dataSource, Logger.getLogger("test"));
            runner.register(new NamespacedMigration("core:backups", 1, ran), Key.core("backups"));
            runner.register(new BrokenMigration("core:backups", 2, broken), Key.core("backups"));
            runner.register(new NamespacedMigration("core:backups", 3, ran), Key.core("backups"));
            runner.register(new NamespacedMigration("core:schedule", 1, ran), Key.core("schedule"));
            runner.register(new NamespacedMigration("", 1000, ran), Key.core("players"));

            Map<Key, RuntimeException> failures = runner.runPendingByOwner();

            assertEquals(java.util.List.of(":1000", "core:backups:1", "core:schedule:1"), ran);
            assertEquals(java.util.Set.of(Key.core("backups")), failures.keySet());
            assertEquals("Migration core:backups:2 failed", failures.get(Key.core("backups")).getMessage());
            // Reported once - an extension that starts later is not told about it.
            runner.register(new NamespacedMigration("late", 1, ran), Key.of("late", "main"));
            assertEquals(Map.of(), runner.runPendingByOwner());
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    @Test
    void aFailureThatBelongsToNobodyIsStillThrown(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("test.db"), dir);
        try {
            var broken = new java.util.concurrent.atomic.AtomicBoolean(true);
            MigrationRunner shared = new MigrationRunner(dataSource, Logger.getLogger("test"));
            shared.register(new BrokenMigration("", 1000, broken), Key.core("players"));
            assertThrows(IllegalStateException.class, shared::runPendingByOwner);

            MigrationRunner unowned = new MigrationRunner(dataSource, Logger.getLogger("test"));
            unowned.register(new BrokenMigration("somebody", 1, broken));
            assertThrows(IllegalStateException.class, unowned::runPendingByOwner);
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** What a plugin manager does: the same class again, from a new class loader. */
    @Test
    void aReloadedExtensionMayRegisterItsMigrationsAgain() throws Exception {
        MigrationRunner runner = new MigrationRunner(null, Logger.getLogger("test"));
        runner.register(new VersionedMigration(4242));

        Migration reloaded = (Migration) new ReloadingClassLoader().loadClass(VersionedMigration.class.getName())
                .getDeclaredConstructors()[0].newInstance(4242);

        org.junit.jupiter.api.Assertions.assertNotEquals(VersionedMigration.class, reloaded.getClass());
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> runner.register(reloaded));
    }

    private static final class ReloadingClassLoader extends ClassLoader {

        private ReloadingClassLoader() {
            super(MigrationRunnerTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.equals(VersionedMigration.class.getName())) {
                return super.loadClass(name, resolve);
            }
            try (java.io.InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                byte[] bytes = in.readAllBytes();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (java.io.IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }

    private record BrokenMigration(String namespace, int version, java.util.concurrent.atomic.AtomicBoolean broken) implements Migration {
        @Override
        public String description() {
            return "broken";
        }

        @Override
        public void migrate(Connection connection) throws SQLException {
            if (broken.get()) {
                throw new SQLException("syntax error");
            }
        }
    }

    private record NamespacedMigration(String namespace, int version, java.util.List<String> ran) implements Migration {
        @Override
        public String description() {
            return namespace + " " + version;
        }

        @Override
        public void migrate(java.sql.Connection connection) {
            ran.add(namespace + ":" + version);
        }
    }

    public record VersionedMigration(int version) implements Migration {
        @Override
        public String description() {
            return "test " + version;
        }

        @Override
        public void migrate(java.sql.Connection connection) {
        }
    }
}
