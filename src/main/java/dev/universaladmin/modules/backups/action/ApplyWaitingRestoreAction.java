package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreOutcome;
import dev.universaladmin.modules.backups.RestoreService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;

/**
 * Carries out a restore that was waiting for its player. Run by the server
 * ({@code Actor#system}) as soon as the player can get it; an action so that
 * the audit log shows when they really did.
 */
public final class ApplyWaitingRestoreAction implements Action<RestoreOrder, RestoreOutcome> {

    private final RestoreService restores;
    private final RestoreNotices notices;
    private final TaskScheduler scheduler;

    public ApplyWaitingRestoreAction(RestoreService restores, RestoreNotices notices, TaskScheduler scheduler) {
        this.restores = restores;
        this.notices = notices;
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return BackupActionIds.APPLY_WAITING;
    }

    @Override
    public CompletableFuture<ActionResult<RestoreOutcome>> execute(ActionContext context, RestoreOrder order) {
        return restores.applyWaiting(order.playerId()).thenApply(applied -> {
            if (applied.isEmpty()) {
                // Called off, or the player is gone again - nothing happened, nothing to record.
                return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.not-waiting"), order.playerName());
            }
            scheduler.runOnMainThread(() -> {
                notices.tellPlayer(order.playerId(), applied.get());
                notices.tellStaff(order.requestedById(), order.playerName(), applied.get());
            });
            return ActionResult.success(applied.get());
        });
    }
}
