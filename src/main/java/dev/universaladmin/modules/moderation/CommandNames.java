package dev.universaladmin.modules.moderation;

import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;

/** Finds a typed command in a list of commands from {@code config.yml}. */
final class CommandNames {

    private CommandNames() {
    }

    /**
     * As typed or by its real name - {@code /minecraft:tell} and another
     * plugin's alias of {@code /msg} count, too.
     *
     * @param names   with or without the slash
     * @param message what the player typed
     */
    static boolean matches(List<String> names, String message) {
        if (names.isEmpty()) {
            return false;
        }
        String typed = message.substring(message.startsWith("/") ? 1 : 0).trim().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        String label = typed.substring(typed.indexOf(':') + 1);
        Command command = Bukkit.getCommandMap().getCommand(typed);
        return names.stream().map(entry -> entry.startsWith("/") ? entry.substring(1) : entry)
                .anyMatch(entry -> entry.equalsIgnoreCase(label) || (command != null && entry.equalsIgnoreCase(command.getName())));
    }
}
