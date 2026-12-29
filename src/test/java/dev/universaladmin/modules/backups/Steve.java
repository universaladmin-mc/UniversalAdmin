package dev.universaladmin.modules.backups;

import dev.universaladmin.core.PlayerRef;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.inventory.ItemStack;

/** The only player of a server in a test, with what he really carries. */
final class Steve implements PlayerInventories {

    State state = State.READY;
    /** Vanished, for every staff member. */
    boolean hidden;
    int level;
    ItemStack[] inventory = Items.inventory();
    ItemStack[] enderChest = new ItemStack[27];
    int replaced;
    int windowsClosed;
    boolean noRoom;
    /** Something throws after his items were replaced. */
    boolean breaksOff;
    /** What his player data remembers - survives a server that stops. */
    String receipt;

    void carries(ItemStack... items) {
        inventory = Items.inventory(items);
    }

    @Override
    public State state(UUID playerId) {
        return state;
    }

    @Override
    public boolean hidden(PlayerRef player, UUID viewerId) {
        return hidden && viewerId != null;
    }

    @Override
    public Optional<InventoryCapture> capture(UUID playerId, BackupCause cause, String takenBy) {
        return state != State.READY ? Optional.empty()
                : Optional.of(Captures.of(cause, level, inventory.clone(), enderChest.clone()));
    }

    @Override
    public void closeWindow(UUID playerId) {
        windowsClosed++;
    }

    @Override
    public Replaced replace(InventoryCapture expected, BackupService.Loaded backup, RestoreScope scope, RestoreOrder waited) {
        if (state != State.READY) {
            return Replaced.NOT_READY;
        }
        if (!Arrays.equals(expected.inventory(), inventory) || !Arrays.equals(expected.enderChest(), enderChest)) {
            return Replaced.CHANGED;
        }
        replaced++;
        if (scope.inventory()) {
            inventory = backup.contents().inventory().items().clone();
        }
        if (scope.enderChest()) {
            enderChest = backup.contents().enderChest().items().clone();
        }
        if (scope.experience()) {
            level = backup.summary().vitals().level();
        }
        if (breaksOff) {
            throw new IllegalStateException("another plugin");
        }
        if (waited != null) {
            receipt = waited.receipt();
        }
        return Replaced.DONE;
    }

    @Override
    public boolean received(RestoreOrder order) {
        return order.receipt().equals(receipt);
    }

    @Override
    public Given give(UUID playerId, ItemStack item) {
        if (state != State.READY) {
            return Given.NOT_READY;
        }
        if (noRoom) {
            return Given.NO_ROOM;
        }
        int free = 0;
        while (inventory[free] != null) {
            free++;
        }
        inventory[free] = item;
        return Given.DONE;
    }
}
