package dev.universaladmin.update;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/**
 * Tells staff who join while an update is pending - the periodic check only
 * reaches whoever is online at that moment. A few seconds after the join,
 * so the notice is not lost among the join messages.
 */
public final class UpdateJoinListener implements Listener {

    private static final long DELAY_TICKS = 60;

    private final Plugin plugin;
    private final UpdateNotices notices;

    public UpdateJoinListener(Plugin plugin, UpdateNotices notices) {
        this.plugin = plugin;
        this.notices = notices;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!notices.wants(player)) {
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                notices.tell(player);
            }
        }, DELAY_TICKS);
    }
}
