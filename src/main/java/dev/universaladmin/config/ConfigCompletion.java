package dev.universaladmin.config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Brings an existing {@code config.yml} up to date with the options of the
 * running version: every option the bundled file has and the server's file
 * does not is added with its default value and its explanation, so a new
 * option can be found where the others are. Nothing the server owner set is
 * changed or removed. Runs after {@link ConfigMigrationRunner}, which renames
 * and moves options first.
 *
 * <p>Updates install themselves. An option that would change by itself what
 * players can do therefore starts differently in an existing file than on a
 * new server - see {@link #UPDATE_VALUES}.
 */
public final class ConfigCompletion {

    /**
     * An option an existing file gets with another value than a new one.
     *
     * @param notice what the console says when the option is added, so once: what it is, and how to switch it on
     */
    public record UpdateValue(String path, Object value, String notice) {
    }

    /** What an update leaves switched off until somebody wants it. */
    static final List<UpdateValue> UPDATE_VALUES = List.of(
            new UpdateValue("chat.protection.enabled", false,
                    "New: chat protection against advertising, blocked words, spam and shouting. It is switched OFF, so your chat works "
                            + "as before. To switch it on: /admin filter on, or /admin -> Chat -> Chat protection."));

    private ConfigCompletion() {
    }

    /**
     * Adds what {@code config}, the file of an existing server, lacks from {@code defaults}.
     *
     * @return the paths of the options that were added, in the bundled file's order
     */
    public static List<String> complete(FileConfiguration config, Configuration defaults) {
        return complete(config, defaults, UPDATE_VALUES);
    }

    static List<String> complete(FileConfiguration config, Configuration defaults, List<UpdateValue> updateValues) {
        Map<String, Object> values = updateValues.stream().collect(Collectors.toMap(UpdateValue::path, UpdateValue::value));
        Set<String> existingSections = new HashSet<>();
        for (String path : config.getKeys(true)) {
            if (config.isConfigurationSection(path)) {
                existingSections.add(path);
            }
        }
        List<String> added = new ArrayList<>();
        for (String path : defaults.getKeys(true)) {
            if (defaults.isConfigurationSection(path) || config.isSet(path) || "config-version".equals(path)) {
                continue;
            }
            config.set(path, values.getOrDefault(path, defaults.get(path)));
            copyComments(config, defaults, path);
            for (String section = parent(path); section != null; section = parent(section)) {
                if (existingSections.add(section)) {
                    copyComments(config, defaults, section);
                }
            }
            added.add(path);
        }
        return added;
    }

    /** What the console has to say about the options that were just added. */
    static List<String> notices(List<String> added) {
        return UPDATE_VALUES.stream().filter(option -> added.contains(option.path())).map(UpdateValue::notice).toList();
    }

    private static void copyComments(FileConfiguration config, Configuration defaults, String path) {
        if (defaults instanceof FileConfiguration file) {
            config.setComments(path, file.getComments(path));
            config.setInlineComments(path, file.getInlineComments(path));
        }
    }

    private static String parent(String path) {
        int dot = path.lastIndexOf('.');
        return dot < 0 ? null : path.substring(0, dot);
    }
}
