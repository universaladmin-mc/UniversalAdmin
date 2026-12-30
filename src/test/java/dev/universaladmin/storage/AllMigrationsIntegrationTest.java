package dev.universaladmin.storage;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import dev.universaladmin.audit.AuditSchemaMigration;
import dev.universaladmin.audit.AuditSchemaMigrationV2;
import dev.universaladmin.modules.alerts.AlertsMigration;
import dev.universaladmin.modules.backups.BackupsMigration;
import dev.universaladmin.modules.backups.RestoreAskedNameMigration;
import dev.universaladmin.modules.moderation.ModerationPunishmentIndexMigration;
import dev.universaladmin.modules.moderation.ModerationPunishmentMigration;
import dev.universaladmin.modules.moderation.MuteKindMigration;
import dev.universaladmin.modules.moderation.PunishmentTemplateMigration;
import dev.universaladmin.modules.moderation.StaffModeSnapshotMigration;
import dev.universaladmin.modules.moderation.VanishStateMigration;
import dev.universaladmin.modules.moderation.alts.AltsMigration;
import dev.universaladmin.modules.moderation.importing.ImportRecordsMigration;
import dev.universaladmin.modules.moderation.notes.PlayerNotesMigration;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNotesMigration;
import dev.universaladmin.modules.notices.NoticesMigration;
import dev.universaladmin.modules.players.PlayerProfileIndexMigration;
import dev.universaladmin.modules.players.PlayerProfileMigration;
import dev.universaladmin.modules.players.PlayerSeenBeforeMigration;
import dev.universaladmin.modules.reports.ReportCommentsMigration;
import dev.universaladmin.modules.reports.ReportsMigration;
import dev.universaladmin.modules.reports.ReportsServerMigration;
import dev.universaladmin.modules.schedule.ScheduleMigration;
import dev.universaladmin.modules.server.MaintenanceScopeMigration;
import dev.universaladmin.modules.server.ServerMaintenanceMigration;
import dev.universaladmin.modules.whitelist.WhitelistMigration;
import dev.universaladmin.modules.whitelist.WhitelistScopeMigration;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Every real, production {@link Migration} registered together against one
 * fresh SQLite database - each migration already has its own focused test
 * (e.g. {@code WhitelistMigrationTest}), but nothing until now verified the
 * *whole set* applies together without a version collision or a migration
 * that implicitly depends on another module's schema being present. Also
 * covers the "upgrade" scenario release testing asked for: applying an
 * older subset of migrations first, then the full set later, mirrors an
 * admin updating the plugin and picking up a migration that didn't exist
 * yet on their previous install.
 */
class AllMigrationsIntegrationTest {

