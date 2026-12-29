package dev.universaladmin.doctor;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.audit.DefaultAuditService.FailedSave;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.doctor.ServerFacts.PluginFact;
import dev.universaladmin.health.HealthCheckRegistry;
import dev.universaladmin.module.ModuleDescriptor;
import dev.universaladmin.module.ModuleFailure;
import dev.universaladmin.module.ModuleId;
import dev.universaladmin.network.DefaultNetworkService;
import dev.universaladmin.network.NetworkRepository;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.settings.YamlSettingsService.UnusableValue;
import dev.universaladmin.storage.DatabaseType;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.bukkit.Server;

/** Puts {@code /admin doctor} together: the core's checks, the ones modules add, the command and the page. */
public final class DoctorBootstrap {

    /** For the report file - a check is interrupted before that. */
    private static final Duration FACTS_LIMIT = DoctorService.TIME_LIMIT.multipliedBy(2);

    private DoctorBootstrap() {
    }

    /**
     * What the doctor looks at besides the platform.
     *
     * @param unusableValues   values in config.yml that do not apply
     * @param failedSave       the last entry of the audit log, if it could not be saved
     * @param moduleFailures   why modules did not start
     * @param switchedOff      the built-in modules config.yml switches off
     * @param stagedUpdates    the downloaded version per plugin that waits for the restart
     * @param availableUpdates the newer version per plugin that was not downloaded
     * @param databaseSilent   whether the database gives no answer right now
     */
    public record Sources(ConfigFile configFile, Supplier<List<UnusableValue>> unusableValues, Supplier<Optional<FailedSave>> failedSave,
            DefaultNetworkService network, NetworkRepository networkRepository, Supplier<Map<ModuleId, ModuleFailure>> moduleFailures,
            Supplier<List<SwitchedOff>> switchedOff, Supplier<Map<String, String>> stagedUpdates,
            Supplier<Map<String, String>> availableUpdates, BooleanSupplier databaseSilent) {
    }

    /** @param setting the path of the switch in config.yml */
    public record SwitchedOff(ModuleDescriptor descriptor, String setting) {
    }

    /**
     * Before the modules load: they register their checks, and what they throw is counted from here on.
     *
     * @return to be closed before the scheduler, see {@link DoctorService#close}
     */
    public static DoctorService install(UniversalAdmin platform, Sources sources) {
        Server server = platform.plugin().getServer();
        PluginErrors errors = new PluginErrors(Clock.systemUTC());
        server.getPluginManager().registerEvents(errors, platform.plugin());

        HealthCheckRegistry registered = new HealthCheckRegistry();
        platform.services().register(HealthCheckRegistry.class, registered);
        Supplier<CompletableFuture<ServerFacts>> onMainThread = () -> platform.scheduler()
                .supplyOnMainThread(() -> ServerFacts.read(server, platform.plugin().getName()));
        // The doctor interrupts its checks itself, so they need nothing to end this wait.
        Callable<ServerFacts> facts = () -> onMainThread.get().get(FACTS_LIMIT.toSeconds(), TimeUnit.SECONDS);
        List<DoctorCheck> own = checks(platform, sources, facts, errors);
        DoctorService doctor = new DoctorService(
                () -> Stream.concat(own.stream(), registered.all().stream().map(DoctorCheck::of)).toList(),
                DoctorService.TIME_LIMIT, sources.databaseSilent(), platform.logger());

        DoctorReportFile file = new DoctorReportFile(dataFolder(platform), platform.messages());
        platform.actions().register(ActionDefinition.builder(new DoctorActions.Run(platform.scheduler(), doctor))
                .permission(CorePermissions.DOCTOR).notAudited().build());
        platform.actions().register(ActionDefinition.builder(new DoctorActions.Report(platform.scheduler(),
                        () -> {
                            List<PluginFact> plugins = doctor.await(onMainThread.get(), FACTS_LIMIT).plugins();
                            String text = file.text(Instant.now(), versions(platform, sources), doctor.examine(),
                                    platform.moduleRegistry(), sources.moduleFailures().get(), plugins, platform.settingRegistry().all(),
                                    sources.configFile().ownOptions(), platform.settings());
                            doctor.ensureRunning();
                            return file.write(text);
                        }))
                .permission(CorePermissions.DOCTOR).notAudited().build());

        DoctorPage page = new DoctorPage(platform.guiFramework(), platform.messages(), platform.scheduler(), platform.actionExecutor());
        platform.guiPages().register(page);
        platform.commands().register(new DoctorCommand(page));
        return doctor;
    }

    /** Tells staff who join what is red. Called after the modules are enabled, so that its switch comes after theirs. */
    public static void tellStaff(UniversalAdmin platform, DoctorService doctor) {
        platform.alerts().register(DoctorAlert.KIND);
        platform.plugin().getServer().getPluginManager().registerEvents(new DoctorAlert(platform.plugin(), doctor, platform.alerts(),
                platform.scheduler(), platform.messages(), Clock.systemUTC(), platform.logger()), platform.plugin());
    }

    private static List<DoctorCheck> checks(UniversalAdmin platform, Sources sources, Callable<ServerFacts> facts, PluginErrors errors) {
        SettingsService settings = platform.settings();
        Clock clock = Clock.systemUTC();
        Path sqlite = platform.storage().type() == DatabaseType.SQLITE
                ? dataFolder(platform).resolve(settings.get(CoreSettings.DATABASE_FILE)) : null;
        return List.of(
                DoctorCheck.core("database", new DatabaseCheck(platform.storage().dataSource(), sqlite, sources.failedSave(), clock),
                        DatabaseCheck.UNANSWERED),
                DoctorCheck.core("modules", new ModuleCheck(platform.moduleRegistry(), sources.moduleFailures(), sources.switchedOff())),
                DoctorCheck.core("config", new ConfigCheck(sources.configFile(), settings, sources.unusableValues())),
                DoctorCheck.core("login", () -> SetupChecks.login(facts.call(), sources.network().proxySetup())),
                DoctorCheck.core("disk", DiskCheck.of(Path.of("").toAbsolutePath(),
                        platform.plugin().getServer().getWorldContainer().toPath(), dataFolder(platform))),
                DoctorCheck.core("plugins", new PluginCheck(facts, errors, clock)),
                DoctorCheck.core("network", new NetworkCheck(settings.get(CoreSettings.NETWORK_ENABLED), sources.network().enabled(),
                        () -> new NetworkCheck.Own(sources.network().serverName(), sources.network().nameConfirmed(),
                                sources.network().startedAt()), sources.networkRepository(), clock)),
                DoctorCheck.core("update", () -> SetupChecks.update(sources.stagedUpdates().get(), sources.availableUpdates().get())),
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
