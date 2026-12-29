package dev.universaladmin.backup;

import org.bukkit.entity.Player;

/**
 * Takes a backup of what a player carries right before something empties or
 * replaces it, so staff can give it back. Provided by the Inventory backups
 * module through the {@link dev.universaladmin.core.ServiceRegistry} - not
 * registered while that module is switched off, so callers ask for it each
 * time:
 *
 * <pre>{@code
 * platform.services().get(InventoryBackups.class)
 *         .ifPresent(backups -> backups.beforeChange(player, InventoryBackups.Reason.CLEAR, "MyPlugin"));
 * player.getInventory().clear();
 * }</pre>
 *
 * @since 2.0
 */
public interface InventoryBackups {

    /** What is about to happen to the inventory. */
    enum Reason {
        /** Somebody empties it. */
        CLEAR,
        /** The player enters staff mode and gets its tools instead. */
        STAFF_MODE
    }

    /**
     * Copies what {@code player} carries right now and stores it in the
     * background - the caller can change the inventory as soon as this
     * returns. Call it on the main thread. Never throws, and does nothing if
     * backups for {@code reason} are switched off or nothing changed since
     * the last one.
     *
     * @param by who causes the change, shown to staff; {@code null} for the player themself
     */
    void beforeChange(Player player, Reason reason, String by);
}
