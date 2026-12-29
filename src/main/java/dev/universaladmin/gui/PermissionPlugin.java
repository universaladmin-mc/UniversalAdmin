package dev.universaladmin.gui;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Which plugin hands out permissions on this server - without one there are only operators, and an operator may do everything. */
final class PermissionPlugin {

    static final String LUCK_PERMS = "LuckPerms";

    private static final List<String> KNOWN = List.of(LUCK_PERMS, "UltraPermissions", "PowerRanks", "GroupManager", "PermissionsEx",
            "bPermissions", "zPermissions", "PermissionsPlus", "Privileges");

    private PermissionPlugin() {
    }

    /** @param enabled whether the plugin of that name is running */
    static Optional<String> find(Predicate<String> enabled) {
        return KNOWN.stream().filter(enabled).findFirst();
    }
}
