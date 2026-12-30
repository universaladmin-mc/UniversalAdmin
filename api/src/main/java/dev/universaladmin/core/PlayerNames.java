package dev.universaladmin.core;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.universaladmin.action.Actor;
import dev.universaladmin.status.Nicks;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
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
 * <p>{@link #of} and {@link #real} always give the real name: a nicked player
 * ({@link Nicks}) is named by their own name there, not by the nick everyone
 * else sees. That is for the audit log and for what is stored. Before somebody
 * reads a name, it goes through {@link #shownTo}.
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
        Optional<Nicks.Nick> nick = kept(playerId);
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
        return onServer(playerId).orElse(playerId.toString());
    }

    /**
     * What the server knows itself. Its list of accounts comes first, which it
     * writes when somebody logs in: what it saved about the player has the
     * name of their profile at that moment, and that is the nick after a crash
     * and for whoever died under one before 2.6.
     */
    private static Optional<String> onServer(UUID playerId) {
        PlayerProfile account = Bukkit.createProfile(playerId);
        if (account != null) {
            account.completeFromCache();
            if (account.getName() != null && !account.getName().isBlank()) {
                return Optional.of(account.getName());
            }
        }
        return Optional.ofNullable(Bukkit.getOfflinePlayer(playerId)).map(OfflinePlayer::getName);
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
     * The real name of the player {@code playerId}, if they have a nick -
     * {@code name} is the nick then, or the real one already; {@code name}
     * itself otherwise. Also for somebody who left under a nick.
     *
     * @since 1.6
     */
    public static String real(UUID playerId, String name) {
        if (playerId == null) {
            return name;
        }
        return kept(playerId).map(Nicks.Nick::realName).orElse(name);
    }

    /**
     * Whether {@code reader} may know who is behind a nick of {@code playerId}:
     * the console, staff who may see it ({@link Nicks#SEE_REAL_NAME}), on
     * Discord as well, and the player themselves. Everything below asks this.
     *
     * @since 2.6
     */
    public static boolean mayKnow(CommandSender reader, UUID playerId) {
        return reader instanceof ConsoleCommandSender || reader.hasPermission(Nicks.SEE_REAL_NAME.value())
                || reader instanceof Player player && playerId != null && playerId.equals(player.getUniqueId());
    }

    /** {@link #mayKnow(CommandSender, UUID)} for whoever runs an action. @since 2.6 */
    public static boolean mayKnow(Actor reader, UUID playerId) {
        return reader.playerId() != null && reader.playerId().equals(playerId) || reader.hasPermission(Nicks.SEE_REAL_NAME);
    }

    /**
     * The real name behind the nick of {@code playerId}, for a viewer who
     * may know it ({@link #mayKnow}) - for menus that list players. Empty if
     * the player is not nicked or the viewer may not know.
     *
     * @since 1.6
     */
    public static Optional<String> revealedTo(Player viewer, UUID playerId) {
        return mayKnow(viewer, playerId) ? nick(playerId).map(Nicks.Nick::realName) : Optional.empty();
    }

    /**
     * What to call a player to {@code reader}: {@code realName}, or the nick
     * for whoever may not know who is behind it. A player who left under a
     * nick keeps it ({@link Nicks#kept}).
     *
     * @param realName the name on record, see {@link #real} and {@link #of}
     * @since 2.6
     */
    public static String shownTo(CommandSender reader, UUID playerId, String realName) {
        return shown(mayKnow(reader, playerId), playerId, realName);
    }

    /** {@link #shownTo(CommandSender, UUID, String)} for whoever runs an action. @since 2.6 */
    public static String shownTo(Actor reader, UUID playerId, String realName) {
        return shown(mayKnow(reader, playerId), playerId, realName);
    }

    /**
     * The name a menu calls {@code player} by for {@code viewer}: the real one
     * if they may know it, the one everybody sees otherwise.
     *
     * @since 2.5
     */
    public static String shownTo(Player viewer, Player player) {
        return shownTo(viewer, player.getUniqueId(), real(player));
    }

    /**
     * Whether {@code player} is called by another name than the nick they are
     * shown under, and {@code viewer} may not know that this is them. To them
     * nobody of that name is online: such a player has to look like somebody
     * who is offline, because an answer about the player who is online gives
     * the nick away. See {@link PlayerRef#name} and
     * {@link dev.universaladmin.player.Whereabouts#here}.
     *
     * @since 2.5
     */
    public static boolean isBehindNick(Player viewer, PlayerRef player) {
        return isBehindNick((CommandSender) viewer, player);
    }

    /** {@link #isBehindNick(Player, PlayerRef)} for whoever runs a command. @since 2.6 */
    public static boolean isBehindNick(CommandSender viewer, PlayerRef player) {
        return !mayKnow(viewer, player.id()) && isBehindNick(player);
    }

    /** {@link #isBehindNick(Player, PlayerRef)} for whoever runs an action. @since 2.6 */
    public static boolean isBehindNick(Actor viewer, PlayerRef player) {
        return !mayKnow(viewer, player.id()) && isBehindNick(player);
    }

    /**
     * Whether {@code player} is nicked right now and called by another name
     * than the nick - the real one.
     *
     * @since 2.5
     */
    public static boolean isBehindNick(PlayerRef player) {
        return nick(player.id()).filter(nick -> !nick.name().equalsIgnoreCase(player.name())).isPresent();
    }

    /**
     * {@code found} under the name {@code typed} by {@code sender}, if that is
     * the real name behind a nick they may not look behind: the answer to a
     * name must not be the nick.
     *
     * @since 2.5
     */
    public static PlayerRef asTyped(CommandSender sender, String typed, PlayerRef found) {
        return nick(found.id()).map(nick -> new PlayerRef(found.id(), nick.realName()))
                .filter(real -> real.name().equalsIgnoreCase(typed) && isBehindNick(sender, real)).orElse(found);
    }

    /**
     * How a record about {@code asked} - a punishment, a report - calls them on
     * a page {@code viewer} opened for {@code asked}. Records keep the real
     * name, and beside the nick the page was opened with it would tell who
     * that is.
     *
     * @since 2.5
     */
    public static String inRecordOf(Player viewer, PlayerRef asked, String recorded) {
        return inRecordOf(viewer, asked, asked.id(), recorded);
    }

    /**
     * What a record about the player {@code playerId} calls them, in a list or
     * an answer that is about {@code asked}: by the name {@code reader} asked
     * with if it is the same player, like everywhere else otherwise
     * ({@link #shownTo(CommandSender, UUID, String)}).
     *
     * @param asked {@code null} if nobody in particular was asked for
     * @since 2.6
     */
    public static String inRecordOf(CommandSender reader, PlayerRef asked, UUID playerId, String recorded) {
        return recorded(mayKnow(reader, playerId), asked, playerId, recorded);
    }

    /** {@link #inRecordOf(CommandSender, PlayerRef, UUID, String)} for whoever runs an action. @since 2.6 */
    public static String inRecordOf(Actor reader, PlayerRef asked, UUID playerId, String recorded) {
        return recorded(mayKnow(reader, playerId), asked, playerId, recorded);
    }

    /**
     * The nicks {@code reader} may not look behind, by the player: a search
     * through records has to find these players by the nick and not by the
     * real name on record. Empty for whoever may know everybody.
     *
     * @since 2.6
     */
    public static Map<UUID, String> nicksTo(CommandSender reader) {
        return nicks().map(Nicks::allKept).orElse(List.of()).stream()
                .filter(nick -> !mayKnow(reader, nick.playerId()))
                .collect(Collectors.toMap(Nicks.Nick::playerId, Nicks.Nick::name, (first, second) -> first));
    }

    /**
     * Whether {@code name} is the nick of the player {@code playerId} - also
     * while they are offline ({@link Nicks#kept}).
     *
     * @since 2.6
     */
    public static boolean isNick(UUID playerId, String name) {
        return kept(playerId).filter(nick -> nick.name().equalsIgnoreCase(name)).isPresent();
    }

    /**
     * Whether {@code shown} is called by a nick, and {@code reader} may not
     * know who it is.
     *
     * @since 2.6
     */
    public static boolean isNickTo(CommandSender reader, PlayerRef shown) {
        return !mayKnow(reader, shown.id()) && isNick(shown.id(), shown.name());
    }

    private static String shown(boolean known, UUID playerId, String realName) {
        return known ? realName : kept(playerId).map(Nicks.Nick::name).orElse(realName);
    }

    /** By the real name nobody learns anything: all records say what they always say. */
    private static String recorded(boolean known, PlayerRef asked, UUID playerId, String recorded) {
        if (asked == null || !asked.id().equals(playerId)) {
            return shown(known, playerId, recorded);
        }
        boolean byAnotherName = !known && kept(playerId).filter(nick -> !nick.realName().equalsIgnoreCase(asked.name())).isPresent();
        return byAnotherName ? asked.name() : recorded;
    }

    /** Remembers a name UniversalAdmin resolved some other way (another server, the shared player profiles). */
    public static void remember(UUID playerId, String name) {
        if (playerId == null || name == null || name.isBlank()) {
            return;
        }
        if (isNick(playerId, name)) {
            // The network shows nicked players under their nick - not a name to keep.
            return;
        }
        synchronized (RECENT) {
            RECENT.put(playerId, name);
        }
    }

    private static Optional<Nicks.Nick> nick(UUID playerId) {
        return nicks().flatMap(nicks -> nicks.nick(playerId));
    }

    private static Optional<Nicks.Nick> kept(UUID playerId) {
        return playerId == null ? Optional.empty() : nicks().flatMap(nicks -> nicks.kept(playerId));
    }

    private static Optional<Nicks> nicks() {
        return UniversalAdminProvider.find().flatMap(platform -> platform.services().get(Nicks.class));
    }
}
