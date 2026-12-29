package dev.universaladmin.modules.moderation;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Keeps what godmode, no-collision and staff mode set on a player in step
 * with what they are said to be: a respawn and a gamemode change reset some
 * of it, and no-collision ends with the session.
 */
public final class StaffStateListener implements Listener {

    private final StaffModeService staffMode;
    private final GodmodeState godmode;
    private final CollisionState collision;
    private final VanishService vanish;
    private final TaskScheduler scheduler;

    public StaffStateListener(
            StaffModeService staffMode, GodmodeState godmode, CollisionState collision, VanishService vanish, TaskScheduler scheduler) {
        this.staffMode = staffMode;
        this.godmode = godmode;
        this.collision = collision;
        this.vanish = vanish;
        this.scheduler = scheduler;
    }

    @EventHandler
    public void onRespawn(PlayerPostRespawnEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (staffMode.isActive(id)) {
            staffMode.reapply(player);
            return;
        }
        if (godmode.isEnabled(id)) {
            player.setInvulnerable(true);
        }
        if (collision.isManuallyDisabled(id) || vanish.isVanished(id)) {
            collision.refresh(player, vanish.isVanished(id), false);
        }
    }

    /** Minecraft sets flight as the new gamemode has it - right after this event. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (staffMode.isActive(id)) {
            scheduler.runOnMainThread(() -> {
                Player player = Bukkit.getPlayer(id);
                if (player != null) {
                    staffMode.reapply(player);
                }
            });
        }
    }

    /** Not kept across sessions - the next one starts with collision, and the toggle has to say so. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        collision.setManuallyDisabled(event.getPlayer().getUniqueId(), false);
    }
}
