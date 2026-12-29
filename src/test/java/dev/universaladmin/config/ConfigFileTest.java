package dev.universaladmin.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SetSettingAction;
import dev.universaladmin.settings.SettingChange;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.YamlSettingsService;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigFileTest {

    private static final Logger LOGGER = Logger.getLogger("test");
    private static final String PROTECTION = "chat.protection.enabled";

    @TempDir
    Path directory;

    private Path path;
    private ConfigFile file;

    @BeforeEach
    void setUp() {
        path = directory.resolve("config.yml");
        file = configFile();
    }

    private ConfigFile configFile() {
        return new ConfigFile(path, ConfigFileTest::bundled, ConfigMigrationRunner.withBuiltInMigrations(LOGGER), LOGGER);
    }

    private static YamlConfiguration bundled() {
        YamlConfiguration config = new YamlConfiguration();
        try (InputStream in = ConfigFileTest.class.getResourceAsStream("/config.yml")) {
            config.loadFromString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | InvalidConfigurationException e) {
            throw new IllegalStateException(e);
        }
        return config;
    }

    /** A tab instead of spaces - the most common way to break a YAML file. */
    private static final String BROKEN = "config-version: 3\ndatabase:\n  password: secret\n\ttype: mysql\n";

    @Test
    void aFileWithAMistakeIsNotOverwrittenWithDefaultsAtStartup() throws IOException {
        Files.writeString(path, BROKEN);

        file.load();

        assertEquals(BROKEN, Files.readString(path));
        assertEquals("sqlite", file.config().getString("database.type"), "the defaults apply until it is fixed");
        ConfigFileException refused = assertThrows(ConfigFileException.class, file::save);
        assertTrue(refused.getMessage().contains("line 4"), refused.getMessage());
        assertEquals(BROKEN, Files.readString(path));
    }

    /** With the defaults a MySQL server would start on an empty SQLite file - without a single ban. */
    @Test
    void aBrokenFileAtStartupMeansTheSettingsOfTheLastStart() throws IOException {
        Files.writeString(path, "config-version: 3\ndatabase:\n  type: mysql\n  host: db.example.com\n");
        file.load();
        Files.writeString(path, BROKEN);
        ConfigFile restarted = configFile();

        restarted.load();

        assertEquals("mysql", restarted.config().getString("database.type"));
        assertEquals("db.example.com", restarted.config().getString("database.host"));
        assertThrows(ConfigFileException.class, restarted::save, "still refused, the owner's file is the one to fix");
        assertEquals(BROKEN, Files.readString(path));

        Files.writeString(path, "config-version: 3\ndatabase:\n  type: sqlite\n");
        restarted = configFile();
        restarted.load();
        assertEquals("sqlite", restarted.config().getString("database.type"), "a fixed file counts again");
    }

    /** What /admin doctor asks: is something in the file that the server does not know yet? */
    @Test
    void anEditThatWasNotReadYetIsNoticed() throws IOException {
        file.load();
        assertFalse(file.hasUnreadEdit());
        assertTrue(file.problem().isEmpty());

        String own = Files.readString(path);
        Files.writeString(path, own + "\n# a note\n");
        assertTrue(file.hasUnreadEdit());

        file.reload();
        assertFalse(file.hasUnreadEdit());

        file.config().set(PROTECTION, true);
        file.save();
        assertFalse(file.hasUnreadEdit(), "what the plugin wrote itself is no edit");

        Files.writeString(path, BROKEN);
        assertThrows(ConfigFileException.class, file::reload);
        assertEquals(ConfigFile.Problem.Kind.MISTAKE, file.problem().orElseThrow().kind());
        assertEquals(4, file.problem().orElseThrow().line());
        assertTrue(file.problem().orElseThrow().message().contains("line 4"));

        Files.writeString(path, own);
        file.reload();
        assertTrue(file.problem().isEmpty());
    }

    /** What a crash while saving or a full disk leaves behind. */
    @Test
    void anEmptiedFileIsNotFilledWithDefaults() throws IOException {
        Files.writeString(path, "config-version: 3\naudit:\n  retention-days: 90\n");
        file.load();
        Files.writeString(path, "");
        ConfigFile restarted = configFile();

        restarted.load();

        assertEquals(90, restarted.config().getInt("audit.retention-days"));
        assertEquals("", Files.readString(path));

        Files.delete(path);
        restarted = configFile();
        restarted.load();
        assertEquals(0, restarted.config().getInt("audit.retention-days"), "deleting it is how to start over");
        assertTrue(Files.exists(path));
    }

    @Test
    void anEmptyFileOnTheFirstStartIsFilled() throws IOException {
        Files.writeString(path, "");
        file.load();
        assertTrue(Files.readString(path).contains("retention-days: 0"));
        try (var left = Files.list(path.getParent())) {
            assertTrue(left.noneMatch(other -> other.toString().endsWith(".tmp")));
        }
    }

    @Test
    void aReloadWithAMistakeKeepsTheValuesInUse() throws IOException {
        Files.writeString(path, "config-version: 3\ngui:\n  page-size: 27\n");
        file.load();
        Files.writeString(path, BROKEN);

        assertThrows(ConfigFileException.class, file::reload);

        assertEquals(27, file.config().getInt("gui.page-size"));
        assertEquals(BROKEN, Files.readString(path));
        assertThrows(ConfigFileException.class, file::editable, "an in-game change must not write over it either");

        Files.writeString(path, "config-version: 3\ngui:\n  page-size: 36\n");
        file.reload();
        assertEquals(36, file.config().getInt("gui.page-size"));
        file.save();
    }

    @Test
    void anInGameChangeKeepsEditsMadeInTheFileMeanwhile() throws Exception {
        Files.writeString(path, "config-version: 3\n");
        file.load();
        YamlSettingsService settings = settings();
        // The owner edits the file and forgets /admin reload; then someone uses the settings menu.
        Files.writeString(path, Files.readString(path).replace("confirmations: true", "confirmations: false"));

        settings.set("audit.retention-days", "18");

        YamlConfiguration saved = YamlConfiguration.loadConfiguration(path.toFile());
        assertEquals(Boolean.FALSE, saved.get("gui.confirmations"));
        assertEquals(18, saved.getInt("audit.retention-days"));
        assertEquals(18, settings.get(CoreSettings.AUDIT_RETENTION_DAYS));
    }

    @Test
    void aChangeThatCannotBeSavedIsTakenBackAndReported() throws Exception {
        Files.writeString(path, "config-version: 3\naudit:\n  # Nearly a month.\n  retention-days: 27\n");
        file.load();
        SettingRegistry registry = registry();
        YamlSettingsService settings = new YamlSettingsService(registry, file, LOGGER);
        assertTrue(path.toFile().setWritable(false));
        try {
            ActionResult<SettingChange> result = new SetSettingAction(settings, registry, inline(), RealMessages.load("en_US"))
                    .execute(new ActionContext(Actor.console(), Source.COMMAND), new SetSettingAction.Input("audit.retention-days", "18")).join();

            ActionResult.Failure<SettingChange> failure = assertInstanceOf(ActionResult.Failure.class, result);
            assertEquals("settings.action.not-saved", failure.messageKey().value());
            assertEquals(27, settings.get(CoreSettings.AUDIT_RETENTION_DAYS));
            assertEquals(27, file.config().getInt("audit.retention-days"));
        } finally {
            path.toFile().setWritable(true);
        }
    }

    @Test
    void aReadOnlyOldFileIsUpgradedInMemoryOnly() throws IOException {
        Files.writeString(path, "config-version: 3\ngui:\n  page-size: 27\n");
        assertTrue(path.toFile().setWritable(false));
        try {
            file.load();
            assertEquals(27, file.config().getInt("gui.page-size"));
            assertEquals("sqlite", file.config().getString("database.type"));
        } finally {
            path.toFile().setWritable(true);
        }
    }

    /** Off after an update, on for a new server - and once somebody decided, that counts. */
    @Test
    void anUpdateLeavesTheChatProtectionOffUntilSomebodySwitchesItOn() throws Exception {
        List<String> console = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                console.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Supplier<ConfigFile> start = () -> {
            console.clear();
            ConfigFile started = new ConfigFile(path, ConfigFileTest::bundled, ConfigMigrationRunner.withBuiltInMigrations(LOGGER), logger);
            started.load();
            return started;
        };
        assertTrue(start.get().config().getBoolean(PROTECTION), "a new server");
        assertEquals(List.of(), console);

        Files.writeString(path, "config-version: 3\nchat:\n  staff-chat:\n    prefix: '#'\n");
        assertFalse(start.get().config().getBoolean(PROTECTION));
        assertEquals(Boolean.FALSE, YamlConfiguration.loadConfiguration(path.toFile()).get(PROTECTION));
        assertEquals(1, console.stream().filter(line -> line.contains("/admin filter on")).count(), console.toString());

        ConfigFile restarted = start.get();
        assertFalse(restarted.config().getBoolean(PROTECTION));
        assertEquals(List.of(), console, "said once");

        SettingRegistry registry = registry();
        registry.register(SettingDefinition.builder(SettingKey.of("test", PROTECTION), SettingTypes.BOOLEAN, true).build());
        new YamlSettingsService(registry, restarted, LOGGER).reset(PROTECTION);
        assertTrue(start.get().config().getBoolean(PROTECTION), "back to the default means on, after a restart too");
    }

    @Test
    void theNoticeNamesNoCommandOfAModuleThatIsOff() throws InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        assertTrue(ConfigCompletion.notices(config, List.of(PROTECTION)).getFirst().contains("/admin filter on"));

        config.set("modules.chat", false);
        String notice = ConfigCompletion.notices(config, List.of(PROTECTION)).getFirst();
        assertTrue(notice.contains("OFF") && notice.endsWith("(modules.chat)."), notice);
        assertFalse(notice.contains("/admin"), notice);
    }

    /** "enabled: aus" is not a yes, whatever the default says. */
    @Test
    void theChatProtectionIsOffWithAValueNobodyUnderstands() throws InvalidConfigurationException {
        SettingRegistry registry = registry();
        SettingKey<Boolean> key = SettingKey.of("test", PROTECTION);
        registry.register(SettingDefinition.builder(key, SettingTypes.BOOLEAN, true).build());
        List<String> console = new ArrayList<>();
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.setFilter(record -> {
            console.add(record.getMessage());
            return false;
        });
        for (String value : List.of("aus", "nö", "[1, 2]", "5")) {
            console.clear();
            YamlConfiguration config = new YamlConfiguration();
            config.loadFromString("chat:\n  protection:\n    enabled: " + value + "\n");

            assertFalse(new YamlSettingsService(registry, () -> config, logger).get(key), value);
            assertTrue(console.getFirst().contains(PROTECTION) && console.getFirst().endsWith("Using false until this is corrected."), console::toString);
        }
        YamlConfiguration missing = new YamlConfiguration();
        assertTrue(new YamlSettingsService(registry, () -> missing, logger).get(key), "a setting that is not there has its default");
    }

    @Test
    void theChatProtectionStaysOffIfTheFileCannotBeWrittenOrRead() throws IOException {
        Files.writeString(path, "config-version: 3\n");
        assertTrue(path.toFile().setWritable(false));
        try {
            file.load();
            assertFalse(file.config().getBoolean(PROTECTION));
        } finally {
            path.toFile().setWritable(true);
        }
        Files.writeString(path, BROKEN);

        ConfigFile restarted = configFile();
        restarted.load();

        assertFalse(restarted.config().getBoolean(PROTECTION));
    }

    @Test
    void windowsLineEndingsAndAnOldCodePageAreRead() throws IOException {
        Files.write(path, "config-version: 3\r\nmaintenance:\r\n  kick-message: \"Wir r\u00e4umen auf\"\r\n"
                .getBytes(Charset.forName("windows-1252")));

        file.load();

        assertEquals("Wir r\u00e4umen auf", file.config().getString("maintenance.kick-message"));
        assertEquals("Wir r\u00e4umen auf",
                YamlConfiguration.loadConfiguration(path.toFile()).getString("maintenance.kick-message"));
        assertFalse(Files.exists(directory.resolve("config.yml.tmp")));
    }

    @Test
    void aFileFromANewerVersionKeepsItsVersionNumber() throws IOException {
        Files.writeString(path, "config-version: 99\n");

        file.load();

        assertEquals(99, YamlConfiguration.loadConfiguration(path.toFile()).getInt("config-version"));
    }

    private static TaskScheduler inline() {
        return new TaskScheduler() {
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
    }

    private YamlSettingsService settings() {
        return new YamlSettingsService(registry(), file, LOGGER);
    }

    private static SettingRegistry registry() {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        return registry;
    }
}
