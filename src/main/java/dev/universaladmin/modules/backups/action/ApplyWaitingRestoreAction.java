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
        return restores.applyWaiting(order.playerId()).thenApply(outcome -> {
            if (outcome instanceof RestoreOutcome.Applied applied) {
                scheduler.runOnMainThread(() -> {
                    notices.tellPlayer(order.playerId(), applied);
                    notices.tellStaff(order, applied);
                });
                return ActionResult.success(outcome);
            }
            if (outcome instanceof RestoreOutcome.GivenUp givenUp) {
                scheduler.runOnMainThread(() -> notices.tellGivenUp(givenUp));
            }
            // Called off, the player is gone again, or it is tried once more - nothing happened, nothing to record.
            return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.not-waiting"), order.playerName());
        });
    }
}
