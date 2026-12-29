package dev.universaladmin.modules.ranks;

import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.CommandMessages;
import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.module.ModuleState;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/**
 * Without the module there is no {@link RankGuard}: everybody can act against
 * everybody again, as before there were ranks. Whoever relies on them has to
 * hear that, and "unknown command" would not tell them.
 */
public final class RanksFailure {

    private RanksFailure() {
    }

    /** Called once every module had its turn: says it if the ranks are not running, and answers whether that is so. */
    public static boolean announce(ModuleRegistry modules, CommandRegistry commands, Logger logger) {
        if (modules.state(RanksModule.ID) != ModuleState.FAILED) {
            return false;
        }
        logger.severe("THE STAFF RANKS ARE NOT RUNNING - the error is above. Nobody is protected: a helper can act against an admin or "
                + "an operator. The ranks (uarank.*) bring no permissions either. Everything else works. Fix the error and restart.");
        commands.register(new NotRunning());
        return true;
    }

    /**
     * Nobody reads the console of a server that starts. Whoever may see the
     * ranks is told after joining, each time - and cannot switch it off: it is
     * no {@link dev.universaladmin.notification.AlertKind}.
     */
    public static final class JoinWarning implements Listener {

        /** After what the other plugins say to somebody who joins. */
        private static final long DELAY_TICKS = 60;

        private final Plugin plugin;
        private final MessageService messages;

        public JoinWarning(Plugin plugin, MessageService messages) {
            this.plugin = plugin;
            this.messages = messages;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onJoin(PlayerJoinEvent event) {
            Player player = event.getPlayer();
            if (player.hasPermission(RanksPermissions.VIEW.value())) {
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> player.sendMessage(ComponentMessages.render(
                        messages.get(player, CommandMessages.PREFIX) + messages.get(player, MessageKey.of("ranks.not-running")))), DELAY_TICKS);
            }
        }
    }

    /** {@code /admin ranks} while the real one is missing. */
    private static final class NotRunning extends BaseAdminCommand {

        NotRunning() {
            super("ranks", RanksPermissions.VIEW, MessageKey.of("commands.ranks.usage"), MessageKey.of("commands.ranks.description"));
        }

        @Override
        public void execute(CommandInvocation invocation) {
            invocation.reply("ranks.not-running");
        }

        @Override
        public List<String> complete(CommandInvocation invocation) {
            return List.of();
        }
    }
}
