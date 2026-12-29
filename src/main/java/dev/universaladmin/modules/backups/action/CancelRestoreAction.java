package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreService;
import java.util.concurrent.CompletableFuture;

/** Calls a waiting restore off. */
public final class CancelRestoreAction implements Action<RestoreOrder, Void> {

    private final RestoreService restores;

    public CancelRestoreAction(RestoreService restores) {
        this.restores = restores;
    }

    @Override
    public ActionId id() {
        return BackupActionIds.CANCEL_WAITING;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, RestoreOrder order) {
        return restores.cancel(order).thenApply(cancelled -> cancelled
                ? ActionResult.success(null, MessageKey.of("backups.result.cancelled"), String.valueOf(order.backupId()), order.playerName())
                : ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.not-waiting"), order.playerName()));
    }
}
