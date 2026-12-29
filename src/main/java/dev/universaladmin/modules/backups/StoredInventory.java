package dev.universaladmin.modules.backups;

/** The two item lists of a backup as they lie in the database - see {@link InventoryPacker}. */
public record StoredInventory(byte[] inventory, byte[] enderChest) {

    long size() {
        return (long) inventory.length + enderChest.length;
    }
}
