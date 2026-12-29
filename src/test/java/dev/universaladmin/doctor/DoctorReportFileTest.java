package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.doctor.ServerFacts.PluginFact;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleFailure;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.YamlSettingsService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** People attach this file to a public issue: whatever is planted somewhere must not come out of it. */
class DoctorReportFileTest {

    /** Everything that must never leave the server, each in the place it could come from. */
    private static final List<String> SECRETS = List.of("db-host-secret", "33061", "db-name-secret", "db-user-secret", "db-pass-secret",
            "token-sensitive", "token-unmarked", "list-secret", "Herobrine", "203.0.113.7", "exception-secret", "static-init-secret",
            "check-secret", "server-name-secret", "config-secret", "kick-secret", "sentence-secret", "123456789012345678", "4711");

    private static final SettingKey<String> TOKEN = SettingKey.of("example", "example.token");
    private static final SettingKey<String> FORGOTTEN = SettingKey.of("example", "example.webhook");
    private static final SettingKey<List<String>> NAMES = SettingKey.of("example", "example.names");
    private static final SettingKey<Integer> LIMIT = SettingKey.of("example", "example.limit");
    private static final SettingKey<Long> OWNER = SettingKey.of("example", "example.owner-id");

    @TempDir
    Path folder;

    private final MessageService messages = RealMessages.load("de_DE");
    private final SettingRegistry registry = new SettingRegistry();
    private final ModuleRegistry modules = new ModuleRegistry();
    private final Map<ModuleId, ModuleFailure> failures = new LinkedHashMap<>();

    private static DoctorLine own(String check, HealthResult result) {
        return new DoctorLine(Key.core(check), MessageKey.of("doctor.name." + check), result, true);
    }

    private void failed(String name, ModuleFailure.Reason reason, Set<ModuleId> missing, Throwable error) {
        ModuleId id = new ModuleId(Key.of("example", name));
        modules.register(new Module() {
            @Override
            public ModuleDescriptor descriptor() {
                return ModuleDescriptor.builder(id, "Example " + name).build();
            }

            @Override
            public void onEnable(ModuleContext context) {
            }
        });
        failures.put(id, new ModuleFailure(reason, missing, error));
    }

    private String report() throws Exception {
        CoreSettings.registerAll(registry);
        registry.register(SettingDefinition.builder(TOKEN, SettingTypes.STRING, "").sensitive(true).build());
        registry.register(SettingDefinition.builder(FORGOTTEN, SettingTypes.STRING, "").build());
        registry.register(SettingDefinition.builder(NAMES, SettingTypes.STRING_LIST, List.of()).build());
        registry.register(SettingDefinition.builder(LIMIT, SettingTypes.INTEGER, 5).build());
        registry.register(SettingDefinition.builder(OWNER, SettingTypes.LONG, 0L).build());
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString("""
                general:
                  language: de_DE
                database:
                  type: mysql
                  host: db-host-secret
                  port: 33061
                  database: db-name-secret
                  username: db-user-secret
                  password: db-pass-secret
                maintenance:
                  kick-message: kick-secret
                network:
                  server-name: server-name-secret
                example:
                  token: token-sensitive
                  webhook: https://discord.com/api/webhooks/token-unmarked
                  names: [list-secret, Herobrine]
                  limit: 5
                  owner-id: 123456789012345678
                audit:
                  retention-days: 36
                """);
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        YamlSettingsService settings = new YamlSettingsService(registry, () -> config, logger);

        failed("dependency", ModuleFailure.Reason.DEPENDENCY, Set.of(new ModuleId(Key.of("example", "missing"))), null);
        failed("tables", ModuleFailure.Reason.TABLES, Set.of(), new IllegalStateException("Migration failed",
                new SQLException("Access denied for user 'exception-secret'@'203.0.113.7'", "28000", 1045)));
        failed("error", ModuleFailure.Reason.ERROR, Set.of(), new IllegalStateException("No player Herobrine, exception-secret"));
        failed("version", ModuleFailure.Reason.ERROR, Set.of(), new NoClassDefFoundError("dev/universaladmin/Gone"));
        NoClassDefFoundError init = new NoClassDefFoundError("Could not initialize class dev.example.Config");
        init.initCause(new ExceptionInInitializerError("Exception java.lang.IllegalStateException: static-init-secret"));
        failed("static", ModuleFailure.Reason.ERROR, Set.of(), init);

        messages.registerDefaults("en_US", Map.of("example.name", "Bot", "example.bot", "Cannot reach {0} as {1}"));
        DoctorReport doctor = new DoctorReport(List.of(
                own("network", HealthResult.warn("doctor.network.silent", PrivateText.of("server-name-secret"), "2h")),
                own("config", HealthResult.fail("doctor.config.ignored-database", "database.type", PrivateText.of("config-secret"))),
                own("database", HealthResult.fail("doctor.database.error",
                        ErrorText.of(new SQLException("host db-host-secret is not allowed", "08001", 7)))),
                own("audit", HealthResult.ok("doctor.audit.ok")),
                new DoctorLine(Key.of("example", "bot"), MessageKey.of("example.name"),
                        HealthResult.warn("example.bot", "203.0.113.7", "check-secret"), false),
                new DoctorLine(Key.of("example", "web"), MessageKey.of("example.name"),
                        HealthResult.fail("Login to 203.0.113.7 failed: sentence-secret"), false),
                new DoctorLine(Key.of("example", "door"), MessageKey.of("sentence-secret"),
                        HealthResult.fail("example.bot", 4711, HealthResult.harmless("2.0")), false)));

        return new DoctorReportFile(folder, messages).text(Instant.parse("2026-12-29T12:00:00.123Z"),
                new DoctorReportFile.Versions("2.5.0", "Paper 1.21.11-130", "1.21.11", "21.0.9 (Eclipse Adoptium)", "Linux 6.8 amd64",
                        "MYSQL", false),
                doctor, modules, failures,
                List.of(new PluginFact("LuckPerms", "5.5.0", true, false), new PluginFact("Shop", "1.0", false, false)),
                registry.all(),
                registry.all().stream().map(definition -> definition.key().configPath()).filter(path -> !path.startsWith("example."))
                        .collect(Collectors.toSet()), settings);
    }

