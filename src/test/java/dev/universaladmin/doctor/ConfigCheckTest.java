package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.config.ConfigFileException;
import dev.universaladmin.config.ConfigMigrationRunner;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.YamlSettingsService;
import dev.universaladmin.storage.DatabaseType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** With real files and the real settings: what is written there and what the server really does. */
class ConfigCheckTest {

    private static final String BROKEN = "database:\n  type: mysql\n  password: hunter2\n\tbroken\n";

    @TempDir
    Path folder;

    private ConfigFile file;
    private YamlSettingsService settings;

    private static Logger quiet() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        return logger;
    }

    private void write(String yaml) throws IOException {
        Files.writeString(folder.resolve("config.yml"), yaml);
    }

    private ConfigCheck start(String yaml, SettingDefinition<?>... extensions) throws IOException {
        write(yaml);
        file = new ConfigFile(folder.resolve("config.yml"), YamlConfiguration::new, ConfigMigrationRunner.withBuiltInMigrations(quiet()),
                quiet());
        file.load();
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        for (SettingDefinition<?> definition : extensions) {
            registry.register(definition);
        }
        settings = new YamlSettingsService(registry, file, quiet());
        return new ConfigCheck(file, settings, settings::unusableValues);
    }

    private static List<String> summary(List<HealthResult> results) {
        return results.stream().map(result -> result.status() + " " + result.message()).toList();
    }

    private static DoctorLine line(HealthResult result) {
        return new DoctorLine(Key.core("config"), MessageKey.of("doctor.name.config"), result, true);
    }

    private static String german(HealthResult result) {
        return DoctorTexts.forViewer(RealMessages.load("de_DE")).text(line(result));
    }

    private static String report(HealthResult result) {
        return DoctorTexts.forReport(RealMessages.load("de_DE")).text(line(result));
    }

    @Test
    void whatIsInTheFileButNotInUseIsListed() throws IOException {
        ConfigCheck check = start("network:\n  enabled: false\n");
        assertEquals(List.of("OK doctor.config.ok"), summary(check.run()));

        write(Files.readString(folder.resolve("config.yml")).replace("enabled: false", "enabled: true"));
        assertEquals(List.of("WARN doctor.config.edited"), summary(check.run()));

        file.reload();
        settings.reload();
        List<HealthResult> reloaded = check.run();
        assertEquals(List.of("WARN doctor.config.restart"), summary(reloaded));
        assertTrue(reloaded.getFirst().arguments().getFirst().toString().contains("network.enabled"));
    }

    /** One wrong letter, and the server starts with an empty database: every ban is gone. */
    @Test
    void aTypingMistakeInTheDatabaseIsRedAndAnywhereElseYellow() throws IOException {
        List<HealthResult> lines = start("audit:\n  enabled: ja\ndatabase:\n  type: mysq1\n  host: db.example.com\n").run();

        assertEquals(DatabaseType.SQLITE, settings.get(CoreSettings.DATABASE_TYPE));
        assertEquals(List.of("FAIL doctor.config.ignored-database", "WARN doctor.config.ignored"), summary(lines));
        assertTrue(german(lines.getFirst()).startsWith("Der Wert von database.type ist nicht benutzbar, deshalb gilt dieser: sqlite."),
                german(lines.getFirst()));
        assertTrue(report(lines.getFirst()).startsWith("The value of database.type cannot be used, so this one applies: (not shown)."),
                report(lines.getFirst()));
        assertTrue(german(lines.get(1)).contains("audit.enabled"), german(lines.get(1)));
        assertFalse(german(lines.getFirst()).contains("mysq1"), "what somebody typed there by mistake can be a password");
    }

    /** With SQLite nobody asks for the port, so it cannot lead to the wrong database either. */
    @Test
    void aWrongPortIsOnlyRedForWhoUsesADatabaseServer() throws IOException {
        assertEquals(List.of("FAIL doctor.config.ignored-database"), summary(start("database:\n  type: mysql\n  port: many\n").run()));
        assertEquals(List.of("WARN doctor.config.ignored"), summary(start("database:\n  type: sqlite\n  port: many\n").run()));
    }

    /** It still runs with the right database, and that is the moment to say so. */
    @Test
    void aTypingMistakeWhileTheServerRunsWarnsOfTheNextStart() throws IOException {
        ConfigCheck check = start("database:\n  type: mysql\n");
        write("database:\n  type: mysq1\n");
        file.reload();
        settings.reload();

        HealthResult line = check.run().getFirst();

        assertEquals("FAIL doctor.config.ignored-database-later", summary(List.of(line)).getFirst());
        assertTrue(german(line).contains("Noch gilt dieser: mysql. Nach dem nächsten Neustart ist es dieser: sqlite."), german(line));
    }

    @Test
    void aSectionFullOfMistakesIsNotAWholePage() throws IOException {
        SettingDefinition<?>[] extensions = new SettingDefinition<?>[8];
        StringBuilder yaml = new StringBuilder("example:\n");
        for (int i = 0; i < extensions.length; i++) {
            boolean secret = i == 0;
            extensions[i] = SettingDefinition.builder(SettingKey.<Integer>of("example", "example.n" + i), SettingTypes.INTEGER, 4711)
                    .sensitive(secret).build();
            yaml.append("  n").append(i).append(": many\n");
        }

        List<HealthResult> lines = start(yaml.toString(), extensions).run();

        assertEquals(6, lines.size());
        assertTrue(german(lines.getFirst()).contains("gilt dieser: ******."), german(lines.getFirst()));
        assertTrue(german(lines.get(1)).contains("gilt dieser: 4711."), german(lines.get(1)));
        assertEquals("doctor.config.ignored-more", lines.getLast().message().value());
        assertEquals(List.of(3), lines.getLast().arguments());
    }

    @Test
    void aBrokenFileWhileTheServerRunsLeavesTheLastValues() throws IOException {
        ConfigCheck check = start("database:\n  type: mysql\n");
        write(BROKEN);
        assertThrows(ConfigFileException.class, file::reload);

        List<HealthResult> lines = check.run();

        assertEquals(List.of("FAIL doctor.config.broken"), summary(lines));
        assertEquals("Die Datei ist nicht benutzbar: In Zeile 4, Spalte 1 ist ein Fehler. Korrigiere sie und gib dann /admin reload ein."
                + " Wurde der Server schon so gestartet, starte ihn neu. Bis dahin gelten die letzten funktionierenden Werte.",
                german(lines.getFirst()), "no English sentence in between");
        assertFalse(report(lines.getFirst()).contains("hunter2"));

        ConfigCheck restarted = start(BROKEN);
        assertEquals(List.of("FAIL doctor.config.broken"), summary(restarted.run()), "from config-last-good.yml");
        assertEquals(DatabaseType.MYSQL, settings.get(CoreSettings.DATABASE_TYPE));
    }

    /** Then it is no comfort that something applies: it is the wrong database. */
    @Test
    void withoutACopyOfAGoodFileTheDefaultsApplyAndTheLineSaysSo() throws IOException {
        HealthResult line = start(BROKEN).run().getFirst();

        assertEquals(DatabaseType.SQLITE, settings.get(CoreSettings.DATABASE_TYPE));
        assertEquals("FAIL doctor.config.broken-defaults", summary(List.of(line)).getFirst());
        assertTrue(german(line).contains("mit den Standardwerten gestartet"), german(line));

        write("database:\n  type: mysql\n");
        file.reload();
        assertFalse(file.usingDefaults());
    }

    @Test
    void anEmptyFileIsCalledEmpty() throws IOException {
        start("database:\n  type: mysql\n");
        HealthResult line = start("").run().getFirst();

        assertTrue(german(line).startsWith("Die Datei ist nicht benutzbar: Sie ist leer"), german(line));
    }
}
