package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.PlayerInventories;
import dev.universaladmin.modules.backups.RestoreOrder;

/** Failures several actions of the module share. */
final class BackupFailures {

    private BackupFailures() {
    }

    static <R> ActionResult<R> notFound(long id) {
        return ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("backups.action.not-found"), String.valueOf(id));
    }

    /** Why nothing can be done with the inventory of {@code name} right now. */
    static <R> ActionResult<R> notReady(PlayerInventories.State state, String name, BackupService backups) {
        return ActionResult.failure(FailureReason.VALIDATION, MessageKey.of(switch (state) {
            case STAFF_MODE -> backups.wanted(BackupCause.STAFF_MODE) ? "backups.action.staff-mode" : "backups.action.staff-mode-no-backup";
            case DEAD -> "backups.action.dead";
            case OFFLINE, READY -> "backups.action.offline";
        }), name);
    }

    static <R> ActionResult<R> alreadyWaiting(RestoreOrder order, String name) {
        return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.already-waiting"),
                name, String.valueOf(order.backupId()), order.requestedBy());
    }

    /** {@code now} is not what the staff member decided on, who saw it with {@code expectedRestores}. */
    static <R> ActionResult<R> usedMeanwhile(BackupSummary now, int expectedRestores) {
        return now.restores() != expectedRestores
                ? ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.restored-meanwhile"),
                        String.valueOf(now.id()), now.restoredBy() == null ? "?" : now.restoredBy())
                : ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.items-given-meanwhile"),
                        String.valueOf(now.id()));
    }
}
