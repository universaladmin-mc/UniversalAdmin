package dev.universaladmin.modules.backups;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/**
 * What a player carried at one moment. The items are copies, so everything
 * after taking it - reading them, comparing, compressing, storing - can
 * happen off the main thread while the player plays on.
 *
 * @param inventory  by the slot numbers of {@code PlayerInventory}: 0-8 hotbar, 9-35 storage, 36-39 armour (boots
 *                   first), 40 offhand; {@code null} for an empty slot
 * @param enderChest the 27 slots of the ender chest
 */
public record InventoryCapture(
        UUID playerId, String playerName, BackupCause cause, Instant takenAt, BackupSummary.Place place,
        BackupSummary.Vitals vitals, BackupSummary.Death death, String takenBy,
        ItemStack[] inventory, ItemStack[] enderChest) {

    InventoryCapture withDeath(BackupSummary.Death newDeath) {
        return new InventoryCapture(playerId, playerName, cause, takenAt, place, vitals, newDeath, takenBy, inventory, enderChest);
    }

    InventoryCapture withPlace(BackupSummary.Place newPlace) {
        return new InventoryCapture(playerId, playerName, cause, takenAt, newPlace, vitals, death, takenBy, inventory, enderChest);
    }

    boolean carriesNothing() {
        return Arrays.stream(inventory).allMatch(item -> item == null || item.isEmpty());
    }

    /** Whether the same items lie in the same slots. */
    boolean sameItems(InventoryCapture other) {
        return Arrays.equals(inventory, other.inventory) && Arrays.equals(enderChest, other.enderChest);
    }
}
