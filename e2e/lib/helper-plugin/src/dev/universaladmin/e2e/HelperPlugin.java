package dev.universaladmin.e2e;

import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Runs next to UniversalAdmin on the test servers only. It stands in for a permission plugin
 * ({@code e2e permission <player> <node> <true|false>}), prints a marker that tells the tests that the
 * output of a console command is complete ({@code e2e mark <text>}), and ends the server when the test
 * process is gone - so a killed test run never leaves a server behind.
 */
public final class HelperPlugin extends JavaPlugin implements Listener {

    private final Map<String, Map<String, Boolean>> permissions = new LinkedHashMap<>();
    private final Map<String, PermissionAttachment> attachments = new LinkedHashMap<>();

    @Override
    public void onLoad() {
        Long runner = Long.getLong("e2e.runner");
        if (runner != null) {
            ProcessHandle.of(runner).ifPresentOrElse(
                    process -> process.onExit().thenRun(() -> Runtime.getRuntime().halt(1)),
                    () -> Runtime.getRuntime().halt(1));
        }
    }

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
    }

    /** As early as permission plugins do it: whether somebody may join can depend on a permission. */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLogin(PlayerLoginEvent event) {
        attachments.remove(event.getPlayer().getName());
        apply(event.getPlayer());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 2 && args[0].equals("mark")) {
            getLogger().info("mark " + args[1]);
            return true;
        }
        if (args.length == 4 && args[0].equals("permission")) {
            permissions.computeIfAbsent(args[1], ignored -> new LinkedHashMap<>()).put(args[2], Boolean.valueOf(args[3]));
            Player player = getServer().getPlayerExact(args[1]);
            if (player != null) {
                apply(player);
                player.updateCommands();
            }
            return true;
        }
        return false;
    }

    private void apply(Player player) {
        PermissionAttachment attachment = attachments.computeIfAbsent(player.getName(), ignored -> player.addAttachment(this));
        permissions.getOrDefault(player.getName(), Map.of()).forEach(attachment::setPermission);
    }
}
