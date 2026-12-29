package dev.universaladmin.core;

import dev.universaladmin.action.Actor;
import dev.universaladmin.status.Nicks;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
     * Whether {@code reader} may know who is behind a nick of {@code playerId}:
     * the console, staff who may see it ({@link Nicks#SEE_REAL_NAME}), on
     * Discord as well, and the player themselves.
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
     * What to call a player to {@code reader}: {@code realName}, or the nick
     * for whoever may not know who is behind it. A player who left under a
     * nick keeps it ({@link Nicks#kept}).
     *
     * @param realName the name on record, see {@link #real} and {@link #of}
     * @since 2.6
     */
    public static String shownTo(CommandSender reader, UUID playerId, String realName) {
        return mayKnow(reader, playerId) ? realName : kept(playerId).map(Nicks.Nick::name).orElse(realName);
    }

    /**
     * {@link #shownTo(CommandSender, UUID, String)} on a page about one player:
     * whoever may not know who is behind a nick reads the name the page was
     * opened with, whichever of the two that is.
     *
     * @param asked the player the page is about, {@code null} if it is about nobody in particular
     * @since 2.6
     */
    public static String shownTo(CommandSender reader, PlayerRef asked, UUID playerId, String realName) {
        return asked != null && asked.id().equals(playerId) && !mayKnow(reader, playerId) ? asked.name() : shownTo(reader, playerId, realName);
    }

    /** {@link #shownTo(CommandSender, UUID, String)} for whoever runs an action. @since 2.6 */
    public static String shownTo(Actor reader, UUID playerId, String realName) {
        return mayKnow(reader, playerId) ? realName : kept(playerId).map(Nicks.Nick::name).orElse(realName);
    }

    /**
     * Whether {@code reader} asks for a nicked player by the real name without
     * being allowed to know that they are here. Such a player has to look like
     * somebody who is offline: an answer about the player who is online gives
     * the nick away. See {@link PlayerRef#name}.
     *
     * @since 2.6
     */
    public static boolean hiddenFrom(CommandSender reader, PlayerRef asked) {
        return !mayKnow(reader, asked.id()) && underAnotherName(asked);
    }

    /** {@link #hiddenFrom(CommandSender, PlayerRef)} for whoever runs an action. @since 2.6 */
    public static boolean hiddenFrom(Actor reader, PlayerRef asked) {
        return !mayKnow(reader, asked.id()) && underAnotherName(asked);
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

    private static boolean underAnotherName(PlayerRef asked) {
        return nick(asked.id()).filter(nick -> !nick.name().equalsIgnoreCase(asked.name())).isPresent();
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
