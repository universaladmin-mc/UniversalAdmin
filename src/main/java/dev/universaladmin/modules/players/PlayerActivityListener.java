package dev.universaladmin.modules.players;

import dev.universaladmin.core.PlayerNames;
import java.util.Collection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Translates {@link PlayerJoinEvent}/{@link PlayerQuitEvent} into {@link
 * PlayerService}/{@link PlayerSessionTracker} calls - nothing else, per
 * docs/development/architecture-rules.md's "no Bukkit event listeners with logic" rule and ROADMAP.md's
 * Phase 1 item for this exact listener.
 */
public final class PlayerActivityListener implements Listener {

    private final PlayerService playerService;
    private final PlayerSessionTracker sessionTracker;

    public PlayerActivityListener(PlayerService playerService, PlayerSessionTracker sessionTracker) {
        this.playerService = playerService;
        this.sessionTracker = sessionTracker;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        sessionTracker.recordLogin(event.getPlayer().getUniqueId());
        playerService.getOrCreateProfile(event.getPlayer().getUniqueId(), PlayerNames.real(event.getPlayer()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessionTracker.recordLogout(event.getPlayer().getUniqueId());
        saw(event.getPlayer());
    }

    /**
     * The module stops: with the server, usually, which disables plugins
     * before it sends its players away, so nobody tells it they leave.
     */
    void saw(Collection<? extends Player> online) {
        online.forEach(this::saw);
    }

    /** "Last seen" is when they left, not when that session began. */
    private void saw(Player player) {
        playerService.getOrCreateProfile(player.getUniqueId(), PlayerNames.real(player));
    }
}
