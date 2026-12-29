package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.backups.PlayerInventories;

/** Failures several actions of the module share. */
final class BackupFailures {

    private BackupFailures() {
    }

    static <R> ActionResult<R> notFound(long id) {
        return ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("backups.action.not-found"), String.valueOf(id));
    }

    /** Why nothing can be done with the inventory of {@code name} right now. */
    static <R> ActionResult<R> notReady(PlayerInventories.State state, String name) {
        return ActionResult.failure(FailureReason.VALIDATION, MessageKey.of(switch (state) {
            case STAFF_MODE -> "backups.action.staff-mode";
            case DEAD -> "backups.action.dead";
            case OFFLINE, READY -> "backups.action.offline";
        }), name);
    }
}
