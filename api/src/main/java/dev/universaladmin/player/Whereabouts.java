package dev.universaladmin.player;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import java.util.Collection;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Where a player is, as far as somebody may know. Vanished staff are nowhere
 * for whoever may not see them, and so is a nicked player who is called by
 * their real name: nobody of that name is online for whoever only sees the
 * nick, and a menu that said otherwise would tell them who is behind it.
 *
 * <p>For everything a menu, a button or an answer says about somebody who is
 * online: {@code Bukkit.getPlayer} finds them for everybody. What to call them
 * is up to {@link PlayerNames}. Main thread.
 *
 * @since 2.6
 */
public final class Whereabouts {

    private Whereabouts() {
    }

    /** {@code player} on this server, by the name {@code viewer} knows them by. */
    public static Optional<Player> here(CommandSender viewer, PlayerRef player) {
        return Optional.ofNullable(Bukkit.getPlayer(player.id()))
                .filter(online -> online.equals(viewer) || canSee(viewer, online) && !PlayerNames.isBehindNick(viewer, player));
    }

    /**
     * How many of {@code players} there are for {@code viewer}: without vanished staff, unless they may see them. A
     * number that is higher than the list tells that somebody is there. The console counts everybody.
     */
    public static int seen(CommandSender viewer, Collection<? extends Player> players) {
        return (int) players.stream().filter(online -> online.equals(viewer) || canSee(viewer, online)).count();
    }

    /** The same for whoever runs an action, for example the one a broadcast reports its number to. */
    public static int seen(ActionContext context, Collection<? extends Player> players) {
        Player actor = context.actor().playerId() == null ? null : Bukkit.getPlayer(context.actor().playerId());
        return actor == null ? players.size() : seen(actor, players);
    }

    /** {@code player} on another server of the network. */
    public static Optional<NetworkPlayer> elsewhere(CommandSender viewer, NetworkService network, PlayerRef player) {
        return inNetwork(viewer, network, player).filter(found -> !found.server().equalsIgnoreCase(network.serverName()));
    }

    /** {@code player} on any server of the network, this one included. */
    public static Optional<NetworkPlayer> inNetwork(CommandSender viewer, NetworkService network, PlayerRef player) {
        return !network.enabled() || PlayerNames.isBehindNick(viewer, player) ? Optional.empty()
                : network.player(player.id()).filter(found -> NetworkVisibility.canSee(viewer, network, found));
    }

    private static boolean canSee(CommandSender viewer, Player online) {
        return !(viewer instanceof Player player) || player.canSee(online);
    }
}
