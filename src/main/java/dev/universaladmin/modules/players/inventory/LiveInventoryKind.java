package dev.universaladmin.modules.players.inventory;

import dev.universaladmin.modules.players.PlayerPermissions;
import dev.universaladmin.permission.PermissionNode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

/** What a live editor shows: the player's inventory (storage, armor, offhand) or their ender chest. */
public enum LiveInventoryKind {

    INVENTORY(PlayerPermissions.INVENTORY_VIEW, PlayerPermissions.INVENTORY_EDIT) {
        @Override
        Inventory inventoryOf(Player player) {
            return player.getInventory();
        }
    },
    ENDER_CHEST(PlayerPermissions.ENDERCHEST_VIEW, PlayerPermissions.ENDERCHEST_EDIT) {
        @Override
        Inventory inventoryOf(Player player) {
            return player.getEnderChest();
        }
    };

    private final PermissionNode view;
    private final PermissionNode edit;

    LiveInventoryKind(PermissionNode view, PermissionNode edit) {
        this.view = view;
        this.edit = edit;
    }

    abstract Inventory inventoryOf(Player player);

    boolean mayView(Player staff) {
        return staff.hasPermission(view.value());
    }

    boolean mayEdit(Player staff) {
        return staff.hasPermission(edit.value());
    }
}
