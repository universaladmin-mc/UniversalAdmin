package dev.universaladmin.modules.performance.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Brings the staff member to a place where many entities are - to look before anything is removed. */
public final class TeleportToEntitiesAction implements Action<TeleportToEntitiesAction.Input, Void> {

    public static final ActionId ID = ActionId.core("performance.teleport");

    public record Input(String world, int x, int y, int z) {

        public String position() {
            return x + " " + y + " " + z;
        }
    }

    private final TaskScheduler scheduler;

    public TeleportToEntitiesAction(TaskScheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<Void>> execute(ActionContext context, Input input) {
        UUID staffId = context.actor().playerId();
        if (staffId == null) {
            return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("command.error.player-only")));
        }
        return scheduler.supplyOnMainThread(() -> teleport(staffId, input)).thenCompose(result -> result);
    }

    private static CompletableFuture<ActionResult<Void>> teleport(UUID staffId, Input input) {
        Player staff = Bukkit.getPlayer(staffId);
        World world = Bukkit.getWorld(input.world());
        if (staff == null || world == null) {
            return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("performance.action.world-not-found")));
        }
        Location destination = new Location(world, input.x() + 0.5, input.y(), input.z() + 0.5,
                staff.getLocation().getYaw(), staff.getLocation().getPitch());
        return staff.teleportAsync(destination).thenApply(done -> Boolean.TRUE.equals(done)
                ? ActionResult.success(null, MessageKey.of("performance.result.teleported"), input.world(), input.position())
                : ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("performance.action.teleport-refused")));
    }
}
