package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * Shared bits of the world actions: running a change on the main thread, the
 * "world not found" failure, and the formatting their success messages use.
 * Numbers are passed to the message as text so a coordinate never shows up
 * as "-1,234".
 */
final class WorldActionSupport {

    private static final long TICKS_PER_DAY = 24000L;

    private WorldActionSupport() {
    }

    /**
     * Runs {@code change} with the loaded world of that name on the main
     * thread. When the server refuses a value by throwing, that is the
     * result - an exception lost in the scheduler would leave the caller
     * waiting for an answer that never comes, and the audit log without an entry.
     */
    static CompletableFuture<ActionResult<Void>> change(
            TaskScheduler scheduler, String worldName, Function<World, ActionResult<Void>> change) {
        CompletableFuture<ActionResult<Void>> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            try {
                World world = Bukkit.getWorld(worldName);
                future.complete(world == null ? worldNotFound() : change.apply(world));
            } catch (RuntimeException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    static <R> ActionResult<R> worldNotFound() {
        return ActionResult.failure(ActionResult.FailureReason.NOT_FOUND, MessageKey.of("worlds.action.world-not-found"));
    }

    /** Block coordinates, "120 64 -30". */
    static String blockCoordinates(Location location) {
        return location.getBlockX() + " " + location.getBlockY() + " " + location.getBlockZ();
    }

    /** In-game clock time for a day time in ticks - tick 0 is 06:00, 6000 is noon, 18000 midnight. */
    static String clock(long ticks) {
        long dayTicks = Math.floorMod(ticks, TICKS_PER_DAY);
        long hours = (dayTicks / 1000 + 6) % 24;
        long minutes = (dayTicks % 1000) * 60 / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
    }
}
