package dev.universaladmin.update;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.scheduler.TaskScheduler;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * Downloads one version without anybody asking for it, which is what
 * {@code update.auto-download} is for ({@link UpdateCheckService} decides
 * when). An action, so that the audit log says where the version came from.
 * The result is the file that waits for the restart.
 */
public final class DownloadUpdateAction implements Action<DownloadUpdateAction.Download, String> {

    public static final ActionId ID = ActionId.core("update.download");

    /** @param release a newer one of {@code target} */
    public record Download(UpdateTarget target, GitHubRelease release) {
    }

    private final TaskScheduler scheduler;
    private final UpdateInstaller installer;

    public DownloadUpdateAction(TaskScheduler scheduler, UpdateInstaller installer) {
        this.scheduler = scheduler;
        this.installer = installer;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<String>> execute(ActionContext context, Download download) {
        return scheduler.supplyAsync(() -> {
            if (!installer.begin()) {
                return ActionResult.failure(FailureReason.CONFLICT, "another download is running");
            }
            try {
                return ActionResult.success(installer.install(download.target(), download.release()).toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ActionResult.failure(FailureReason.CONFLICT, "the server is stopping");
            } catch (IOException | RuntimeException e) {
                return ActionResult.failure(FailureReason.CONFLICT, UpdateProblem.inLog(e));
            } finally {
                installer.finish();
            }
        });
    }
}
