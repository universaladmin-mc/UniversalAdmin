package dev.universaladmin.modules.players.inventory;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * The staff member's side of slot changes that did not go through because
 * the player's inventory won (see {@link SlotSync}). Putting the slot back
 * is only half of undoing a change: an item they took out of the editor is
 * still on their cursor or in their inventory and would now exist twice, an
 * item they put in would be gone. This settles both, so no item appears or
 * disappears whoever wins.
 */
final class UndoneEdits {

    private final List<ItemStack> taken = new ArrayList<>();
    private final List<ItemStack> placed = new ArrayList<>();

    /** Notes a slot the staff member changed from {@code before} to {@code after} ({@code null} for empty) and that was put back. */
    void add(ItemStack before, ItemStack after) {
        if (before != null && after != null && before.isSimilar(after)) {
            int added = after.getAmount() - before.getAmount();
            if (added > 0) {
                placed.add(amountOf(after, added));
            } else if (added < 0) {
                taken.add(amountOf(before, -added));
            }
            return;
        }
        if (before != null) {
            taken.add(before.clone());
        }
        if (after != null) {
            placed.add(after.clone());
        }
    }

    boolean isEmpty() {
        return taken.isEmpty() && placed.isEmpty();
    }

    /**
     * What the staff member took from the editor, less what they put back
     * into it - to be collected from them again.
     */
    List<ItemStack> taken() {
        for (ItemStack item : taken) {
            for (ItemStack other : placed) {
                if (other.getAmount() > 0 && item.getAmount() > 0 && item.isSimilar(other)) {
                    int moved = Math.min(item.getAmount(), other.getAmount());
                    item.setAmount(item.getAmount() - moved);
                    other.setAmount(other.getAmount() - moved);
                }
            }
        }
        taken.removeIf(item -> item.getAmount() <= 0);
        placed.removeIf(item -> item.getAmount() <= 0);
        return taken;
    }

    /** Gives {@code viewer} back what they put into the editor - into their inventory, or at their feet if it is full. */
    void giveBack(Player viewer) {
        for (ItemStack item : placed) {
            for (ItemStack left : viewer.getInventory().addItem(item).values()) {
                viewer.getWorld().dropItem(viewer.getLocation(), left);
            }
        }
        placed.clear();
    }

    /** Takes up to {@code item}'s amount off {@code viewer}'s cursor - reduces {@code item} by what it found. */
    static void collectFromCursor(Player viewer, ItemStack item) {
        ItemStack cursor = viewer.getItemOnCursor();
        if (item.getAmount() > 0 && cursor != null && item.isSimilar(cursor)) {
            viewer.setItemOnCursor(reduce(cursor, item));
        }
    }

    /** Takes up to {@code item}'s amount out of {@code inventory} - reduces {@code item} by what it found. */
    static void collectFromInventory(Inventory inventory, ItemStack item) {
        for (int slot = 0; slot < inventory.getSize() && item.getAmount() > 0; slot++) {
            ItemStack found = inventory.getItem(slot);
            if (found != null && item.isSimilar(found)) {
                inventory.setItem(slot, reduce(found, item));
            }
        }
    }

    /** What is left of {@code found} after taking up to {@code wanted}'s amount from it ({@code null} for nothing); {@code wanted} shrinks accordingly. */
    static ItemStack reduce(ItemStack found, ItemStack wanted) {
        int moved = Math.min(found.getAmount(), wanted.getAmount());
        wanted.setAmount(wanted.getAmount() - moved);
        return moved == found.getAmount() ? null : amountOf(found, found.getAmount() - moved);
    }

    private static ItemStack amountOf(ItemStack item, int amount) {
        ItemStack copy = item.clone();
        copy.setAmount(amount);
        return copy;
    }
}
