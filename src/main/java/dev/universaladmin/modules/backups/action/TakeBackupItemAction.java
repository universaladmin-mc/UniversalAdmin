package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.backups.BackupContents;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.Handout;
import dev.universaladmin.modules.backups.PlayerInventories;
import dev.universaladmin.modules.backups.RestoreService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.inventory.ItemStack;

/**
 * Gives the player a copy of one item out of a backup - the player, never
 * the staff member. Every item given is noted on the backup, so giving it a
 * second time is a decision and not an accident: of two staff members who
 * click at once, only one does it.
 */
public final class TakeBackupItemAction implements Action<TakeBackupItemAction.Input, Void> {

    /**
     * @param itemKey          the item's translation key and {@code amount} its size, for the audit log
     * @param before           when it was given out the last time, as the staff member saw it - {@code null} for never
     * @param expectedRestores how often the backup had been restored when they decided
     */
    public record Input(UUID playerId, String playerName, long backupId, boolean enderChest, int slot, String itemKey, int amount,
            Handout before, int expectedRestores) {
    }

    private final BackupService backups;
    private final RestoreService restores;
    private final PlayerInventories players;
    private final TaskScheduler scheduler;

    public TakeBackupItemAction(BackupService backups, RestoreService restores, PlayerInventories players, TaskScheduler scheduler) {
        this.backups = backups;
        this.restores = restores;
        this.players = players;
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return BackupActionIds.TAKE_ITEM;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, Input input) {
        return backups.load(input.backupId()).thenCompose(loaded -> {
            if (loaded.isEmpty() || !loaded.get().summary().playerId().equals(input.playerId())) {
                return done(BackupFailures.notFound(input.backupId()));
            }
            BackupSummary backup = loaded.get().summary();
            String server = backup.place().server();
            if (!restores.here(server)) {
                return done(ActionResult.failure(FailureReason.VALIDATION,
                        MessageKey.of("backups.action.other-server"), String.valueOf(input.backupId()), server));
            }
            BackupContents contents = loaded.get().contents();
            BackupContents.Part part = input.enderChest() ? contents.enderChest() : contents.inventory();
            ItemStack item = part == null ? null : part.item(input.slot());
            if (item == null) {
                return done(BackupFailures.notFound(input.backupId()));
            }
            if (backup.restores() != input.expectedRestores()) {
                return done(BackupFailures.usedMeanwhile(backup, input.expectedRestores()));
            }
            // A restore that waits gives this item, too - and replaces the inventory it would land in.
            return restores.waitingFor(input.playerId()).thenCompose(waiting -> waiting.isPresent()
                    ? done(BackupFailures.alreadyWaiting(waiting.get(), input.playerName()))
                    : scheduler.supplyOnMainThread(() -> players.state(
                                    new PlayerRef(input.playerId(), input.playerName()), context.actor().playerId()))
                            .thenCompose(state -> state == PlayerInventories.State.READY
                                    ? give(context, input, backup, item)
                                    : done(BackupFailures.notReady(state, input.playerName(), backups))));
        });
    }

    /** Noted first, then given: the note is what only one of two can make. Taken back if nothing was given. */
    private CompletableFuture<ActionResult<Void>> give(ActionContext context, Input input, BackupSummary backup, ItemStack item) {
        Handout note = new Handout(input.enderChest(), input.slot(), input.before() == null ? 1 : input.before().times() + 1,
                context.actor().displayName(), Instant.now().truncatedTo(ChronoUnit.MILLIS));
        return backups.markHandedOut(backup, note, input.before()).thenCompose(mine -> {
            if (!mine) {
                return done(ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.item-given-meanwhile"),
                        input.playerName()));
            }
            return scheduler.supplyOnMainThread(() -> players.give(input.playerId(), item)).handle((given, error) -> {
                if (given == PlayerInventories.Given.DONE) {
                    return done(result(given, input, item));
                }
                return backups.unmarkHandedOut(backup, note, input.before()).thenCompose(ignored -> error == null
                        ? done(result(given, input, item)) : CompletableFuture.<ActionResult<Void>>failedFuture(error));
            }).thenCompose(result -> result);
        });
    }

    private ActionResult<Void> result(PlayerInventories.Given given, Input input, ItemStack item) {
        return switch (given) {
            case DONE -> ActionResult.success(null, MessageKey.of("backups.result.item-given"), input.playerName(),
                    String.valueOf(item.getAmount()), MessageService.markup("<lang:" + item.translationKey() + ">"));
            case NO_ROOM -> ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.no-room"), input.playerName());
            // They left, died or entered staff mode in this very moment.
            case NOT_READY -> BackupFailures.notReady(PlayerInventories.State.OFFLINE, input.playerName(), backups);
        };
    }

    private static CompletableFuture<ActionResult<Void>> done(ActionResult<Void> result) {
        return CompletableFuture.completedFuture(result);
    }
}
