package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.RestoreOutcome;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.modules.backups.RestoreService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Gives a player a backup back, now or as soon as they can get it - see {@link RestoreService}. */
public final class RestoreBackupAction implements Action<RestoreBackupAction.Input, RestoreOutcome> {

    /**
     * @param onThisServer     give it back here although it was taken on another server of the network
     * @param expectedRestores how often it had been restored when the staff member decided - if somebody restored it
     *                         since, nothing happens
     * @param expectedHandouts the same for single items given out of it
     */
    public record Input(UUID playerId, String playerName, long backupId, RestoreScope scope, boolean onThisServer,
            int expectedRestores, int expectedHandouts) {

        /** Of {@code backup} as the staff member sees it. */
        public static Input of(BackupSummary backup, RestoreScope scope, boolean onThisServer) {
            return new Input(backup.playerId(), backup.playerName(), backup.id(), scope, onThisServer, backup.restores(), backup.handedOut());
        }
    }

    private final RestoreService restores;
    private final RestoreNotices notices;
    private final MessageService messages;
    private final TaskScheduler scheduler;

    public RestoreBackupAction(RestoreService restores, RestoreNotices notices, MessageService messages, TaskScheduler scheduler) {
        this.restores = restores;
        this.notices = notices;
        this.messages = messages;
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return BackupActionIds.RESTORE;
    }

    @Override
    public CompletableFuture<ActionResult<RestoreOutcome>> execute(ActionContext context, Input input) {
        RestoreService.Request request = new RestoreService.Request(input.playerId(), input.playerName(), input.backupId(),
                input.scope(), input.onThisServer(), input.expectedRestores(), input.expectedHandouts(),
                context.actor().displayName(), context.actor().playerId());
        return restores.restore(request).thenApply(outcome -> {
            if (outcome instanceof RestoreOutcome.Applied applied) {
                boolean themself = input.playerId().equals(context.actor().playerId());
                if (!themself) {
                    scheduler.runOnMainThread(() -> notices.tellPlayer(input.playerId(), applied));
                }
            }
            return result(outcome, input);
        });
    }

    private ActionResult<RestoreOutcome> result(RestoreOutcome outcome, Input input) {
        String id = String.valueOf(input.backupId());
        String name = input.playerName();
        Object scope = MessageService.markup(messages.get(MessageKey.of("backups.scope." + input.scope().key())));
        return switch (outcome) {
            case RestoreOutcome.Applied applied -> applied.unreadable() > 0
                    ? ActionResult.success(outcome, MessageKey.of("backups.result.restored-partly"), id, name, scope,
                            String.valueOf(applied.unreadable()))
                    : applied.before() == null
                            ? ActionResult.success(outcome, MessageKey.of("backups.result.restored"), id, name, scope)
                            : ActionResult.success(outcome, MessageKey.of("backups.result.restored-undo"), id, name, scope,
                                    String.valueOf(applied.before().id()));
            case RestoreOutcome.Waiting waiting -> ActionResult.success(outcome, MessageKey.of(switch (waiting.until()) {
                case JOIN -> "backups.result.waiting-join";
                case OTHER_SERVER -> "backups.result.waiting-server";
                case RESPAWN -> "backups.result.waiting-respawn";
                case STAFF_MODE_LEFT -> "backups.result.waiting-staff-mode";
            }), id, name, scope, waiting.order().server() == null ? "-" : waiting.order().server());
            case RestoreOutcome.NotFound ignored -> BackupFailures.notFound(input.backupId());
            case RestoreOutcome.Unreadable ignored ->
                    ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("backups.action.unreadable"), id);
            case RestoreOutcome.AlreadyWaiting other -> BackupFailures.alreadyWaiting(other.order(), name);
            case RestoreOutcome.RestoredMeanwhile now -> BackupFailures.usedMeanwhile(now.backup(), input.expectedRestores());
            case RestoreOutcome.Busy ignored ->
                    ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.busy"), name);
            case RestoreOutcome.Unsteady ignored -> unsteady(name);
            // Only a waiting restore is given up, never the one somebody just asked for.
            case RestoreOutcome.GivenUp ignored -> unsteady(name);
        };
    }

    private static ActionResult<RestoreOutcome> unsteady(String name) {
        return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.unsteady"), name);
    }
}
