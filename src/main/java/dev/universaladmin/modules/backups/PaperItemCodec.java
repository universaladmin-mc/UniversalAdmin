package dev.universaladmin.modules.backups;

import org.bukkit.inventory.ItemStack;

/**
 * Paper's own item serialization: the item's NBT with the data version of
 * the server that wrote it, which every later Minecraft version upgrades when
 * reading. The amount is kept beside it, because Minecraft refuses to write
 * the oversized stacks some plugins hand out.
 */
public final class PaperItemCodec implements ItemCodec {

    @Override
    public byte[] encode(ItemStack item) {
        return item.asOne().serializeAsBytes();
    }

    @Override
    public ItemStack decode(byte[] bytes, int amount) {
        ItemStack item = ItemStack.deserializeBytes(bytes);
        item.setAmount(amount);
        return item;
    }
}
