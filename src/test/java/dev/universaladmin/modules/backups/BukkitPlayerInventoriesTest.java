package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.inventory;
import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.PlayerStatus;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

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
    /** A field, because a Location only holds its world weakly. */
    private final World world = mock(World.class);
    private final PlayerInventory carried = mock(PlayerInventory.class);
    private final CraftingInventory grid = mock(CraftingInventory.class);

    @BeforeEach
    void setUp() {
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

    // --- Replacing --------------------------------------------------------------

    private PlayerInventories.Replaced replace(InventoryCapture expected, RestoreOrder waited) {
        BackupSummary summary = new BackupSummary(7, expected.playerId(), "Steve", BackupCause.DEATH, Instant.now(), expected.place(),
                expected.vitals(), new BackupSummary.Counts(3, 1, 0), null, null, 0, null, null, 0);
        BackupContents contents = new BackupContents(new BackupContents.Part(inventory(diamonds), Set.of()),
                new BackupContents.Part(new ItemStack[27], Set.of()));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(expected.playerId())).thenReturn(steve);
            return players.replace(expected, new BackupService.Loaded(summary, contents), RestoreScope.INVENTORY, waited);
        }
    }

    private InventoryCapture captured() {
        when(steve.isOnline()).thenReturn(true);
        when(steve.getItemOnCursor()).thenReturn(null);
        return players.capture(steve, BackupCause.RESTORE, "Admin").orElseThrow();
    }

    /** It used to close for every attempt - several times a second, for as long as the player was online. */
    @Test
    void anInventoryThatChangedKeepsItsWindowOpen() {
        InventoryCapture before = captured();
        when(carried.getContents()).thenReturn(inventory(sword, coal));

        assertEquals(PlayerInventories.Replaced.CHANGED, replace(before, null));

        verify(steve, never()).closeInventory();
        verify(carried, never()).setContents(any());
        verify(steve, never()).saveData();
    }

    @Test
    void whatComesBackFromAnAnvilIsNotOverwritten() {
        InventoryCapture before = captured();
        doAnswer(closing -> {
            when(carried.getContents()).thenReturn(inventory(sword, coal));
            return null;
        }).when(steve).closeInventory();

        assertEquals(PlayerInventories.Replaced.CHANGED, replace(before, null));

        verify(carried, never()).setContents(any());
    }

    /** The items and the note that they were given are written by the same save - after a crash both are there, or none. */
    @Test
    void aWaitingRestoreIsNotedInThePlayersOwnDataBeforeTheyAreSaved() {
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        when(steve.getPersistentDataContainer()).thenReturn(data);
        InventoryCapture before = captured();
        RestoreOrder order = new RestoreOrder(before.playerId(), "Steve", 7, RestoreScope.INVENTORY, null, "Admin", null,
                Instant.ofEpochMilli(1234), null);

        assertEquals(PlayerInventories.Replaced.DONE, replace(before, order));

        InOrder inOrder = inOrder(carried, data, steve);
        inOrder.verify(carried).setContents(any());
        inOrder.verify(data).set(any(), eq(PersistentDataType.STRING), eq("7@1234"));
        inOrder.verify(steve).saveData();
    }
}
