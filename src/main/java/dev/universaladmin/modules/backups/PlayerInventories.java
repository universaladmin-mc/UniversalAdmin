package dev.universaladmin.modules.backups;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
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

    /**
     * Whether the staff member {@code viewerId} may not know that the player
     * is online, here or on another server of the network: vanished for them,
     * or nicked and called by the real name ({@link PlayerNames#isBehindNick(Player, PlayerRef)}).
     * {@code null} is the console, which sees everyone.
     */
    boolean hidden(PlayerRef player, UUID viewerId);

    /** What {@code viewerId} may know of {@link #state(UUID)}: whom they cannot see is offline to them. */
    default State state(PlayerRef player, UUID viewerId) {
        return hidden(player, viewerId) ? State.OFFLINE : state(player.id());
    }

    /** What the player carries right now; empty unless {@link State#READY}. Leaves the window they look at open. */
    Optional<InventoryCapture> capture(UUID playerId, BackupCause cause, String takenBy);

    /** Closes the window the player looks at: what they put into an anvil or a crafting table comes back into the inventory. */
    void closeWindow(UUID playerId);

    /**
     * Replaces what the player carries by {@code contents}, all in one tick -
     * but only if they still carry exactly what {@code expected} (the backup
     * taken right before) holds. Otherwise something they moved meanwhile
     * would exist twice or be lost. The player is saved right away.
     *
     * @param waited the waiting order this carries out, or {@code null}. It is noted in the player's own data, which is
     *               saved together with the items: after a crash {@link #received} knows for sure.
     */
    Replaced replace(InventoryCapture expected, BackupService.Loaded backup, RestoreScope scope, RestoreOrder waited);

    /** Whether the player has got {@code order} already - the server stopped before that was noted in the database. */
    boolean received(RestoreOrder order);

    /** Puts {@code item} into the player's inventory, completely or not at all. */
    Given give(UUID playerId, ItemStack item);
}
