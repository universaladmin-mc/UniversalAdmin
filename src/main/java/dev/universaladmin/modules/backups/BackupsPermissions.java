package dev.universaladmin.modules.backups;

import dev.universaladmin.permission.PermissionDefault;
import dev.universaladmin.permission.PermissionDefinition;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;

/** Permission nodes of the Inventory backups module. */
public final class BackupsPermissions {

    /** See the backups of players and what is in them. */
    public static final PermissionNode VIEW = PermissionNode.core("backups.view");
    /** Take a backup by hand. */
    public static final PermissionNode CREATE = PermissionNode.core("backups.create");
    /** Give a backup back, now or at the player's next join - and call a waiting one off. */
    public static final PermissionNode RESTORE = PermissionNode.core("backups.restore");
    /** Give the player a copy of a single item. */
    public static final PermissionNode TAKE = PermissionNode.core("backups.take");
    /** Teleport to where a backup was taken. */
    public static final PermissionNode TELEPORT = PermissionNode.core("backups.teleport");

    private BackupsPermissions() {
    }

    static List<PermissionDefinition> all() {
        return List.of(
                new PermissionDefinition(VIEW, "See the inventory backups of players", PermissionDefault.OP),
                new PermissionDefinition(CREATE, "Take an inventory backup by hand", PermissionDefault.OP),
                new PermissionDefinition(RESTORE, "Restore an inventory backup and cancel a waiting restore", PermissionDefault.OP),
                new PermissionDefinition(TAKE, "Give a player a copy of a single item from a backup", PermissionDefault.OP),
                new PermissionDefinition(TELEPORT, "Teleport to where an inventory backup was taken", PermissionDefault.OP));
    }
}
