package dev.universaladmin.permission;

import java.util.Set;

/**
 * A permission node plus the metadata needed to register it with the server.
 *
 * @param includes what whoever has {@code node} has as well, unless it is taken
 *                 from them by name (since 2.3)
 */
public record PermissionDefinition(PermissionNode node, String description, PermissionDefault defaultValue, Set<PermissionNode> includes) {

    public PermissionDefinition {
        includes = Set.copyOf(includes);
    }

    public PermissionDefinition(PermissionNode node, String description, PermissionDefault defaultValue) {
        this(node, description, defaultValue, Set.of());
    }
}
