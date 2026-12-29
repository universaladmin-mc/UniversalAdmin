package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.PlayerInventories;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;

/** Takes a backup of an online player by hand. */
public final class CreateBackupAction implements Action<PlayerRef, BackupSummary> {

    private final BackupService backups;
    private final PlayerInventories players;
    private final TaskScheduler scheduler;

    public CreateBackupAction(BackupService backups, PlayerInventories players, TaskScheduler scheduler) {
        this.backups = backups;
        this.players = players;
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return BackupActionIds.CREATE;
    }

    @Override
    public CompletableFuture<ActionResult<BackupSummary>> execute(ActionContext context, PlayerRef target) {
        return scheduler.supplyOnMainThread(() -> players.capture(target.id(), BackupCause.MANUAL, context.actor().displayName())
                .map(capture -> backups.save(capture).thenApply(saved -> result(saved, target)))
                .orElseGet(() -> CompletableFuture.completedFuture(BackupFailures.notReady(players.state(target.id()), target.name()))))
                .thenCompose(result -> result);
    }

    private static ActionResult<BackupSummary> result(BackupService.Saved saved, PlayerRef target) {
        return switch (saved.decision()) {
            case STORE -> ActionResult.success(saved.backup(), MessageKey.of("backups.result.created"),
                    String.valueOf(saved.backup().id()), target.name());
            case UNCHANGED -> ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.unchanged"),
                    target.name(), String.valueOf(saved.backup().id()));
            case EMPTY, OFF -> ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("backups.action.empty"), target.name());
        };
    }
}
