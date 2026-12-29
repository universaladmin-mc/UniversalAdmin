package dev.universaladmin.modules.ranks;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.network.NetworkService;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Keeps the {@link StaffDirectory} up to date with what is true on this
 * server. No event tells that somebody's permissions changed, so it looks
 * every few seconds, and when somebody joins or leaves. Main thread only.
 *
 * <p>A rank somebody is given counts at once, somebody online is asked
 * directly. One that is taken away protects until it was missing twice.
 */
final class StaffTracker implements Listener, Runnable {

    static final long PERIOD_TICKS = 100;
    /** How often a server of a network reads what the others wrote, should a message get lost. */
    private static final int RUNS_PER_RELOAD = 12;

    private final StaffDirectory staff;
    private final ServerStaff server;
    private final NetworkService network;
    /** Who had less than is written down when we last looked. */
    private final Set<UUID> lower = new HashSet<>();
    private int runs;
    private boolean operatorsConfirmed;

    StaffTracker(StaffDirectory staff, ServerStaff server, NetworkService network) {
        this.staff = staff;
        this.server = server;
        this.network = network;
    }

    @Override
    public void run() {
        if (!staff.loaded()) {
            staff.load();
            return;
        }
        Collection<? extends Player> players = List.copyOf(Bukkit.getOnlinePlayers());
        Set<UUID> online = new HashSet<>();
        for (Player player : players) {
            online.add(player.getUniqueId());
            look(player.getUniqueId(), PlayerNames.real(player), false);
        }
        lower.retainAll(online);
        staff.sawOperators(server.operators(), online, !operatorsConfirmed);
        operatorsConfirmed = true;
        staff.retry();
        if (++runs % RUNS_PER_RELOAD == 0 && network.enabled()) {
            staff.load();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        joined(event.getPlayer().getUniqueId(), PlayerNames.real(event.getPlayer()));
    }

    /** First, while the permission plugin still knows them. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        left(event.getPlayer().getUniqueId(), PlayerNames.real(event.getPlayer()));
    }

    void joined(UUID player, String name) {
        Standing now = server.online(player).orElse(Standing.NONE);
        if (staff.loaded() && !lowered(player, now)) {
            staff.saw(player, name, now, true);
        }
    }

    void left(UUID player, String name) {
        Standing now = server.online(player).orElse(Standing.NONE);
        boolean seenBefore = lower.remove(player);
        if (staff.loaded() && (seenBefore || !lowered(player, now))) {
            staff.saw(player, name, now, true);
        }
    }

    /**
     * Less than before counts when it is still so the next time: some
     * permission plugins hand out the permissions a moment after the join, and
     * take them back a moment before the quit. Somebody would lose their
     * protection for as long as they are offline.
     */
    void look(UUID player, String name, boolean confirm) {
        Standing now = server.online(player).orElse(Standing.NONE);
        if (lowered(player, now) && lower.add(player)) {
            return;
        }
        lower.remove(player);
        staff.saw(player, name, now, confirm);
    }

    private boolean lowered(UUID player, Standing now) {
        return staff.own(player).filter(entry -> entry.standing().outweighs(now)).isPresent();
    }
}
