package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.backups.BackupContents;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.PlayerInventories;
import dev.universaladmin.modules.backups.RestoreService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.inventory.ItemStack;

/** Gives the player a copy of one item out of a backup - the player, never the staff member. */
public final class TakeBackupItemAction implements Action<TakeBackupItemAction.Input, Void> {

    /** @param itemKey the item's translation key and {@code amount} its size, for the audit log */
    public record Input(UUID playerId, String playerName, long backupId, boolean enderChest, int slot, String itemKey, int amount) {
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
                return CompletableFuture.completedFuture(BackupFailures.notFound(input.backupId()));
            }
            String server = loaded.get().summary().place().server();
            if (!restores.here(server)) {
                return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION,
                        MessageKey.of("backups.action.other-server"), String.valueOf(input.backupId()), server));
            }
            BackupContents contents = loaded.get().contents();
            BackupContents.Part part = input.enderChest() ? contents.enderChest() : contents.inventory();
            ItemStack item = part == null ? null : part.item(input.slot());
            if (item == null) {
                return CompletableFuture.completedFuture(BackupFailures.notFound(input.backupId()));
            }
            return scheduler.supplyOnMainThread(() -> give(input, item));
        });
    }

    private ActionResult<Void> give(Input input, ItemStack item) {
        return switch (players.give(input.playerId(), item)) {
            case DONE -> ActionResult.success(null, MessageKey.of("backups.result.item-given"), input.playerName(),
                    String.valueOf(item.getAmount()), MessageService.markup("<lang:" + item.translationKey() + ">"));
            case NO_ROOM -> ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("backups.action.no-room"), input.playerName());
            case NOT_READY -> BackupFailures.notReady(players.state(input.playerId()), input.playerName());
        };
    }
}
