package dev.universaladmin.modules.backups;

import java.util.Optional;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/**
 * The online players of this server, as far as restoring needs them - on
 * Bukkit in {@link BukkitPlayerInventories}, in memory in the tests. Main
 * thread only.
 */
public interface PlayerInventories {

    /** Whether a player's inventory can be replaced right now. */
    enum State {
        READY,
        OFFLINE,
        /** On the death screen: whatever is given now is gone at the respawn. */
        DEAD,
        /** Holding the tools of staff mode; their own inventory comes back when they leave it. */
        STAFF_MODE
    }

    enum Replaced {
        DONE,
        /** The inventory is not what the capture says any more - nothing was changed. */
        CHANGED,
        /** The player is gone, dead or in staff mode by now - nothing was changed. */
        NOT_READY
    }

    enum Given {
        DONE,
        NO_ROOM,
        NOT_READY
    }

    State state(UUID playerId);

    /** What the player carries right now; empty unless {@link State#READY}. */
    Optional<InventoryCapture> capture(UUID playerId, BackupCause cause, String takenBy);

    /**
     * Replaces what the player carries by {@code contents}, all in one tick -
     * but only if they still carry exactly what {@code expected} (the backup
     * taken right before) holds. Otherwise something they moved meanwhile
     * would exist twice or be lost.
     */
    Replaced replace(InventoryCapture expected, BackupService.Loaded backup, RestoreScope scope);

    /** Puts {@code item} into the player's inventory, completely or not at all. */
    Given give(UUID playerId, ItemStack item);
}
