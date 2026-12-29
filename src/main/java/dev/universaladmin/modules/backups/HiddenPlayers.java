package dev.universaladmin.modules.backups;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The vanished players one staff member cannot see, and since when they are
 * online. To that staff member they left before that - a backup taken since
 * then would tell them otherwise, so it is not shown until the player really
 * left. Main thread.
 */
public final class HiddenPlayers {

    private final Map<UUID, Instant> since;

    private HiddenPlayers(Map<UUID, Instant> since) {
        this.since = since;
    }

    public static HiddenPlayers from(Player viewer, NetworkService network) {
        return from(viewer, Bukkit.getOnlinePlayers(), network);
    }

    /** For the backups of {@code target}, who is hidden, too, if the viewer asked for a nicked player by the real name. */
    public static HiddenPlayers from(Player viewer, NetworkService network, PlayerRef target) {
        HiddenPlayers hidden = from(viewer, network);
        if (PlayerNames.isBehindNick(viewer, target)) {
            Player here = Bukkit.getPlayer(target.id());
            Instant since = here != null ? Instant.ofEpochMilli(here.getLastLogin())
                    : network.player(target.id()).map(NetworkPlayer::since).orElse(null);
            if (since != null) {
                hidden.since.put(target.id(), since);
            }
        }
        return hidden;
    }

    static HiddenPlayers from(Player viewer, Collection<? extends Player> online, NetworkService network) {
        Map<UUID, Instant> since = new HashMap<>();
        if (network.enabled()) {
            for (NetworkPlayer player : network.players()) {
                if (player.id() != null && player.since() != null && !player.id().equals(viewer.getUniqueId())
                        && !NetworkVisibility.canSee(viewer, network, player)) {
                    since.put(player.id(), player.since());
                }
            }
        }
        for (Player player : online) {
            if (hidden(viewer, player)) {
                since.put(player.getUniqueId(), Instant.ofEpochMilli(player.getLastLogin()));
            }
        }
        return new HiddenPlayers(since);
    }

    static boolean hidden(Player viewer, PlayerRef target, NetworkService network) {
        if (PlayerNames.isBehindNick(viewer, target)) {
            return true;
        }
        Player here = Bukkit.getPlayer(target.id());
        if (here != null) {
            return hidden(viewer, here);
        }
        return network.enabled() && network.player(target.id()).filter(player -> !NetworkVisibility.canSee(viewer, network, player)).isPresent();
    }

    private static boolean hidden(Player viewer, Player player) {
        return !viewer.equals(player) && !viewer.canSee(player);
    }

    public boolean hides(BackupSummary backup) {
        Instant online = since.get(backup.playerId());
        return online != null && !backup.createdAt().isBefore(online);
    }

    public List<BackupSummary> without(List<BackupSummary> backups) {
        return since.isEmpty() ? backups : backups.stream().filter(backup -> !hides(backup)).toList();
    }
}
