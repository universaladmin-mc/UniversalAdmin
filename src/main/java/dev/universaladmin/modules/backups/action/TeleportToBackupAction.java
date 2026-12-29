package dev.universaladmin.modules.backups.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.backups.BackupService;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.RestoreService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Brings the staff member to where the player was when the backup was taken, through the proxy if that is another server. */
public final class TeleportToBackupAction implements Action<TeleportToBackupAction.Input, Void> {

    public record Input(UUID playerId, String playerName, long backupId) {
    }

    private final BackupService backups;
    private final RestoreService restores;
    private final TaskScheduler scheduler;
    private final NetworkService network;

    public TeleportToBackupAction(BackupService backups, RestoreService restores, TaskScheduler scheduler, NetworkService network) {
        this.backups = backups;
        this.restores = restores;
        this.scheduler = scheduler;
        this.network = network;
    }

    @Override
    public ActionId id() {
        return BackupActionIds.TELEPORT;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, Input input) {
        UUID staffId = context.actor().playerId();
        if (staffId == null) {
            return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("command.error.player-only")));
        }
        return backups.find(input.backupId()).thenCompose(found -> found.filter(backup -> backup.playerId().equals(input.playerId()))
                .map(backup -> scheduler.supplyOnMainThread(() -> teleport(staffId, backup)).thenCompose(result -> result))
                .orElseGet(() -> CompletableFuture.completedFuture(BackupFailures.notFound(input.backupId()))));
    }

    private CompletableFuture<ActionResult<Void>> teleport(UUID staffId, BackupSummary backup) {
        Player staff = Bukkit.getPlayer(staffId);
        if (staff == null) {
            return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("command.error.player-only")));
        }
        BackupSummary.Place place = backup.place();
        String id = String.valueOf(backup.id());
        if (!place.hasPosition()) {
            return CompletableFuture.completedFuture(noPlace(id));
        }
        if (!restores.here(place.server())) {
            return network.sendTo(staff, place.server(), new NetworkService.ArrivalTarget.ToLocation(place.world(), place.x(), place.y(), place.z()))
                    .thenApply(sent -> Boolean.TRUE.equals(sent)
                            ? ActionResult.success(null, MessageKey.of("backups.result.teleported-server"), id, place.server())
                            : noPlace(id));
        }
        World world = Bukkit.getWorld(place.world());
        if (world == null) {
            return CompletableFuture.completedFuture(noPlace(id));
        }
        // Whoever fell out of the world died below it.
        boolean inVoid = place.y() < world.getMinHeight();
        if (inVoid && !staff.getAllowFlight()) {
            return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("backups.action.void"), id));
        }
        Location destination = new Location(world, place.x(), Math.max(place.y(), world.getMinHeight()), place.z());
        return staff.teleportAsync(destination).thenApply(done -> {
            if (!Boolean.TRUE.equals(done)) {
                return noPlace(id);
            }
            if (inVoid) {
                staff.setFlying(true);
            }
            return ActionResult.success(null, MessageKey.of("backups.result.teleported"), id, position(place));
        });
    }

    private static ActionResult<Void> noPlace(String id) {
        return ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("backups.action.no-place"), id);
    }

    private static String position(BackupSummary.Place place) {
        return place.world() + " " + (int) Math.floor(place.x()) + " " + (int) Math.floor(place.y()) + " " + (int) Math.floor(place.z());
    }
}
