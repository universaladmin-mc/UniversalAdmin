package dev.universaladmin.modules.moderation;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import com.destroystokyo.paper.event.server.PaperServerListPingEvent.ListedPlayerInfo;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.bukkit.Server;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Leaves vanished players out of what the server answers to a server list,
 * the number as well as the names: anybody can ask, without joining. Before
 * other plugins, so that one with a number of its own (fake players, "one
 * more than there are") works it out from the right one.
 *
 * <p>The question comes in on a network thread.
 */
public final class VanishServerListListener implements Listener {

    /** Minecraft draws up the names every five seconds: for that long it still names players who have left. */
    private static final long NAMED_AFTER_LEAVING = Duration.ofSeconds(10).toNanos();

    private final Server server;
    private final VanishRuntimeState vanish;
    private final LongSupplier clock;
    /** Who left while vanished, and when - {@link VanishRuntimeState} no longer knows it then. */
    private final Map<UUID, Long> left = new ConcurrentHashMap<>();

    public VanishServerListListener(Server server, VanishRuntimeState vanish) {
        this(server, vanish, System::nanoTime);
    }

    VanishServerListListener(Server server, VanishRuntimeState vanish, LongSupplier clock) {
        this.server = server;
        this.vanish = vanish;
        this.clock = clock;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPing(PaperServerListPingEvent event) {
        if (event.shouldHidePlayers()) {
            return;
        }
        long now = clock.getAsLong();
        left.values().removeIf(at -> now - at > NAMED_AFTER_LEAVING);
        ServerListPlayers players = ServerListPlayers.of(server.getOnlinePlayers().stream()
                .map(player -> new ServerListPlayers.Online(player.getUniqueId(), player.isAllowingServerListings()))
                .toList(), id -> vanish.isVanished(id) || left.containsKey(id));
        event.setNumPlayers(players.count(event.getNumPlayers()));
        players.removeFrom(event.getListedPlayers(), ListedPlayerInfo::id, ListedPlayerInfo::name);
    }

    /** Before {@link VanishReconnectListener} forgets that they are vanished. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (vanish.isVanished(id)) {
            left.put(id, clock.getAsLong());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        left.remove(event.getPlayer().getUniqueId());
    }
}
