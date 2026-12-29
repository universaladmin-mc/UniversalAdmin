package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.inventory;
import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.PlayerStatus;
import java.util.Arrays;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BukkitPlayerInventoriesTest {

    // Made up front: an item is a mock, and those cannot be made in the middle of stubbing another one.
    private final ItemStack sword = item("sword", 1);
    private final ItemStack stone = item("stone", 64);
    private final ItemStack diamonds = item("diamonds", 3);
    private final ItemStack planks = item("planks", 2);
    private final ItemStack coal = item("coal", 1);

    private final ServiceRegistry services = new ServiceRegistry();
    private final BukkitPlayerInventories players = new BukkitPlayerInventories(services, mock(NetworkService.class));
    private final Player steve = mock(Player.class);
    private final PlayerInventory carried = mock(PlayerInventory.class);
    private final CraftingInventory grid = mock(CraftingInventory.class);

    @BeforeEach
    void setUp() {
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(steve.getUniqueId()).thenReturn(UUID.randomUUID());
        when(steve.getName()).thenReturn("Steve");
        when(steve.getLocation()).thenReturn(new Location(world, 1, 64, 1));
        when(steve.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(steve.getInventory()).thenReturn(carried);
        when(carried.getStorageContents()).thenReturn(new ItemStack[36]);
        when(carried.getContents()).thenReturn(inventory(sword));
        Inventory enderChest = mock(Inventory.class);
        when(enderChest.getContents()).thenReturn(new ItemStack[27]);
        when(steve.getEnderChest()).thenReturn(enderChest);
        InventoryView view = mock(InventoryView.class);
        when(view.getTopInventory()).thenReturn(grid);
        when(steve.getOpenInventory()).thenReturn(view);
        when(grid.getMatrix()).thenReturn(new ItemStack[4]);
    }

    private ItemStack[] stored() {
        return players.capture(steve, BackupCause.CLEAR, null).orElseThrow().inventory();
    }

    /** Clearing an inventory takes these as well, so the backup before it must have them. */
    @Test
    void whatIsOnTheCursorAndInTheCraftingGridIsStoredInFreeSlots() {
        when(steve.getItemOnCursor()).thenReturn(diamonds);
        when(grid.getMatrix()).thenReturn(new ItemStack[] {null, planks, null, coal});

        assertArrayEquals(inventory(sword, diamonds, planks, coal), stored());
    }

    /** Clearing an inventory leaves a crafting table alone, too. */
    @Test
    void aCraftingTableIsNotTheirInventory() {
        when(grid.getMatrix()).thenReturn(new ItemStack[] {planks, null, null, null, null, null, null, null, null});

        assertArrayEquals(inventory(sword), stored());
    }

    @Test
    void aFullInventoryIsStoredWithoutWhatHasNoSlot() {
        ItemStack[] full = new ItemStack[41];
        Arrays.fill(full, stone);
        when(carried.getContents()).thenReturn(full.clone());
        when(steve.getItemOnCursor()).thenReturn(diamonds);

        assertArrayEquals(full, stored());
    }

    @Test
    void theToolsOfStaffModeAreNeverStored() {
        PlayerStatus status = mock(PlayerStatus.class);
        when(status.ownInventory(steve)).thenReturn(false);
        services.register(PlayerStatus.class, status);

        assertTrue(players.capture(steve, BackupCause.QUIT, null).isEmpty());
    }
}
