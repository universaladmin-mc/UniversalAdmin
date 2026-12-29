package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleResources;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.StorageService;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Without a table for the notes on punishments only those are off - a server without bans would be the wrong price. */
class PunishmentNotesTableTest {

    @TempDir
    private Path dir;
    private DataSource dataSource;
    private final List<LogRecord> log = new ArrayList<>();
    private final UniversalAdmin platform = mock(UniversalAdmin.class);
    private final Logger logger = Logger.getAnonymousLogger();

    @BeforeEach
    void setUp() {
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("notes.db"), dir);
        when(platform.scheduler()).thenReturn(new ImmediateScheduler());
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord line) {
                log.add(line);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    /** What happens between loading the module and enabling it; returns whether there are notes on punishments. */
    private boolean start() {
        MigrationRunner migrations = new MigrationRunner(dataSource, Logger.getAnonymousLogger());
        StorageService storage = mock(StorageService.class);
        when(storage.migrations()).thenReturn(migrations);
        when(storage.dataSource()).thenReturn(dataSource);
        when(platform.storage()).thenReturn(storage);
        ModuleContext context = new ModuleContext(ModerationModule.ID, platform, logger, mock(ModuleResources.class));
        new ModerationModule().onLoad(context);
        assertEquals(Map.of(), migrations.runPendingByOwner(), "a module that is left out");
        return ModerationModule.punishmentNotes(context).isPresent();
    }

    @AfterEach
    void tearDown() throws Exception {
        ((AutoCloseable) dataSource).close();
    }

    private void sql(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @Test
    void aTableThatCannotBeCreatedStopsNeitherTheModuleNorTheStart() throws SQLException {
        // Stands in for what goes wrong on a real database: the disk is full, the right to create a table is missing.
        sql("CREATE VIEW ua_punishment_notes AS SELECT 1");

        assertFalse(start());

        assertEquals(1, log.size());
        assertEquals(Level.SEVERE, log.getFirst().getLevel());
        assertTrue(log.getFirst().getMessage().startsWith("Notes on punishments are off"), log.getFirst().getMessage());
        assertTrue(log.getFirst().getMessage().contains("SQLITE_ERROR"), log.getFirst().getMessage());

        // The next start, with the cause gone.
        sql("DROP VIEW ua_punishment_notes");
        assertTrue(start());
        sql("SELECT note FROM ua_punishment_notes");
        assertEquals(1, log.size());
    }

    @Test
    void usuallyTheTableIsThere() throws SQLException {
        assertTrue(start());
        assertTrue(start(), "every later start");
        sql("SELECT note FROM ua_punishment_notes");
        assertEquals(List.of(), log);
    }
}
