package dev.universaladmin.update;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.Source;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.command.builtin.UpdateCommand;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.scheduler.TaskScheduler;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.logging.Logger;
import java.util.random.RandomGenerator;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

/**
 * Puts everything about updates together: what is covered
 * ({@link #targets()}), {@code /admin update} with its page and actions, and
 * the check in the background ({@link UpdateCheckBootstrap}).
 */
public final class Updates implements AutoCloseable {

    private final UpdateTargets targets;
    private final UpdateState state;
    private final UpdateCheckBootstrap.ReleaseClients clients;
    private final UpdateFinder finder;
    private final UpdateDownloader downloader;
    private final UpdateInstaller installer;
    private final Logger logger;
    private UpdateCheckBootstrap checks;

    /** @param jar UniversalAdmin's own */
    public Updates(Plugin plugin, Path jar, TaskScheduler scheduler) {
        Server server = plugin.getServer();
        String version = plugin.getPluginMeta().getVersion();
        Clock clock = Clock.systemUTC();
        this.logger = plugin.getLogger();
        this.targets = new UpdateTargets(() ->
                OfficialExtensions.among(server.getPluginManager().getPlugins(), UpdateTarget::jarOf));
        targets.add(new UpdateTarget(plugin.getName(), UpdateTargets.CORE_REPOSITORY, UpdateTargets.CORE_ASSET_PREFIX, version, jar));
        this.state = new UpdateState(targets, clock);
        this.clients = new UpdateCheckBootstrap.ReleaseClients(version);
        this.finder = new UpdateFinder(scheduler, targets, clients, state, clock, logger);
        this.downloader = new UpdateDownloader(
                () -> UpdateDownloader.updateFolder(server.getPluginsFolder().toPath(), server.getUpdateFolderFile().toPath()),
                server.getMinecraftVersion(), Runtime.version().feature(), name -> server.getPluginManager().getPlugin(name) != null);
        downloader.cleanUp();
        this.installer = new UpdateInstaller(state, downloader);
    }

    /** Extensions join it as they register, see {@link dev.universaladmin.extension.ExtensionManager#updatesFrom}. */
    public UpdateTargets targets() {
        return targets;
    }

    public UpdateState state() {
        return state;
    }

    /** {@code /admin update}, the page and the actions behind both. */
    public void register(UniversalAdmin platform) {
        ShownUpdates shown = new ShownUpdates(Clock.systemUTC());
        platform.actions().register(ActionDefinition.builder(new CheckUpdatesAction(finder, shown))
                .permission(CorePermissions.UPDATE_APPLY)
                .notAudited()
                .build());
        platform.actions().register(ActionDefinition.builder(
                        new ApplyUpdateAction(platform.scheduler(), finder, shown, state, installer, logger))
                .permission(CorePermissions.UPDATE_APPLY)
                .auditDetails((input, result) -> ApplyUpdateAction.auditDetails(result, problem -> problem.plainText(platform.messages())))
                .build());
        platform.actions().register(ActionDefinition.builder(new DownloadUpdateAction(platform.scheduler(), installer))
                .permission(CorePermissions.UPDATE_APPLY)
                .auditArgs(download -> List.of(download.target().name(), download.release().version()))
                .auditSummary(download -> "Downloaded " + download.target().name() + " " + download.release().version() + " automatically")
                .auditDetails((download, result) -> AuditDetails.builder().newValue(download.release().version())
                        .oldValue(download.target().currentVersion()).build())
                .build());
        UpdateTexts texts = new UpdateTexts(new RestartOptions(platform.actions(), platform.commands()));
        platform.commands().register(new UpdateCommand(shown, texts));
        platform.guiPages().register(new UpdatesPage(platform.guiFramework(), platform.messages(), platform.scheduler(),
                platform.actionExecutor(), platform.settings(), texts));
    }

    /** The check in the background, and who hears about it. */
    public void start(UniversalAdmin platform, AlertKind alert, RandomGenerator random) {
        UpdateNotices notices = new UpdateNotices(state, platform.alerts(), alert, platform.messages(), platform.settings());
        ActionContext itself = new ActionContext(Actor.system(platform.plugin().getName()), Source.SYSTEM);
        checks = UpdateCheckBootstrap.start(platform.settings(), platform.scheduler(), targets, finder, state,
                (target, release) -> platform.actionExecutor().<DownloadUpdateAction.Download, String>execute(
                        DownloadUpdateAction.ID, itself, new DownloadUpdateAction.Download(target, release)).get(),
                notices::tellStaff, random, logger);
        platform.plugin().getServer().getPluginManager()
                .registerEvents(new UpdateJoinListener(platform.plugin(), notices), platform.plugin());
    }

    @Override
    public void close() {
        if (checks != null) {
            checks.close();
        }
        clients.close();
        downloader.close();
    }
}
