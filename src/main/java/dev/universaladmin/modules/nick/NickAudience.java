package dev.universaladmin.modules.nick;

import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import dev.universaladmin.status.Nicks;
import java.util.Comparator;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Who reads which nicks in a list: a vanished player is left out for staff
 * who do not see them, or the list would say that they are online.
 */
public final class NickAudience {

    private final Nicks nicks;
    private final NetworkService network;

    public NickAudience(Nicks nicks, NetworkService network) {
        this.nicks = nicks;
        this.network = network;
    }

    /** Every nick shown right now that {@code reader} may know of, by name. Main thread. */
    public List<Nicks.Nick> nicksFor(CommandSender reader) {
        return nicks.active().stream().filter(nick -> maySee(reader, nick)).sorted(Comparator.comparing(Nicks.Nick::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private boolean maySee(CommandSender reader, Nicks.Nick nick) {
        if (!(reader instanceof Player viewer) || viewer.getUniqueId().equals(nick.playerId())) {
            return true;
        }
        Player here = Bukkit.getPlayer(nick.playerId());
        if (here != null) {
            return viewer.canSee(here);
        }
        return !network.enabled() || network.player(nick.playerId()).map(player -> NetworkVisibility.canSee(viewer, network, player)).orElse(true);
    }
}
