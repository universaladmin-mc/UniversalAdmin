package dev.universaladmin.modules.ranks;

import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;

/**
 * Registers the permission of each rank with the server, its rights as child
 * permissions. That is a feature of the server, so every permission plugin
 * knows it and a right can still be taken away from one group.
 * {@code BukkitPermissionSync} leaves permissions alone that exist already.
 */
final class RankNodes implements AutoCloseable {

    private final PluginManager plugins;
    private final RightsVersion version;

    RankNodes(PluginManager plugins, RightsVersion version) {
        this.plugins = plugins;
        this.version = version;
    }

    void register(Iterable<? extends Player> online) {
        for (StaffRank rank : StaffRank.values()) {
            Map<String, Boolean> rights = new LinkedHashMap<>();
            rank.rights(version).forEach(right -> rights.put(right.value(), true));
            add(new Permission(rank.node().value(), "Staff rank, with everything that belongs to it", PermissionDefault.FALSE, rights));
        }
        add(new Permission(Standing.WILDCARD_PROBE.value(), "Not a rank - do not give it to anybody", PermissionDefault.FALSE));
        // After a reload somebody may be online who has a rank already.
        online.forEach(Player::recalculatePermissions);
    }

    private void add(Permission permission) {
        plugins.removePermission(permission.getName());
        plugins.addPermission(permission);
    }

    @Override
    public void close() {
        for (StaffRank rank : StaffRank.values()) {
            plugins.removePermission(rank.node().value());
        }
        plugins.removePermission(Standing.WILDCARD_PROBE.value());
    }
}
