package dev.universaladmin.doctor;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

/**
 * What only the main thread may ask the server for, read in one go.
 *
 * @param onlineMode whether the server itself checks the accounts of its players
 * @param operators  how many players are operators
 */
record ServerFacts(boolean onlineMode, int operators, List<PluginFact> plugins) {

    /** @param needsUniversalAdmin whether it depends on UniversalAdmin, which makes it one of its extensions */
    record PluginFact(String name, String version, boolean running, boolean needsUniversalAdmin) {
    }

    /** Main thread only. */
    static ServerFacts read(Server server, String ownName) {
        List<PluginFact> plugins = Arrays.stream(server.getPluginManager().getPlugins())
                .map(plugin -> fact(plugin, ownName))
                .sorted(Comparator.comparing(PluginFact::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new ServerFacts(server.getOnlineMode(), server.getOperators().size(), plugins);
    }

    private static PluginFact fact(Plugin plugin, String ownName) {
        return new PluginFact(plugin.getName(), plugin.getPluginMeta().getVersion(), plugin.isEnabled(),
                plugin.getPluginMeta().getPluginDependencies().contains(ownName));
    }
}
