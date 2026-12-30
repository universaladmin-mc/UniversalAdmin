package dev.universaladmin.modules.backups;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.PlayerStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

/** {@link PlayerInventories} on the running server. Main thread only. */
public final class BukkitPlayerInventories implements PlayerInventories {

    /** On the player: {@link RestoreOrder#receipt()} of the last waiting restore they received. */
    private static final NamespacedKey RECEIVED = new NamespacedKey("universaladmin", "received_restore");
    /** The 2x2 grid of the player's own inventory - a crafting table has nine. */
    private static final int OWN_GRID = 4;

    private final ServiceRegistry services;
    private final NetworkService network;

    public BukkitPlayerInventories(ServiceRegistry services, NetworkService network) {
        this.services = services;
        this.network = network;
    }

    @Override
    public State state(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return State.OFFLINE;
        }
        if (!ownInventory(player)) {
            return State.STAFF_MODE;
        }
        return player.isDead() ? State.DEAD : State.READY;
    }

    @Override
    public boolean hidden(PlayerRef player, UUID viewerId) {
        Player viewer = viewerId == null ? null : Bukkit.getPlayer(viewerId);
        return viewer != null && HiddenPlayers.hidden(viewer, player, network);
    }

    /** {@code false} while they hold the tools of staff mode - also after a crash, until their own things are back. */
    private boolean ownInventory(Player player) {
        return services.get(PlayerStatus.class).map(status -> status.ownInventory(player)).orElse(true);
    }

    @Override
    public Optional<InventoryCapture> capture(UUID playerId, BackupCause cause, String takenBy) {
        if (state(playerId) != State.READY) {
            return Optional.empty();
        }
        return capture(Bukkit.getPlayer(playerId), cause, takenBy);
    }

    @Override
    public void closeWindow(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            player.closeInventory();
        }
    }

    /**
     * What {@code player} carries right now, whatever state they are in -
     * for events. Empty if it is not their own inventory (staff mode), or if
     * this is no real player (an NPC of another plugin).
     */
    Optional<InventoryCapture> capture(Player player, BackupCause cause, String takenBy) {
        if (player.hasMetadata("NPC") || !ownInventory(player)) {
            return Optional.empty();
        }
        Location location = player.getLocation();
        BackupSummary.Place place = new BackupSummary.Place(network.enabled() ? network.serverName() : null,
                location.getWorld().getName(), location.getX(), location.getY(), location.getZ());
        BackupSummary.Vitals vitals = new BackupSummary.Vitals(player.getLevel(), player.getExp(), player.getHealth(),
                player.getFoodLevel(), player.getGameMode().name());
        ItemStack[] inventory = copy(player.getInventory());
        keepLoose(player, inventory);
        return Optional.of(new InventoryCapture(player.getUniqueId(), PlayerNames.real(player), cause,
                Instant.now().truncatedTo(ChronoUnit.MILLIS), place, vitals, null, takenBy, inventory, copy(player.getEnderChest())));
    }

    private static ItemStack[] copy(Inventory inventory) {
        ItemStack[] items = inventory.getContents();
        for (int slot = 0; slot < items.length; slot++) {
            items[slot] = items[slot] == null || items[slot].isEmpty() ? null : items[slot].clone();
        }
        return items;
    }

    /**
     * What the player has picked up with the mouse or put into the crafting
     * grid of their inventory in this moment lies in no slot - it goes into
     * free ones.
     */
    private static void keepLoose(Player player, ItemStack[] inventory) {
        List<ItemStack> loose = new ArrayList<>();
        loose.add(player.getItemOnCursor());
        if (player.getOpenInventory().getTopInventory() instanceof CraftingInventory grid && grid.getMatrix().length == OWN_GRID) {
            loose.addAll(Arrays.asList(grid.getMatrix()));
        }
        int slot = 0;
        int storage = player.getInventory().getStorageContents().length;
        for (ItemStack item : loose) {
            if (item == null || item.isEmpty()) {
                continue;
            }
            while (slot < storage && inventory[slot] != null) {
                slot++;
            }
            if (slot == storage) {
                return;
            }
            inventory[slot] = item.clone();
        }
    }

    @Override
    public Replaced replace(InventoryCapture expected, BackupService.Loaded backup, RestoreScope scope, RestoreOrder waited) {
        UUID playerId = expected.playerId();
        if (state(playerId) != State.READY) {
            return Replaced.NOT_READY;
        }
        Player player = Bukkit.getPlayer(playerId);
        // Compared first: a window is only closed if the restore can happen, not again and again
        // for an inventory in which a plugin changes something every tick.
        if (!unchanged(player, expected)) {
            return Replaced.CHANGED;
        }
        player.closeInventory();
        if (state(playerId) != State.READY) {
            return Replaced.NOT_READY;
        }
        // What was on the cursor, in the crafting grid or in an anvil is back in the inventory now.
        if (!unchanged(player, expected)) {
            return Replaced.CHANGED;
        }
        if (scope.inventory()) {
            fill(player.getInventory(), backup.contents().inventory().items());
        }
        if (scope.enderChest()) {
            fill(player.getEnderChest(), backup.contents().enderChest().items());
        }
        BackupSummary summary = backup.summary();
        if (scope.experience()) {
            player.setLevel(Math.max(0, summary.vitals().level()));
            player.setExp(Math.clamp(summary.vitals().progress(), 0f, 1f));
        }
        if (scope == RestoreScope.EVERYTHING) {
            heal(player, summary);
        }
        if (waited != null) {
            player.getPersistentDataContainer().set(RECEIVED, PersistentDataType.STRING, waited.receipt());
        }
        // Not only with the next autosave: a crash until then would take back what the database says they have.
        player.saveData();
        return Replaced.DONE;
    }

    private boolean unchanged(Player player, InventoryCapture expected) {
        return capture(player, expected.cause(), expected.takenBy()).filter(expected::sameItems).isPresent();
    }

    @Override
    public boolean received(RestoreOrder order) {
        Player player = Bukkit.getPlayer(order.playerId());
        return player != null && order.receipt().equals(
                player.getPersistentDataContainer().get(RECEIVED, PersistentDataType.STRING));
    }

    private static void fill(Inventory inventory, ItemStack[] items) {
        ItemStack[] contents = new ItemStack[inventory.getContents().length];
        System.arraycopy(items, 0, contents, 0, Math.min(items.length, contents.length));
        inventory.setContents(contents);
    }

    /** Health and food only ever go up: getting your things back must not hurt, let alone kill (a death has 0 health). */
    private static void heal(Player player, BackupSummary summary) {
        AttributeInstance maximum = player.getAttribute(Attribute.MAX_HEALTH);
        double most = maximum == null ? 20 : maximum.getValue();
        double health = Math.min(summary.vitals().health(), most);
        if (health > player.getHealth()) {
            player.setHealth(health);
        }
        if (summary.vitals().food() > player.getFoodLevel()) {
            player.setFoodLevel(Math.min(20, summary.vitals().food()));
        }
    }

    @Override
    public Given give(UUID playerId, ItemStack item) {
        if (state(playerId) != State.READY) {
            return Given.NOT_READY;
        }
        PlayerInventory inventory = Bukkit.getPlayer(playerId).getInventory();
        int room = 0;
        int stack = Math.max(1, Math.min(item.getMaxStackSize(), inventory.getMaxStackSize()));
        for (ItemStack there : inventory.getStorageContents()) {
            if (there == null || there.isEmpty()) {
                room += stack;
            } else if (there.isSimilar(item)) {
                room += Math.max(0, stack - there.getAmount());
            }
        }
        if (room < item.getAmount()) {
            return Given.NO_ROOM;
        }
        inventory.addItem(item.clone());
        return Given.DONE;
    }
}
