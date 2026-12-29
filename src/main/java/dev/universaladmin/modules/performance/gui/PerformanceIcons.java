package dev.universaladmin.modules.performance.gui;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;

/** What a kind of entity looks like in a menu: its spawn egg, or the item it is. */
final class PerformanceIcons {

    private PerformanceIcons() {
    }

    static Material of(EntityType type) {
        if (type == EntityType.ITEM) {
            return Material.APPLE;
        }
        Material egg = Material.matchMaterial(type.name() + "_SPAWN_EGG");
        Material item = egg != null ? egg : Material.matchMaterial(type.name());
        return item != null && item.isItem() ? item : Material.ARMOR_STAND;
    }
}
