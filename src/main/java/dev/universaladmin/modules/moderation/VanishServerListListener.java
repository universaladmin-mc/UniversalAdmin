package dev.universaladmin.modules.moderation;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import com.destroystokyo.paper.event.server.PaperServerListPingEvent.ListedPlayerInfo;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;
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
    /** More than an answer takes: the server has counted already when it gets here. */
    private static final long COUNTED_AFTER_LEAVING = Duration.ofSeconds(1).toNanos();

    private final Server server;
    private final VanishRuntimeState vanish;
    private final LongSupplier clock;
    /** Who left while vanished, and when - {@link VanishRuntimeState} no longer knows it then. */
    private final Map<UUID, Long> left = new ConcurrentHashMap<>();
    /** How many players there were before somebody left, vanished or not. */
    private volatile Crowd before;

    private record Crowd(int players, long until) {
    }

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
        List<ListedPlayerInfo> names = event.getListedPlayers();
        // An empty server that is paused goes on naming whoever left last.
        Set<UUID> named = names.stream().map(ListedPlayerInfo::id).collect(Collectors.toSet());
        left.entrySet().removeIf(gone -> now - gone.getValue() > NAMED_AFTER_LEAVING && !named.contains(gone.getKey()));
        // A copy first: somebody may leave in the middle of it.
        ServerListPlayers players = ServerListPlayers.of(List.copyOf(server.getOnlinePlayers()).stream()
                .map(player -> new ServerListPlayers.Online(player.getUniqueId(), player.getName(), player.isAllowingServerListings()))
                .toList(), beforeSomebodyLeft(now), id -> vanish.isVanished(id) || left.containsKey(id));
        event.setNumPlayers(players.count(event.getNumPlayers()));
        players.replaceHidden(names, ListedPlayerInfo::id, ListedPlayerInfo::name, ListedPlayerInfo::new);
    }

    /** Before {@link VanishReconnectListener} forgets that they are vanished. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        long now = clock.getAsLong();
        before = new Crowd(Math.max(server.getOnlinePlayers().size(), beforeSomebodyLeft(now)), now + COUNTED_AFTER_LEAVING);
        UUID id = event.getPlayer().getUniqueId();
        if (vanish.isVanished(id)) {
            left.put(id, now);
        }
    }

    private int beforeSomebodyLeft(long now) {
        Crowd crowd = before;
        return crowd != null && now - crowd.until() <= 0 ? crowd.players() : 0;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        left.remove(event.getPlayer().getUniqueId());
    }
}
