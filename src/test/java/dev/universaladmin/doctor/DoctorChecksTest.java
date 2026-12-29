package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.config.ConfigMigrationRunner;
import dev.universaladmin.doctor.DiskCheck.Disk;
import dev.universaladmin.doctor.ServerFacts.PluginFact;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.network.NetworkRepository;
import dev.universaladmin.network.NetworkRepository.ServerRow;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.YamlSettingsService;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** One section per check of the core: what is green, what is yellow or red, and what the line says. */
class DoctorChecksTest {

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final long MB = Sizes.MEGABYTE;
    private static final long GB = Sizes.GIGABYTE;

    @TempDir
    Path folder;

    private static List<String> summary(List<HealthResult> results) {
        return results.stream().map(result -> result.status() + " " + result.message()).toList();
    }

    // --- database -----------------------------------------------------------

    @Test
    void aDatabaseThatAnswersIsGreenWithItsTimeAndSize() throws Exception {
        DataSource dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("data.db"), folder);
        try (Connection connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE example (id INTEGER)");
        }
        try {
            HealthResult result = new DatabaseCheck(dataSource, folder.resolve("data.db")).run().getFirst();

            assertEquals("OK doctor.database.ok-file", summary(List.of(result)).getFirst());
            assertEquals("1 MB", result.arguments().get(1), "less than one is still shown as one");
        } finally {
            ((AutoCloseable) dataSource).close();
        }
    }

    @Test
    void aSlowDatabaseIsAHint() throws IOException {
        DatabaseCheck file = new DatabaseCheck(mock(DataSource.class), folder.resolve("data.db"));
        DatabaseCheck server = new DatabaseCheck(mock(DataSource.class), null);

        assertEquals(HealthStatus.OK, file.answered(499).status());
        assertEquals(List.of("WARN doctor.database.slow-file", "WARN doctor.database.slow-server", "OK doctor.database.ok-server"),
                summary(List.of(file.answered(500), server.answered(500), server.answered(3))));
    }

    @Test
    void aDatabaseWithAnErrorIsRedAndItsMessageStaysOutOfTheReport() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("Access denied for user 'admin'@'10.0.0.5'", "28000", 1045));

        HealthResult result = new DatabaseCheck(dataSource, null).run().getFirst();

        assertEquals("FAIL doctor.database.error", summary(List.of(result)).getFirst());
        PrivateText error = (PrivateText) result.arguments().getFirst();
        assertTrue(error.shown().contains("Access denied"));
        assertEquals("SQLException 28000/1045", error.inReport());
    }

    // --- disk ---------------------------------------------------------------

    private List<HealthResult> disk(Disk server, Disk plugin) throws IOException {
        Path serverFolder = Path.of("server");
        return new DiskCheck(serverFolder, Path.of("plugin"), path -> path.equals(serverFolder) ? server : plugin).run();
    }

    @Test
    void freeSpaceIsCheckedOncePerDisk() throws IOException {
        assertEquals(List.of("OK doctor.disk.ok"), summary(disk(new Disk("c", 2 * GB), new Disk("c", 2 * GB))));
        assertEquals(List.of("WARN doctor.disk.low"), summary(disk(new Disk("c", 2 * GB - 1), new Disk("c", 2 * GB - 1))));
        assertEquals(List.of("OK doctor.disk.ok", "FAIL doctor.disk.almost-full"),
                summary(disk(new Disk("c", 90 * GB), new Disk("d", 499 * MB))));
        assertEquals(List.of("WARN doctor.disk.low"), summary(disk(new Disk("c", 500 * MB), new Disk("c", 500 * MB))));
    }

    @Test
    void theRealDiskAnswers() throws IOException {
        assertEquals(1, DiskCheck.of(folder, folder).run().size());
    }

    @Test
    void sizesAreWholeNumbers() {
        assertEquals("0 MB", Sizes.text(0));
        assertEquals("312 MB", Sizes.text(312 * MB));
        assertEquals("10239 MB", Sizes.text(10 * GB - MB));
        assertEquals("48 GB", Sizes.text(48 * GB + 700 * MB));
    }

    // --- login, update, audit, permissions ----------------------------------

    private static ServerFacts facts(boolean onlineMode, int operators, PluginFact... plugins) {
        return new ServerFacts(onlineMode, operators, List.of(plugins));
    }

    private static PluginFact plugin(String name, boolean running) {
        return new PluginFact(name, "1.0", running, false);
    }

    @Test
    void offlineModeIsRedUnlessAProxyChecksTheAccounts() {
        assertEquals(List.of("OK doctor.login.ok"), summary(SetupChecks.login(facts(true, 0), false)));
        assertEquals(List.of("OK doctor.login.ok-proxy"), summary(SetupChecks.login(facts(false, 0), true)));
        assertEquals(List.of("FAIL doctor.login.offline"), summary(SetupChecks.login(facts(false, 0), false)));
    }

    @Test
    void aDownloadedUpdateWaitsForTheRestart() {
        assertEquals(List.of("OK doctor.update.ok"), summary(SetupChecks.update(Map.of())));

        HealthResult waiting = SetupChecks.update(Map.of("UniversalAdmin", "2.6.0", "Discord", "1.4.0")).getFirst();

        assertEquals(HealthStatus.WARN, waiting.status());
        assertEquals(List.of("Discord 1.4.0, UniversalAdmin 2.6.0"), waiting.arguments());
    }

    @Test
    void anAuditLogThatIsOffIsAHint() {
        assertEquals(List.of("OK doctor.audit.ok"), summary(SetupChecks.audit(true)));
        assertEquals(List.of("WARN doctor.audit.off"), summary(SetupChecks.audit(false)));
    }

    @Test
    void severalOperatorsWithoutAPermissionPluginAreAHint() {
        assertEquals(List.of("WARN doctor.permissions.only-operators"),
                summary(SetupChecks.permissions(facts(true, 2, plugin("Essentials", true)))));
        assertEquals(List.of("WARN doctor.permissions.only-operators"),
                summary(SetupChecks.permissions(facts(true, 2, plugin("LuckPerms", false)))), "one that does not run is none");
        assertEquals(List.of("OK doctor.permissions.not-needed"), summary(SetupChecks.permissions(facts(true, 1))));

        HealthResult present = SetupChecks.permissions(facts(true, 5, plugin("LuckPerms", true))).getFirst();
        assertEquals(HealthStatus.OK, present.status());
        assertEquals(List.of("LuckPerms", 5), present.arguments());
    }

    // --- plugins ------------------------------------------------------------

    @Test
    void pluginsThatDoNotRunAndPluginsWithErrorsAreListed() throws Exception {
        PluginErrors errors = new PluginErrors(CLOCK);
        ServerFacts facts = facts(true, 0, plugin("Essentials", true), plugin("Broken", false), plugin("Old", false),
                new PluginFact("TicketBridge", "0.3", false, true));

        List<HealthResult> results = new PluginCheck(() -> facts, errors, CLOCK).run();

        assertEquals(List.of("FAIL doctor.plugins.extension-stopped", "WARN doctor.plugins.stopped"), summary(results));
        assertEquals(List.of("TicketBridge", "0.3"), results.getFirst().arguments());
        assertEquals(List.of("Broken, Old"), results.get(1).arguments());
        assertEquals(List.of("OK doctor.plugins.ok"),
                summary(new PluginCheck(() -> facts(true, 0, plugin("Essentials", true)), errors, CLOCK).run()));
    }

    // --- network ------------------------------------------------------------

    private static ServerRow server(String name, String version, Duration silentFor) {
        return new ServerRow(name, 0, 20, 20, version, NOW.minus(Duration.ofDays(30)), NOW.minus(silentFor));
    }

    /** @param offset how far the database's clock is ahead; the rows are in its time */
    private static List<HealthResult> network(Duration offset, ServerRow... servers) throws Exception {
        NetworkRepository repository = mock(NetworkRepository.class);
        when(repository.clockOffset()).thenReturn(CompletableFuture.completedFuture(offset));
        when(repository.servers()).thenReturn(CompletableFuture.completedFuture(List.of(servers)));
        Clock ownClock = Clock.fixed(NOW.minus(offset), ZoneOffset.UTC);
        return new NetworkCheck(true, true, () -> "lobby", repository, ownClock).run();
    }

    @Test
    void withoutNetworkModeThereIsNoLineAndWithSqliteItIsRed() throws Exception {
        NetworkRepository unused = mock(NetworkRepository.class);

        assertTrue(new NetworkCheck(false, false, () -> "lobby", unused, CLOCK).run().isEmpty());
        assertEquals(List.of("FAIL doctor.network.needs-server"),
                summary(new NetworkCheck(true, false, () -> "lobby", unused, CLOCK).run()));
    }

    @Test
    void aNetworkWhereEverybodyReportsIsGreen() throws Exception {
        assertEquals(List.of("OK doctor.network.ok"), summary(network(Duration.ofSeconds(-4),
                server("lobby", "2.5.0", Duration.ofSeconds(4)), server("survival", "2.5.0", Duration.ofSeconds(20)),
                server("sold-last-year", "1.0.0", Duration.ofDays(8)))));
    }

    @Test
    void aSilentServerIsAHintThatNamesItOnlyOnThePage() throws Exception {
        List<HealthResult> results = network(Duration.ZERO, server("lobby", "2.5.0", Duration.ofSeconds(90)),
                server("survival", "2.4.0", Duration.ofMinutes(125)), server("creative", "2.5.0", Duration.ofSeconds(31)));

        assertEquals(List.of("WARN doctor.network.silent", "WARN doctor.network.silent"), summary(results),
                "not this server itself, and the version of one that is off does not count");
        assertEquals(List.of(PrivateText.of("survival"), "2h"), results.getFirst().arguments());
        assertEquals(List.of(PrivateText.of("creative"), "31s"), results.get(1).arguments());
    }

    @Test
    void differentVersionsAndClocksAreHints() throws Exception {
        List<HealthResult> behind = network(Duration.ofSeconds(6), server("lobby", "2.5.0", Duration.ZERO),
                server("survival", "2.4.1", Duration.ofSeconds(3)));

        assertEquals(List.of("WARN doctor.network.versions", "WARN doctor.network.clock-behind"), summary(behind));
        assertEquals(List.of(new PrivateText("lobby 2.5.0, survival 2.4.1", "2.4.1, 2.5.0")), behind.getFirst().arguments());
        assertEquals(List.of(6L), behind.get(1).arguments());
        assertEquals(List.of("WARN doctor.network.clock-ahead"), summary(network(Duration.ofSeconds(-60))));
    }

    // --- config.yml ---------------------------------------------------------

    @Test
    void whatIsInConfigYmlButNotInUseIsListed() throws IOException {
        Path path = folder.resolve("config.yml");
        Files.writeString(path, "network:\n  enabled: false\ndatabase:\n  password: secret\n");
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        ConfigFile file = new ConfigFile(path, YamlConfiguration::new, ConfigMigrationRunner.withBuiltInMigrations(logger), logger);
        file.load();
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        YamlSettingsService settings = new YamlSettingsService(registry, file, logger);
        ConfigCheck check = new ConfigCheck(file, settings);
        assertEquals(List.of("OK doctor.config.ok"), summary(check.run()));

        String edited = Files.readString(path).replace("enabled: false", "enabled: true");
        Files.writeString(path, edited);
        assertEquals(List.of("WARN doctor.config.edited"), summary(check.run()));

        file.reload();
        settings.reload();
        List<HealthResult> reloaded = check.run();
        assertEquals(List.of("WARN doctor.config.restart"), summary(reloaded));
        assertTrue(reloaded.getFirst().arguments().getFirst().toString().contains("network.enabled"));

        Files.writeString(path, edited + "\ndatabase:\n  password: hunter2\n\tbroken");
        try {
            file.reload();
        } catch (RuntimeException expected) {
            // what /admin reload answers
        }
        HealthResult broken = check.run().getFirst();
        assertEquals("FAIL doctor.config.broken", summary(List.of(broken)).getFirst());
        assertFalse(broken.arguments().toString().contains("hunter2"));
    }
}
