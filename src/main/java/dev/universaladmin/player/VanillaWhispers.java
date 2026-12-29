package dev.universaladmin.player;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.status.Nicks;
import dev.universaladmin.status.PlayerStatus;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;

/**
 * The game's own {@code /msg}, {@code /tell} and {@code /w} look players up by
 * the name they joined with: they know nobody by a nick, find a nicked player
 * by the real name and answer with the nick, and find a vanished player.
 * Those three are the only commands of the game that everybody may use and
 * that take the name of a player.
 *
 * <p>Here the nick is replaced by the name the game knows, and the name of
 * somebody the sender may not know to be online by one nobody has. The game
 * itself then answers as it always does, in the same words and as fast.
 *
 * <p>A command of the same name from another plugin is left alone: that one
 * has its own way to look players up.
 */
public final class VanillaWhispers implements Listener {

    /** What the game asks for {@code /msg} and both of its aliases. */
    private static final String PERMISSION = "minecraft.command.msg";
    /** Not a name an account can have, and the game reads it as one all the same. */
    static final String NOBODY = "-";

    /**
     * With a message: without one the game quotes the line in its answer and
     * looks for nobody. The game reads a name in quotes, too.
     */
    private static final Pattern LINE = Pattern.compile(
            "(?<command>/?(?<label>(?:minecraft:)?(?:msg|tell|w)) )(?<quote>[\"']?)(?<name>[^\\s\"'@]+)\\k<quote>(?<message> .+)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** Not the names some proxies make up, with an asterisk in front for example. */
    private static final Pattern READ_WITHOUT_QUOTES = Pattern.compile("[A-Za-z0-9_.+-]+");

    private final ServiceRegistry services;

    public VanillaWhispers(ServiceRegistry services) {
        this.services = services;
    }

    /**
     * Last of all, although the line is changed here: whoever logs commands or
     * shows them to staff reads what was typed, not whose nick it is.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        rewritten(event.getPlayer(), event.getMessage()).ifPresent(event::setMessage);
    }

    /** The console reads the nicks of the players, so it may use them. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(ServerCommandEvent event) {
        rewritten(event.getSender(), event.getCommand()).ifPresent(event::setCommand);
    }

    /** {@code line} with the name the game should look for; empty if it is right already or not the game's command. */
    Optional<String> rewritten(CommandSender sender, String line) {
        Matcher matcher = LINE.matcher(line);
        if (!matcher.matches() || !isTheGames(matcher.group("label"))) {
            return Optional.empty();
        }
        return nameFor(sender, matcher.group("name")).map(name -> matcher.group("command") + name + matcher.group("message"));
    }

    private static boolean isTheGames(String label) {
        Command command = Bukkit.getCommandMap().getCommand(label.toLowerCase(Locale.ROOT));
        return command != null && !(command instanceof PluginIdentifiableCommand) && PERMISSION.equals(command.getPermission());
    }

    private Optional<String> nameFor(CommandSender sender, String typed) {
        Player found = Bukkit.getPlayerExact(typed);
        if (found != null) {
            boolean nobody = vanishedFor(sender, found) || PlayerNames.isBehindNick(sender, new PlayerRef(found.getUniqueId(), typed));
            return nobody ? Optional.of(NOBODY) : Optional.empty();
        }
        return services.get(Nicks.class).flatMap(nicks -> nicks.byName(typed))
                .filter(nick -> Bukkit.getPlayer(nick.playerId()) != null)
                .filter(nick -> !vanishedFor(sender, Bukkit.getPlayer(nick.playerId())))
                .map(nick -> READ_WITHOUT_QUOTES.matcher(nick.realName()).matches() ? nick.realName() : '"' + nick.realName() + '"');
    }

    /** Vanished with UniversalAdmin: other plugins hide players for other reasons, and whispering is not theirs to forbid. */
    private boolean vanishedFor(CommandSender sender, Player target) {
        return sender instanceof Player player && !player.equals(target) && !player.canSee(target)
                && services.get(PlayerStatus.class).filter(status -> status.vanished(target.getUniqueId())).isPresent();
    }
}
