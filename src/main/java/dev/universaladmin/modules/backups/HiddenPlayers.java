package dev.universaladmin.modules.backups;

import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    /** {@code playerId} if they are on this server and {@code viewer} may know it. */
    public static Optional<Player> visible(Player viewer, UUID playerId) {
        return Optional.ofNullable(Bukkit.getPlayer(playerId)).filter(player -> !hidden(viewer, player));
    }

    static boolean hidden(Player viewer, UUID playerId, NetworkService network) {
        Player here = Bukkit.getPlayer(playerId);
        if (here != null) {
            return hidden(viewer, here);
        }
        return network.enabled() && network.player(playerId).filter(player -> !NetworkVisibility.canSee(viewer, network, player)).isPresent();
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