    @Test
    void everyBuiltInMigrationAppliesCleanlyToAFreshDatabaseAndIsIdempotent(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("fresh.db"), dir);
        try {
            MigrationRunner runner = new MigrationRunner(dataSource, Logger.getLogger("test"));
            registerAllBuiltInMigrations(runner);

            assertDoesNotThrow(runner::runPending);
            assertDoesNotThrow(runner::runPending); // a restart against an already-migrated DB must not re-apply or fail

            assertEquals(19, appliedMigrationCount(dataSource));
            assertEquals(8, appliedModuleMigrationCount(dataSource));
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    @Test
    void aMigrationAddedAfterAPreviousInstallStillAppliesOnTopOfExistingData(@TempDir Path dir) throws Exception {
        DatabaseConfig config = DatabaseConfig.sqlite("upgrade.db");
        DataSource dataSource = DataSourceFactory.create(config, dir);
        try {
            // Simulates a server already running an older UniversalAdmin
            // version that shipped every migration except the whitelist one.
            MigrationRunner previousVersion = new MigrationRunner(dataSource, Logger.getLogger("test"));
            previousVersion.register(new AuditSchemaMigration());
            previousVersion.register(new AuditSchemaMigrationV2());
            previousVersion.register(new PlayerProfileMigration());
            previousVersion.register(new PlayerProfileIndexMigration());
            previousVersion.register(new ModerationPunishmentMigration());
            previousVersion.register(new ModerationPunishmentIndexMigration());
            previousVersion.register(new VanishStateMigration());
            previousVersion.register(new StaffModeSnapshotMigration());
            previousVersion.register(new ServerMaintenanceMigration());
            previousVersion.runPending();
            assertEquals(9, appliedMigrationCount(dataSource));

            // The "upgrade": same database, a newer plugin build that also
            // registers the whitelist migration added since.
            MigrationRunner newVersion = new MigrationRunner(dataSource, Logger.getLogger("test"));
            registerAllBuiltInMigrations(newVersion);
            assertDoesNotThrow(newVersion::runPending);

            assertEquals(19, appliedMigrationCount(dataSource));
            assertEquals(8, appliedModuleMigrationCount(dataSource));
            try (Connection connection = dataSource.getConnection();
                    Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM whitelist_entries")) {
                resultSet.next();
                assertEquals(0, resultSet.getInt(1)); // table exists and is queryable, just empty
            }
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** A server that was killed before the version was written down runs the migration once more. */
    @Test
    void waitingMessagesAndAlertChoicesCanBeMigratedTwice(@TempDir Path dir) throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("twice.db"), dir);
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            for (Migration migration : List.of(new NoticesMigration(), new AlertsMigration())) {
                migration.migrate(connection);
                assertDoesNotThrow(() -> migration.migrate(connection));
            }
            statement.executeQuery("SELECT player_id FROM ua_player_notices INDEXED BY idx_player_notices_player WHERE player_id = ''").close();
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    /** MySQL knows no {@code CREATE INDEX IF NOT EXISTS}, so there the index has to come with the table. */
    @Test
    void theirIndexesArePartOfTheTableOnMySql() throws Exception {
        Connection connection = mock(Connection.class);
        DatabaseMetaData mysql = mock(DatabaseMetaData.class);
        when(mysql.getDatabaseProductName()).thenReturn("MariaDB");
        when(connection.getMetaData()).thenReturn(mysql);
        for (Migration migration : List.of(new NoticesMigration(), new AlertsMigration())) {
            Statement statement = mock(Statement.class);
            when(connection.createStatement()).thenReturn(statement);
            migration.migrate(connection);
            verify(statement).execute(startsWith("CREATE TABLE IF NOT EXISTS "));
            verify(statement).close();
            verifyNoMoreInteractions(statement);
        }
    }

    private void registerAllBuiltInMigrations(MigrationRunner runner) {
        runner.register(new AuditSchemaMigration());
        runner.register(new AuditSchemaMigrationV2());
        runner.register(new PlayerProfileMigration());
        runner.register(new PlayerProfileIndexMigration());
        runner.register(new PlayerSeenBeforeMigration());
        runner.register(new ModerationPunishmentMigration());
        runner.register(new ModerationPunishmentIndexMigration());
        runner.register(new VanishStateMigration());
        runner.register(new StaffModeSnapshotMigration());
        runner.register(new ServerMaintenanceMigration());
        runner.register(new WhitelistMigration());
        runner.register(new PlayerNotesMigration());
        runner.register(new ReportsMigration());
        runner.register(new ReportsServerMigration());
        runner.register(new ReportCommentsMigration());
        runner.register(new ImportRecordsMigration());
        runner.register(new MaintenanceScopeMigration());
        runner.register(new PunishmentTemplateMigration());
        runner.register(new MuteKindMigration());
        runner.register(new WhitelistScopeMigration());
        runner.register(new AltsMigration());
        runner.register(new ScheduleMigration());
        runner.register(new BackupsMigration());
        runner.register(new RestoreAskedNameMigration());
        runner.register(new PunishmentNotesMigration());
        runner.register(new NoticesMigration());
        runner.register(new AlertsMigration());
    }

    private int appliedMigrationCount(DataSource dataSource) throws Exception {
        return count(dataSource, "schema_version");
    }

    /** Built-in modules with a numbering of their own. */
    private int appliedModuleMigrationCount(DataSource dataSource) throws Exception {
        return count(dataSource, "ua_extension_migrations");
    }

    private int count(DataSource dataSource, String table) throws Exception {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }
}
