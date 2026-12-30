package dev.universaladmin.modules.players;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.network.NetworkService;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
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
    private final NetworkService network;
    /** Who logs in here while they are still on another server of the network. */
    private final Set<UUID> switching = ConcurrentHashMap.newKeySet();

    public PlayerActivityListener(PlayerService playerService, PlayerSessionTracker sessionTracker, NetworkService network) {
        this.playerService = playerService;
        this.sessionTracker = sessionTracker;
        this.network = network;
    }

    /** Once they have joined the network says that they are here. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        UUID playerId = event.getUniqueId();
        if (network.enabled() && network.player(playerId).filter(there -> !there.server().equalsIgnoreCase(network.serverName())).isPresent()) {
            switching.add(playerId);
        } else {
            switching.remove(playerId);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        sessionTracker.recordLogin(player.getUniqueId());
        // The server's own answers, from its file about the player: the database is about to say "now".
        long seen = player.getLastPlayed();
        sessionTracker.recordBefore(player.getUniqueId(), new PlayerSessionTracker.Before(
                seen > 0 ? Instant.ofEpochMilli(seen) : null, PlayerService.playtime(player)));
        playerService.joined(player.getUniqueId(), PlayerNames.real(player), switching.remove(player.getUniqueId()));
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
