package dev.universaladmin.doctor;

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

/**
 * What only the main thread may ask the server for, read in one go.
 *
 * @param onlineMode whether the server itself checks the accounts of its players
 * @param address    {@code server-ip}, empty for every address of the machine
 * @param operators  how many players are operators
 */
record ServerFacts(boolean onlineMode, String address, int operators, List<PluginFact> plugins) {

    /** @param needsUniversalAdmin whether it depends on UniversalAdmin, which makes it one of its extensions */
    record PluginFact(String name, String version, boolean running, boolean needsUniversalAdmin) {
    }

    /** Main thread only. */
    static ServerFacts read(Server server, String ownName) {
        List<PluginFact> plugins = Arrays.stream(server.getPluginManager().getPlugins())
                .map(plugin -> fact(plugin, ownName))
                .sorted(Comparator.comparing(PluginFact::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        String address = server.getIp();
        return new ServerFacts(server.getOnlineMode(), address == null ? "" : address, server.getOperators().size(), plugins);
    }

    private static PluginFact fact(Plugin plugin, String ownName) {
        return new PluginFact(plugin.getName(), plugin.getPluginMeta().getVersion(), plugin.isEnabled(),
                plugin.getPluginMeta().getPluginDependencies().contains(ownName));
    }

    /** The name of the first plugin out of {@code names} that is running. */
    Optional<String> running(Collection<String> names) {
        return plugins.stream().filter(PluginFact::running).map(PluginFact::name)
                .filter(name -> names.stream().anyMatch(name::equalsIgnoreCase))
                .findFirst();
    }

    /** Whether only programs on the same machine can connect. */
    boolean onlyLocal() {
        return address.equalsIgnoreCase("localhost") || address.startsWith("127.") || address.equals("::1");
    }
}
