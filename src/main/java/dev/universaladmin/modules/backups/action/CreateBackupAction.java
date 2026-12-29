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
import dev.universaladmin.modules.backups.InventoryCapture;
import dev.universaladmin.modules.backups.PlayerInventories;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Optional;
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
        return scheduler.supplyOnMainThread(() -> create(context, target)).thenCompose(result -> result);
    }

    private CompletableFuture<ActionResult<BackupSummary>> create(ActionContext context, PlayerRef target) {
        PlayerInventories.State state = players.state(target.id(), context.actor().playerId());
        if (state == PlayerInventories.State.READY) {
            // What they just put into an anvil or a crafting table is theirs, too.
            players.closeWindow(target.id());
            Optional<InventoryCapture> capture = players.capture(target.id(), BackupCause.MANUAL, context.actor().displayName());
            if (capture.isPresent()) {
                return backups.save(capture.get()).thenApply(saved -> result(saved, target));
            }
        }
        return CompletableFuture.completedFuture(BackupFailures.notReady(state, target.name(), backups));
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
