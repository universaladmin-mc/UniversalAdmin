package dev.universaladmin.modules.players.inventory;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/** An {@link ItemStack} that needs no running server - a material and an amount, compared like the real one. */
public final class FakeItem extends ItemStack {

    private final Material material;
    private int amount;

    public FakeItem(Material material, int amount) {
        this.material = material;
        this.amount = amount;
    }

    @Override
    public Material getType() {
        return material;
    }

    @Override
    public int getAmount() {
        return amount;
    }

    @Override
    public void setAmount(int amount) {
        this.amount = amount;
    }

    @Override
    public boolean isEmpty() {
        return amount <= 0;
    }

    @Override
    public boolean isSimilar(ItemStack other) {
        return other != null && other.getType() == material;
    }

    @Override
    public ItemStack clone() {
        return new FakeItem(material, amount);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FakeItem item && item.material == material && item.amount == amount;
    }

    @Override
    public int hashCode() {
        return material.hashCode() * 31 + amount;
    }

    @Override
    public String toString() {
        return amount + "x" + material;
    }
}
