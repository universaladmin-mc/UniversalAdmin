package dev.universaladmin.modules.backups;

import java.util.Set;
import org.bukkit.inventory.ItemStack;

/**
 * The items of a backup, read back. A part that cannot be read at all is
 * {@code null}; a single item that cannot be read leaves its slot empty and
 * is listed in {@link Part#unreadable()} - one damaged item never costs the
 * others.
 */
public record BackupContents(Part inventory, Part enderChest) {

    /** @param unreadable the slots whose item exists but could not be read on this server */
    public record Part(ItemStack[] items, Set<Integer> unreadable) {

        /** @return a copy of the item in {@code slot}, or {@code null} */
        public ItemStack item(int slot) {
            ItemStack item = slot >= 0 && slot < items.length ? items[slot] : null;
            return item == null ? null : item.clone();
        }

        /** Whether there are items in it but not one of them can be read. */
        boolean lost() {
            if (unreadable.isEmpty()) {
                return false;
            }
            for (ItemStack item : items) {
                if (item != null) {
                    return false;
                }
            }
            return true;
        }
    }

    /** Whether everything {@code scope} gives back can be read, single items aside. */
    public boolean readable(RestoreScope scope) {
        return (!scope.inventory() || readable(inventory)) && (!scope.enderChest() || readable(enderChest));
    }

    /** How many items of {@code scope} are missing because they cannot be read. */
    public int unreadable(RestoreScope scope) {
        return (scope.inventory() && inventory != null ? inventory.unreadable().size() : 0)
                + (scope.enderChest() && enderChest != null ? enderChest.unreadable().size() : 0);
    }

    private static boolean readable(Part part) {
        return part != null && !part.lost();
    }
}
