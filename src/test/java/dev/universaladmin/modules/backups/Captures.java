package dev.universaladmin.modules.backups;

import java.time.Instant;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/** Captures for tests: Steve, in survival at a fixed place, unless told otherwise. */
final class Captures {

    static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private Captures() {
    }

    static InventoryCapture of(BackupCause cause, int level, ItemStack[] inventory, ItemStack[] enderChest) {
        BackupSummary.Death death = cause == BackupCause.DEATH
                ? new BackupSummary.Death("Steve was slain by Zombie", "Zombie", DeathDrops.DROPPED) : null;
        return new InventoryCapture(STEVE, "Steve", cause, Instant.now(), new BackupSummary.Place(null, "world", 1.5, 64.0, -3.5),
                new BackupSummary.Vitals(level, 0.25f, cause == BackupCause.DEATH ? 0 : 20, 18, "SURVIVAL"), death, null, inventory, enderChest);
    }

    static InventoryCapture of(BackupCause cause, ItemStack... items) {
        return of(cause, 0, Items.inventory(items), new ItemStack[27]);
    }

    static InventoryCapture from(String server, InventoryCapture capture) {
        return capture.withPlace(new BackupSummary.Place(server, "world", 1.5, 64.0, -3.5));
    }
}
