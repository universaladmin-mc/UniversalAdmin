package dev.universaladmin.core;

import dev.universaladmin.status.Nicks;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Best-known name for a player UUID, for display and audit texts - so the
 * audit log says "Banned Steve" instead of "Banned 069a79f4-...". Uses the
 * server's own player cache plus the names UniversalAdmin resolved itself
 * recently ({@link #remember}) - in network mode that covers players who
 * only ever played on another server. Never a network or database lookup,
 * so it is cheap and safe on any thread; falls back to the UUID itself for a
 * player nobody has seen, and when no server is running at all (unit tests).
 *
 * <p>Always the real name: a nicked player ({@link Nicks}) is named by their
 * own name here, not by the nick everyone else sees.
 */
public final class PlayerNames {

    private static final int REMEMBERED = 1024;

    private static final Map<UUID, String> RECENT = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, String> eldest) {
            return size() > REMEMBERED;
        }
    };

    private PlayerNames() {
    }

    public static String of(UUID playerId) {
        if (playerId == null) {
            return "-";
        }
        Optional<Nicks.Nick> nick = nick(playerId);
        if (nick.isPresent()) {
            return nick.get().realName();
        }
        synchronized (RECENT) {
            String remembered = RECENT.get(playerId);
            if (remembered != null) {
                return remembered;
            }
        }
        if (Bukkit.getServer() == null) {
            return playerId.toString();
        }
        OfflinePlayer player = Bukkit.getOfflinePlayer(playerId);
        String name = player.getName();
        return name != null ? name : playerId.toString();
    }

    /**
     * The player's own name - {@code Player#getName()} returns the nick while
     * they are nicked. What to record (punishments, notes, profiles) and to
     * act under; what other players see is {@code getName()}.
     *
     * @since 1.6
     */
    public static String real(Player player) {
        return real(player.getUniqueId(), player.getName());
    }

    /**
     * The real name of the player {@code playerId}, if {@code name} is a nick
     * they are shown under right now; {@code name} itself otherwise.
     *
     * @since 1.6
     */
    public static String real(UUID playerId, String name) {
        if (playerId == null) {
            return name;
        }
        return nick(playerId).map(Nicks.Nick::realName).orElse(name);
    }

    /**
     * The real name behind the nick of {@code playerId}, for a viewer who
     * may see it ({@link Nicks#SEE_REAL_NAME}) - for menus that list
     * players. Empty if the player is not nicked or the viewer may not know.
     *
     * @since 1.6
     */
    public static Optional<String> revealedTo(Player viewer, UUID playerId) {
        if (!viewer.hasPermission(Nicks.SEE_REAL_NAME.value())) {
            return Optional.empty();
        }
        return nick(playerId).map(Nicks.Nick::realName);
    }

    /**
     * The name a menu calls {@code player} by for {@code viewer}: the real one
     * if they may see it, the one everybody sees otherwise.
     *
     * @since 2.5
     */
    public static String shownTo(Player viewer, Player player) {
        return revealedTo(viewer, player.getUniqueId()).orElse(player.getName());
    }

    /**
     * Whether {@code player} is called by the real name behind a nick that
     * {@code viewer} may not look behind. To them nobody of that name is
     * online; what would say otherwise tells them who is behind the nick.
     *
     * @since 2.5
     */
    public static boolean isBehindNick(Player viewer, PlayerRef player) {
        return isBehindNick(player) && !viewer.getUniqueId().equals(player.id()) && !viewer.hasPermission(Nicks.SEE_REAL_NAME.value());
    }

    /**
     * Whether {@code player} is called by the real name behind the nick they
     * are shown under right now.
     *
     * @since 2.5
     */
    public static boolean isBehindNick(PlayerRef player) {
        return nick(player.id()).filter(nick -> nick.realName().equalsIgnoreCase(player.name())
                && !nick.name().equalsIgnoreCase(player.name())).isPresent();
    }

    /**
     * {@code found} under the name {@code typed} by {@code sender}, if that is
     * the real name behind a nick they may not look behind: the answer to a
     * name must not be the nick.
     *
     * @since 2.5
     */
    public static PlayerRef asTyped(CommandSender sender, String typed, PlayerRef found) {
        if (!(sender instanceof Player viewer)) {
            return found;
        }
        return nick(found.id()).map(nick -> new PlayerRef(found.id(), nick.realName()))
                .filter(real -> real.name().equalsIgnoreCase(typed) && isBehindNick(viewer, real)).orElse(found);
    }

    /**
     * How a record about {@code asked} - a punishment, a report - calls them on
     * a page {@code viewer} opened for {@code asked}. Records keep the real
     * name, and beside the nick the page was opened with it would tell who
     * that is. In a list about everybody the recorded name stands alone.
     *
     * @since 2.5
     */
    public static String inRecordOf(Player viewer, PlayerRef asked, String recorded) {
        return nick(asked.id()).filter(nick -> nick.name().equalsIgnoreCase(asked.name()))
                .filter(nick -> isBehindNick(viewer, new PlayerRef(asked.id(), nick.realName())))
                .map(nick -> asked.name()).orElse(recorded);
    }

    /** Remembers a name UniversalAdmin resolved some other way (another server, the shared player profiles). */
    public static void remember(UUID playerId, String name) {
        if (playerId == null || name == null || name.isBlank()) {
            return;
        }
        if (nick(playerId).filter(nick -> nick.name().equalsIgnoreCase(name)).isPresent()) {
            // The network shows nicked players under their nick - not a name to keep.
            return;
        }
        synchronized (RECENT) {
            RECENT.put(playerId, name);
        }
    }

    private static Optional<Nicks.Nick> nick(UUID playerId) {
        return UniversalAdminProvider.find()
                .flatMap(platform -> platform.services().get(Nicks.class))
                .flatMap(nicks -> nicks.nick(playerId));
    }
}