    @Test
    void nothingPlantedComesOut() throws Exception {
        String report = report();

        for (String secret : SECRETS) {
            assertFalse(report.contains(secret), () -> secret + " is in the report:\n" + report);
        }
    }

    @Test
    void itSaysWhatSomebodyWhoHelpsWantsToKnow() throws Exception {
        List<String> lines = report().lines().toList();

        for (String expected : List.of(
                "UniversalAdmin doctor report, 2026-12-29T12:00:00Z",
                "UniversalAdmin: 2.5.0", "Server: Paper 1.21.11-130", "Database: MYSQL", "Network mode: off",
                "[OK] Audit log: on",
                "example:dependency: DISCOVERED", "  needs [example:missing]",
                "  SQLException 28000/1045", "  IllegalStateException", "  NoClassDefFoundError: dev/universaladmin/Gone",
                "LuckPerms: 5.5.0", "Shop: 1.0 (not running)",
                "general.language: de_DE", "database.type: mysql", "database.host: (not shown)", "database.port: (not shown)",
                "database.password: (not shown)", "example.token: (not shown)", "example.webhook: (changed, not shown)",
                "example.names: (changed, not shown)", "example.limit: (default)", "example.owner-id: (changed, not shown)",
                "audit.retention-days: 36", "audit.enabled: true",
                "commands.shortcuts.disabled: (default)")) {
            assertTrue(lines.contains(expected), () -> expected + " is missing in:\n" + String.join("\n", lines));
        }
        assertTrue(lines.stream().anyMatch(line -> line.contains("Look through it before you share it")));
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("[Problem] Database: The database reports an error: SQLException 08001/7.")));
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("[Hint] Bot: Cannot reach (not shown) as (not shown)")));
        assertTrue(lines.contains("[Problem] Bot: (not shown)"), "a sentence instead of a key");
        assertTrue(lines.contains("[Problem] (not shown): Cannot reach (not shown) as 2.0"));
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("[Problem] config.yml: The value of database.type cannot be used,")));
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("  at dev.universaladmin.doctor.DoctorReportFileTest")));
    }

    @Test
    void theLastReportIsReplaced() throws IOException {
        DoctorReportFile file = new DoctorReportFile(folder, messages);
        file.write("one, and a lot longer");

        Path written = file.write("two");

        assertEquals("two", Files.readString(written));
        assertEquals(folder.resolve("doctor-report.txt"), written);
        try (var files = Files.list(folder)) {
            assertEquals(1, files.count(), "nothing is left next to it");
        }
    }
}
