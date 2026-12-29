package dev.universaladmin.storage.backup;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.scheduler.TaskScheduler;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/** {@code /admin backup}: a copy of UniversalAdmin's settings, texts and SQLite database, see {@link DataBackup}. */
public final class CreateBackupAction implements Action<Void, BackupResult> {

    public static final ActionId ID = ActionId.core("backup.create");

    private final TaskScheduler scheduler;
    private final DataBackup backup;

    public CreateBackupAction(TaskScheduler scheduler, DataBackup backup) {
        this.scheduler = scheduler;
        this.backup = backup;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<BackupResult>> execute(ActionContext context, Void input) {
        return scheduler.supplyAsync(() -> {
            try {
                return ActionResult.success(backup.create());
            } catch (IOException e) {
                return ActionResult.failure(ActionResult.FailureReason.INTERNAL_ERROR, e.getMessage());
            }
        });
    }
}
