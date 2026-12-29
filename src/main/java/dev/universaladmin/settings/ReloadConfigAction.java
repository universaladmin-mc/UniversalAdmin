package dev.universaladmin.settings;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;

/**
 * Backs {@code /admin reload} (see {@link dev.universaladmin.command.UniversalAdminCommand}).
 * Never touches Bukkit's global reload - this only re-reads UniversalAdmin's
 * own {@code config.yml}, migrates it if needed, re-resolves settings, and
 * re-reads the server owner's {@code lang/*.yml} overrides. A file with a
 * mistake in it changes nothing: the values in use stay, and the reply says
 * which line to fix.
 * See docs/architecture/threading.md for why this runs off the main thread
 * even though the migration-at-startup equivalent is allowed to block it:
 * this is not a one-time startup gate anything else waits on.
 */
public final class ReloadConfigAction implements Action<Void, ConfigReloadResult> {

    public static final ActionId ID = ActionId.core("config.reload");

    private final Runnable configReloader;
    private final SettingsService settingsService;
    private final Runnable messagesReloader;
    private final TaskScheduler scheduler;

    /** @param configReloader {@code ConfigFile::reload} - throws and keeps the old values if the file cannot be read */
    public ReloadConfigAction(
            Runnable configReloader,
            SettingsService settingsService,
            Runnable messagesReloader,
            TaskScheduler scheduler) {
        this.configReloader = configReloader;
        this.settingsService = settingsService;
        this.messagesReloader = messagesReloader;
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<ConfigReloadResult>> execute(ActionContext context, Void input) {
        return scheduler.supplyAsync(() -> {
            try {
                configReloader.run();
                ConfigReloadResult result = settingsService.reload();
                messagesReloader.run();
                return ActionResult.<ConfigReloadResult>success(result);
            } catch (RuntimeException e) {
                return ActionResult.<ConfigReloadResult>failure(
                        ActionResult.FailureReason.INTERNAL_ERROR, MessageKey.of("command.reload.error"), String.valueOf(e.getMessage()));
            }
        });
    }
}
