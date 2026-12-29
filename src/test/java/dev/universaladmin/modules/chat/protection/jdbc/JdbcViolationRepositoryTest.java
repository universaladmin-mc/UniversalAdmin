package dev.universaladmin.modules.chat.protection.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.modules.chat.protection.ChatViolationsMigration;
import dev.universaladmin.modules.chat.protection.ProtectionRule;
import dev.universaladmin.modules.chat.protection.Reaction;
import dev.universaladmin.modules.chat.protection.Surface;
import dev.universaladmin.modules.chat.protection.Violation;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/** A real SQLite file with the real migration. */
class JdbcViolationRepositoryTest {

    private static final TaskScheduler IMMEDIATE = new TaskScheduler() {
        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.completedFuture(task.get());
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    };
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private static final UUID STEVE = UUID.randomUUID();
    private static final UUID ALEX = UUID.randomUUID();

    @TempDir
    private Path dir;
    private DataSource dataSource;
    private JdbcViolationRepository repository;

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("violations.db"), dir);
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        migrations.register(new ChatViolationsMigration());
        migrations.runPending();
        repository = new JdbcViolationRepository(dataSource, IMMEDIATE);
    }

    @AfterEach
    void tearDown() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private void save(UUID player, ProtectionRule rule, String text, Instant at) {
        repository.save(new Violation(0, null, player, "Player", "Player", rule, Surface.CHAT, Reaction.BLOCK, text, "detail", at)).join();
    }

    @Test
    void returnsWhatWasSaved() {
        Violation violation = new Violation(0, "lobby", STEVE, "Steve", "Alex", ProtectionRule.STRETCHED, Surface.BOOK, Reaction.REPLACE,
                "nööööööö \uD83D\uDE00\nzweite Zeile", "ö", NOW);

        repository.save(violation).join();

        Violation loaded = repository.recent(null, 10).join().getFirst();
        assertTrue(loaded.id() > 0);
        assertEquals(new Violation(loaded.id(), "lobby", STEVE, "Steve", "Alex", ProtectionRule.STRETCHED, Surface.BOOK, Reaction.REPLACE,
                violation.text(), "ö", NOW), loaded);
    }

    @Test
    void listsTheNewestFirstByRuleAndByPlayer() {
        save(STEVE, ProtectionRule.CAPS, "one", NOW.minusSeconds(30));
        save(ALEX, ProtectionRule.CAPS, "two", NOW.minusSeconds(20));
        save(STEVE, ProtectionRule.WORDS, "three", NOW.minusSeconds(10));

        assertEquals(List.of("three", "two", "one"), texts(repository.recent(null, 10).join()));
        assertEquals(List.of("three", "two"), texts(repository.recent(null, 2).join()));
        assertEquals(List.of("two", "one"), texts(repository.recent(ProtectionRule.CAPS, 10).join()));
        assertEquals(List.of("three", "one"), texts(repository.byPlayer(STEVE, 10).join()));
    }

    /** With a database made for utf8mb3, an emoji would be an error otherwise. */
    @Test
    void theTableTakesEmojisOnMySqlWhateverTheDatabaseIsSetTo() throws SQLException {
        Connection connection = mock(Connection.class);
        DatabaseMetaData mysql = mock(DatabaseMetaData.class);
        when(mysql.getDatabaseProductName()).thenReturn("MySQL");
        when(connection.getMetaData()).thenReturn(mysql);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);

        new ChatViolationsMigration().migrate(connection);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement).execute(sql.capture());
        assertTrue(sql.getValue().strip().endsWith(") CHARACTER SET utf8mb4"), sql.getValue());
    }

    @Test
    void aWholeBookDoesNotFail() {
        save(STEVE, ProtectionRule.WORDS, "x".repeat(100_000), NOW);

        assertEquals(1, repository.recent(null, 10).join().size());
    }

    /** A server that was killed halfway through runs the migration again. */
    @Test
    void theMigrationCanRunAgain() throws Exception {
        save(STEVE, ProtectionRule.CAPS, "kept", NOW);

        try (var connection = dataSource.getConnection()) {
            new ChatViolationsMigration().migrate(connection);
        }

        assertEquals(List.of("kept"), texts(repository.recent(null, 10).join()));
    }

    @Test
    void deletesOnlyWhatIsOlder() {
        save(STEVE, ProtectionRule.CAPS, "old", NOW.minusSeconds(100));
        save(STEVE, ProtectionRule.CAPS, "new", NOW);

        assertEquals(1, repository.deleteBefore(NOW.minusSeconds(50)).join());
        assertEquals(List.of("new"), texts(repository.recent(null, 10).join()));
    }

    private static List<String> texts(List<Violation> violations) {
        return violations.stream().map(Violation::text).toList();
    }
}
