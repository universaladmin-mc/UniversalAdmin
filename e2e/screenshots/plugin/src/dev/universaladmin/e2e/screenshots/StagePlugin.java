package dev.universaladmin.e2e.screenshots;

import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.UniversalAdminProvider;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Arrays;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Only on the server the screenshots are taken on. {@code stage as <player> <text>} types for a player - a command with a
 * slash, anything else is said in the chat -, {@code stage workbench <player>} opens a crafting table for a player, and
 * {@code stage sql <file>} runs a script on the plugin's database.
 */
public final class StagePlugin extends JavaPlugin {

    @Override
    @SuppressWarnings("deprecation")
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            if (args.length > 2 && args[0].equals("as")) {
                Player player = getServer().getPlayerExact(args[1]);
                String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                if (player == null) {
                    throw new IllegalStateException(args[1] + " is not here");
                }
                if (text.startsWith("/")) {
                    player.performCommand(text.substring(1));
                } else {
                    player.chat(text);
                }
            } else if (args.length == 2 && args[0].equals("workbench")) {
                getServer().getPlayerExact(args[1]).openWorkbench(null, true);
            } else if (args.length == 2 && args[0].equals("sql")) {
                sql(Path.of(args[1]));
            } else {
                throw new IllegalArgumentException(String.join(" ", args));
            }
            getLogger().info("done " + args[0]);
        } catch (Exception | LinkageError e) {
            getLogger().warning("failed: " + e);
        }
        return true;
    }

    private static void sql(Path file) throws Exception {
        UniversalAdmin platform = UniversalAdminProvider.get();
        try (Connection connection = platform.storage().dataSource().getConnection(); Statement statement = connection.createStatement()) {
            for (String line : Files.readAllLines(file)) {
                if (!line.isBlank()) {
                    statement.execute(line);
                }
            }
        }
    }
}
