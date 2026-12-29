package dev.universaladmin.modules.notices;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Tells the {@link NoticeService} who joined and who really plays: somebody
 * who walked a block or wrote in the chat. Auth plugins refuse these two
 * before the password, or put the player back where they were. Nothing else
 * counts - many let a key of the hotbar, a click or a look around pass, and
 * then a stranger under the player's name would read what waits for them.
 */
final class NoticeListener implements Listener {

    private final NoticeService notices;

    NoticeListener(NoticeService notices) {
        this.notices = notices;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        notices.joined(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        notices.left(event.getPlayer());
    }

    /** Not a fall: that happens to a player who only just arrives. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getBlockX() != to.getBlockX() || from.getBlockZ() != to.getBlockZ()) {
            notices.plays(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        notices.plays(event.getPlayer());
    }
}
