package dev.universaladmin.update;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.plugin.Plugin;

/**
 * The extensions of this project and where their updates come from. An
 * extension names its source itself when it starts
 * ({@link dev.universaladmin.extension.ExtensionManager#updatesFrom}) - one
 * that switches itself off before that, because UniversalAdmin or another
 * plugin is too old for it or too new, never gets there. That is the one that
 * needs an update most, so UniversalAdmin recognizes it.
 *
 * <p>By the plugin's name <i>and</i> the package of its main class: a plugin
 * that is only called the same is somebody else's. Neither has changed since
 * the first release of any of them, and a new version must not change them.
 */
public final class OfficialExtensions {

    private static final Pattern REPOSITORY = Pattern.compile("universaladmin-mc/(universaladmin-[a-z0-9-]{1,40})");

    private record Known(String plugin, String classes, String id, String assetPrefix) {

        Known(String plugin, String name) {
            this(plugin, "dev.universaladmin." + name + ".", "universaladmin-" + name, "universaladmin-" + name + "-");
        }

        boolean is(Plugin installed) {
            return plugin.equals(installed.getName()) && installed.getPluginMeta().getMainClass().startsWith(classes);
        }
    }

    private static final List<Known> KNOWN = List.of(
            new Known("UniversalAdminCoreProtect", "coreprotect"),
            new Known("UniversalAdminDiscord", "discord"),
            new Known("UniversalAdminMiniMOTD", "minimotd"),
            new Known("UniversalAdminPlaceholders", "dev.universaladmin.placeholders.", "universaladmin-placeholders",
                    "universaladmin-placeholderapi-"),
            new Known("UniversalAdminTAB", "tab"),
            new Known("UniversalAdminVault", "vault"),
            new Known("UniversalAdminVoiceChat", "voicechat"),
            new Known("UniversalAdminWorldGuard", "worldguard"));

    private OfficialExtensions() {
    }

    /**
     * The name of the repository, e.g. {@code universaladmin-tab}, if it is one
     * of this project's extensions. Empty for UniversalAdmin itself and for
     * everybody else's.
     *
     * @param repository {@code "owner/name"} on GitHub
     */
    public static Optional<String> idOf(String repository) {
        Matcher official = REPOSITORY.matcher(repository.toLowerCase(Locale.ROOT));
        return official.matches() ? Optional.of(official.group(1)) : Optional.empty();
    }

    /**
     * Those among {@code plugins}, whether they run or not.
     *
     * @param jarOf where a plugin was loaded from, {@link UpdateTarget#jarOf}
     */
    static List<UpdateTarget> among(Plugin[] plugins, Function<Plugin, Optional<Path>> jarOf) {
        return Stream.of(plugins).flatMap(plugin -> KNOWN.stream().filter(known -> known.is(plugin))
                .flatMap(known -> jarOf.apply(plugin).stream().map(jar -> new UpdateTarget(plugin.getName(),
                        "universaladmin-mc/" + known.id(), known.assetPrefix(), plugin.getPluginMeta().getVersion(), jar,
                        plugin.isEnabled(), true)))).toList();
    }
}
