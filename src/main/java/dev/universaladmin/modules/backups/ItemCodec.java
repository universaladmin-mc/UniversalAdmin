package dev.universaladmin.modules.backups;

import org.bukkit.inventory.ItemStack;

/**
 * One item to bytes and back. The only part of storing an inventory that
 * needs a running server - see {@link PaperItemCodec}. Called off the main
 * thread, on copies.
 */
public interface ItemCodec {

    /** The item without its amount. */
    byte[] encode(ItemStack item);

    /** @throws RuntimeException if this server cannot read the item (damaged, or from a newer Minecraft version) */
    ItemStack decode(byte[] bytes, int amount);
}
