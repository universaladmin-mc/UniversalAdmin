package dev.universaladmin.config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
     * @param module the option that switches the module it belongs to
     * @param notice what the console says when the option is added, so once
     * @param how    how to switch it on; left out while the module is off, it would not work
     */
    record UpdateValue(String path, Object value, String module, String notice, String how) {
    }

    /** What an update leaves switched off until somebody wants it. */
    static final List<UpdateValue> UPDATE_VALUES = List.of(
            new UpdateValue("chat.protection.enabled", false, "modules.chat",
                    "New: chat protection against advertising, blocked words, spam and shouting. It is switched OFF, so your chat works "
                            + "as before.",
                    "To switch it on: /admin filter on, or /admin -> Chat -> Chat protection."),
            // Nothing players notice, but the team should hear from its owner that its commands are written down.
            new UpdateValue("audit.staff-commands", false, "audit.enabled",
                    "New: the audit log can also record commands like /op, /give, /gamemode and /lp when somebody of the team types them. "
                            + "It is switched OFF.",
                    "To switch it on: /admin settings set audit.staff-commands true, or /admin -> Settings -> Audit log."),
            // The ranks have no switch under "modules", so theirs always counts as on.
            new UpdateValue("ranks.protect-operators", false, "modules.ranks",
                    "New: operators can be protected from staff who are not operators. It is switched OFF, so everybody can act against "
                            + "the same players as before.",
                    "Recommended. To switch it on: ranks.protect-operators: true in config.yml, then /admin reload. If you are not an "
                            + "operator yourself, give yourself the permission uarank.owner first."),
            new UpdateValue("ranks.rights-version", "2.3", "modules.ranks",
                    "New: the schedule, for restarts, announcements and more at fixed times, /admin doctor, and permissions for the official "
                            + "extensions. An update gives nobody new permissions, so staff who have theirs from a staff rank cannot use "
                            + "them yet; operators can.",
                    "To add the permissions to the ranks: ranks.rights-version: \"2.6\" in config.yml, then restart the server."));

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

    /** What the console has to say about the options that were just added to {@code config}. */
    static List<String> notices(FileConfiguration config, List<String> added) {
        return UPDATE_VALUES.stream().filter(option -> added.contains(option.path()))
                .map(option -> option.notice() + (config.getBoolean(option.module(), true) ? " " + option.how()
                        : " It belongs to a module you switched off (" + option.module() + ")."))
                .toList();
    }

    /**
     * What applies while the file has something else than a possible value
     * there, if that is not the default: whoever writes {@code enabled: aus}
     * wants anything but an option that is on.
     */
    public static Optional<Object> valueIfUnusable(String path) {
        return UPDATE_VALUES.stream().filter(option -> option.path().equals(path)).map(UpdateValue::value).findFirst();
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
