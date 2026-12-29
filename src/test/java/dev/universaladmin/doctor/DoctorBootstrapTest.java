package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.Actor;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.config.ConfigMigrationRunner;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiRegistry;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.module.ModuleManager;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.network.DefaultNetworkService;
import dev.universaladmin.network.NetworkRepository;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.settings.YamlSettingsService;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.DatabaseType;
import dev.universaladmin.storage.StorageService;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import io.papermc.paper.plugin.configuration.PluginMeta;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import javax.sql.DataSource;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/** The whole of {@code /admin doctor} from the console: real checks on a real SQLite file, real texts, a real report file. */
class DoctorBootstrapTest {

    @TempDir
    Path folder;

    private final UniversalAdmin platform = mock(UniversalAdmin.class);
    private final Server server = mock(Server.class);
    private final CommandRegistry commands = new CommandRegistry();
    private final MessageService messages = RealMessages.load("en_US");
    private final ConsoleCommandSender console = mock(ConsoleCommandSender.class);
    private final List<String> answers = new ArrayList<>();
    private DataSource dataSource;
    private ActionExecutor executor;
    private ModuleManager moduleManager;
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void install() {
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        ConfigFile configFile = new ConfigFile(folder.resolve("config.yml"), YamlConfiguration::new,
                ConfigMigrationRunner.withBuiltInMigrations(logger), logger);
        configFile.load();
        SettingRegistry settingRegistry = new SettingRegistry();
        CoreSettings.registerAll(settingRegistry);
        SettingsService settings = new YamlSettingsService(settingRegistry, configFile, logger);
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("data.db"), folder);
        StorageService storage = mock(StorageService.class);
        when(storage.dataSource()).thenReturn(dataSource);
        when(storage.type()).thenReturn(DatabaseType.SQLITE);
        Plugin own = plugin("UniversalAdmin", "2.5.0", List.of());
        when(own.getServer()).thenReturn(server);
        when(own.getDataFolder()).thenReturn(folder.toFile());
        PluginManager plugins = mock(PluginManager.class);
        Plugin extension = plugin("TicketBridge", "0.3", List.of("UniversalAdmin"));
        when(extension.isEnabled()).thenReturn(false);
        when(plugins.getPlugins()).thenReturn(new Plugin[] {own, extension});
        when(server.getPluginManager()).thenReturn(plugins);
        when(server.getOnlineMode()).thenReturn(true);
        when(server.getName()).thenReturn("Paper");
        when(server.getVersion()).thenReturn("1.21.11-130");
        when(server.getMinecraftVersion()).thenReturn("1.21.11");
        ActionRegistry actions = new ActionRegistry();
        executor = new ActionExecutor(actions, mock(AuditService.class), logger);

        when(platform.plugin()).thenReturn(own);
        when(platform.version()).thenReturn("2.5.0");
        when(platform.logger()).thenReturn(logger);
        when(platform.scheduler()).thenReturn(new ImmediateScheduler());
        when(platform.services()).thenReturn(new ServiceRegistry());
        when(platform.settings()).thenReturn(settings);
        when(platform.settingRegistry()).thenReturn(settingRegistry);
        when(platform.storage()).thenReturn(storage);
        when(platform.moduleRegistry()).thenReturn(new ModuleRegistry());
        when(platform.messages()).thenReturn(messages);
        when(platform.actions()).thenReturn(actions);
        when(platform.actionExecutor()).thenReturn(executor);
        when(platform.guiPages()).thenReturn(new GuiRegistry());
        when(platform.guiFramework()).thenReturn(mock(GuiFramework.class));
        when(platform.commands()).thenReturn(commands);
        moduleManager = new ModuleManager(platform);
        doAnswer(call -> answers.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                .when(console).sendMessage(any(Component.class));

        DoctorBootstrap.install(platform, new DoctorBootstrap.Sources(configFile, mock(DefaultNetworkService.class),
                mock(NetworkRepository.class), moduleManager::failures, Map::of));
    }

    @AfterEach
    void cleanUp() throws Exception {
        bukkit.close();
        ((AutoCloseable) dataSource).close();
    }

    private static Plugin plugin(String name, String version, List<String> needs) {
        PluginMeta meta = mock(PluginMeta.class);
        when(meta.getVersion()).thenReturn(version);
        when(meta.getPluginDependencies()).thenReturn(needs);
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        when(plugin.getPluginMeta()).thenReturn(meta);
        when(plugin.isEnabled()).thenReturn(true);
        return plugin;
    }

    private List<String> run(String... arguments) {
        answers.clear();
        commands.find("doctor").orElseThrow().execute(new CommandInvocation(console, Actor.console(), "admin doctor", List.of(arguments),
                new CommandInvocation.CommandEnvironment(messages, executor, new ImmediateScheduler(), Logger.getAnonymousLogger())));
        return List.copyOf(answers);
    }

    @Test
    void theConsoleReadsTheFindingsAndOneLineForTheRest() {
        List<String> lines = run();

        // How many hints there are depends on the machine: a slow answer of the database, a full disk.
        assertTrue(lines.getFirst().startsWith("Doctor problems: 1, hints: "), lines.getFirst());
        assertTrue(lines.get(1).startsWith("● [Problem] Plugins: TicketBridge 0.3 belongs to UniversalAdmin but is not running."), lines.get(1));
        List<String> fine = lines.stream().filter(line -> line.startsWith("● [OK] ")).toList();
        assertEquals(1, fine.size(), lines::toString);
        for (String name : List.of("Modules", "config.yml", "Login", "Update", "Audit log", "Permissions")) {
            assertTrue(fine.getFirst().contains(name), () -> name + " is missing in " + fine);
        }
        assertTrue(lines.stream().anyMatch(line -> line.contains("Database")), lines::toString);
        assertFalse(String.join("\n", lines).contains("missing:"), "every check has its texts");
    }

    @Test
    void aModuleAddsItsLineUntilItIsDisabled() {
        Module bot = new Module() {
            @Override
            public ModuleDescriptor descriptor() {
                return ModuleDescriptor.builder(new ModuleId(Key.of("example", "bot")), "Bot").build();
            }

            @Override
            public void onEnable(ModuleContext context) {
                context.platform().messages().registerDefaults("en_US",
                        Map.of("example.name", "Discord bot", "example.offline", "Not connected. Check the token."));
                context.registerHealthCheck("connection", MessageKey.of("example.name"), () -> HealthResult.fail("example.offline"));
            }
        };

        moduleManager.loadAndEnable(bot, () -> { });
        assertTrue(run().contains("● [Problem] Discord bot: Not connected. Check the token."), answers::toString);

        moduleManager.disableAll();
        assertFalse(String.join("\n", run()).contains("Discord bot"));
    }

    @Test
    void theReportIsWrittenAndTheAnswerSaysToLookThroughIt() throws Exception {
        List<String> lines = run("report");

        assertEquals(1, lines.size());
        assertTrue(lines.getFirst().contains("doctor-report.txt. Look through it before you share it. Nothing was uploaded."), lines.getFirst());
        String report = Files.readString(folder.resolve("doctor-report.txt"));
        assertTrue(report.contains("Server: Paper 1.21.11-130\n"), report);
        assertTrue(report.contains("TicketBridge: 0.3 (not running)\n"), report);
        assertFalse(report.contains("missing:"), report);
    }

    @Test
    void somethingElseShowsTheUsage() {
        assertEquals(1, run("reprot").size());
        assertTrue(answers.getFirst().contains("[report]"), answers::toString);
        assertNotEquals(1, run().size());
    }
}
