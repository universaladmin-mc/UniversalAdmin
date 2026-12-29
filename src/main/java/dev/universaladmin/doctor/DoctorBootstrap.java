package dev.universaladmin.doctor;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.health.HealthCheckRegistry;
import dev.universaladmin.module.ModuleFailure;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.network.DefaultNetworkService;
import dev.universaladmin.network.NetworkRepository;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.storage.DatabaseType;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.bukkit.Server;

/** Puts {@code /admin doctor} together: the core's checks, the ones modules add, the command and the page. */
public final class DoctorBootstrap {

    /** For the report file - a check is interrupted before that. */
    private static final long FACTS_LIMIT_SECONDS = 2 * DoctorService.TIME_LIMIT.toSeconds();

    private DoctorBootstrap() {
    }

    /**
     * What the doctor looks at besides the platform.
     *
     * @param moduleFailures why modules did not start
     * @param stagedUpdates  the downloaded version per plugin that waits for the restart
     */
    public record Sources(ConfigFile configFile, DefaultNetworkService network, NetworkRepository networkRepository,
            Supplier<Map<ModuleId, ModuleFailure>> moduleFailures, Supplier<Map<String, String>> stagedUpdates) {
    }

    /** Before the modules load: they register their checks, and what they throw is counted from here on. */
    public static void install(UniversalAdmin platform, Sources sources) {
        Server server = platform.plugin().getServer();
        PluginErrors errors = new PluginErrors(Clock.systemUTC());
        server.getPluginManager().registerEvents(errors, platform.plugin());

        HealthCheckRegistry registered = new HealthCheckRegistry();
        platform.services().register(HealthCheckRegistry.class, registered);
        Callable<ServerFacts> facts = () -> platform.scheduler()
                .supplyOnMainThread(() -> ServerFacts.read(server, platform.plugin().getName()))
                .get(FACTS_LIMIT_SECONDS, TimeUnit.SECONDS);
        List<DoctorCheck> own = checks(platform, sources, facts, errors);
        DoctorService doctor = new DoctorService(
                () -> Stream.concat(own.stream(), registered.all().stream().map(DoctorCheck::of)).toList(),
                DoctorService.TIME_LIMIT, platform.logger());

        DoctorReportFile file = new DoctorReportFile(dataFolder(platform), platform.messages());
        platform.actions().register(ActionDefinition.builder(new DoctorActions.Run(platform.scheduler(), doctor))
                .permission(CorePermissions.DOCTOR).notAudited().build());
        platform.actions().register(ActionDefinition.builder(new DoctorActions.Report(platform.scheduler(),
                        () -> file.write(file.text(Instant.now(), versions(platform, sources), doctor.examine(), platform.moduleRegistry(),
                                sources.moduleFailures().get(), facts.call().plugins(), platform.settingRegistry().all(), platform.settings()))))
                .permission(CorePermissions.DOCTOR).notAudited().build());

        DoctorPage page = new DoctorPage(platform.guiFramework(), platform.messages(), platform.scheduler(), platform.actionExecutor());
        platform.guiPages().register(page);
        platform.commands().register(new DoctorCommand(page));
    }

    private static List<DoctorCheck> checks(UniversalAdmin platform, Sources sources, Callable<ServerFacts> facts, PluginErrors errors) {
        SettingsService settings = platform.settings();
        Clock clock = Clock.systemUTC();
        Path sqlite = platform.storage().type() == DatabaseType.SQLITE
                ? dataFolder(platform).resolve(settings.get(CoreSettings.DATABASE_FILE)) : null;
        return List.of(
                DoctorCheck.core("database", new DatabaseCheck(platform.storage().dataSource(), sqlite),
                        DatabaseCheck.UNANSWERED),
                DoctorCheck.core("modules", new ModuleCheck(platform.moduleRegistry(), sources.moduleFailures())),
                DoctorCheck.core("config", new ConfigCheck(sources.configFile(), settings)),
                DoctorCheck.core("login", () -> SetupChecks.login(facts.call(), sources.network().behindProxy())),
                DoctorCheck.core("disk", DiskCheck.of(Path.of("").toAbsolutePath(), dataFolder(platform))),
                DoctorCheck.core("plugins", new PluginCheck(facts, errors, clock)),
                DoctorCheck.core("network", new NetworkCheck(settings.get(CoreSettings.NETWORK_ENABLED), sources.network().enabled(),
                        sources.network()::serverName, sources.networkRepository(), clock)),
                DoctorCheck.core("update", () -> SetupChecks.update(sources.stagedUpdates().get())),
                DoctorCheck.core("audit", () -> SetupChecks.audit(settings.get(CoreSettings.AUDIT_ENABLED))),
                DoctorCheck.core("permissions", () -> SetupChecks.permissions(facts.call())));
    }

    private static DoctorReportFile.Versions versions(UniversalAdmin platform, Sources sources) {
        Server server = platform.plugin().getServer();
        return new DoctorReportFile.Versions(platform.version(), server.getName() + " " + server.getVersion(), server.getMinecraftVersion(),
                System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")",
                System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch"),
                platform.storage().type().name(), sources.network().enabled());
    }

    private static Path dataFolder(UniversalAdmin platform) {
        return platform.plugin().getDataFolder().toPath();
    }
}
