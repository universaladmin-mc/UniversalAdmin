package dev.universaladmin.modules.players.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.gui.GuiView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

/**
 * No item may appear or disappear while staff edit a live inventory -
 * whoever changes a slot in the same tick, and also when the player edited
 * is the staff member themselves. The view shows target slots 0-3 in view
 * slots 10-13.
 */
class LiveInventorySessionTest {

    private static final List<LiveInventorySlot> SLOTS = List.of(new LiveInventorySlot(10, 0), new LiveInventorySlot(11, 1),
            new LiveInventorySlot(12, 2), new LiveInventorySlot(13, 3));

    private final Person target = new Person();
    private final Person staff = new Person();

    @Test
    void editsOnBothSidesReachTheOtherSide() {
        target.items[0] = item(Material.DIRT, 5);
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);

        view[11] = item(Material.STONE, 3);
        target.items[2] = item(Material.APPLE, 1);
        session.sync(target.player, staff.player);

        assertEquals(item(Material.STONE, 3), target.items[1]);
        assertEquals(item(Material.APPLE, 1), view[12]);
        assertTrue(session.changedAnything());
    }

    @Test
    void anItemTakenInTheTickThePlayerDroppedItIsNotDuplicated() {
        target.items[0] = item(Material.DIAMOND, 5);
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);

        view[10] = null;
        staff.cursor = item(Material.DIAMOND, 5);
        target.items[0] = null; // dropped - the five diamonds are on the ground now
        session.sync(target.player, staff.player);

        assertNull(staff.cursor);
        assertNull(target.items[0]);
        assertFalse(session.changedAnything());
    }

    @Test
    void anItemTakenByShiftClickIsCollectedFromTheInventoryAgain() {
        target.items[0] = item(Material.DIAMOND, 5);
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);

        view[10] = null;
        staff.items[7] = item(Material.DIAMOND, 12); // seven of their own, five from the editor
        target.items[0] = item(Material.DIAMOND, 4); // used one
        session.sync(target.player, staff.player);

        assertEquals(item(Material.DIAMOND, 7), staff.items[7]);
        assertEquals(item(Material.DIAMOND, 4), view[10]);
        assertEquals(item(Material.DIAMOND, 4), target.items[0]);
    }

    @Test
    void anItemPutIntoASlotThePlayerFilledComesBack() {
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);

        view[10] = item(Material.DIAMOND, 5);
        target.items[0] = item(Material.DIRT, 1); // picked up
        session.sync(target.player, staff.player);

        assertEquals(item(Material.DIRT, 1), view[10]);
        assertEquals(item(Material.DIAMOND, 5), staff.items[0]);
    }

    @Test
    void whatDoesNotFitIntoTheStaffMembersInventoryIsDroppedAtTheirFeet() {
        for (int slot = 0; slot < staff.items.length; slot++) {
            staff.items[slot] = item(Material.STONE, 64);
        }
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);

        view[10] = item(Material.DIAMOND, 5);
        target.items[0] = item(Material.DIRT, 1);
        session.sync(target.player, staff.player);

        assertEquals(List.of(item(Material.DIAMOND, 5)), staff.dropped);
    }

    @Test
    void anItemMovedInsideTheEditorWhileThePlayerUsesItExistsOnce() {
        target.items[0] = item(Material.BREAD, 5);
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);

        view[10] = null;
        view[12] = item(Material.BREAD, 5);
        target.items[0] = item(Material.BREAD, 4); // ate one
        session.sync(target.player, staff.player);

        assertEquals(4, target.count(Material.BREAD));
        assertEquals(0, staff.count(Material.BREAD));
        assertEquals(item(Material.BREAD, 4), view[10]);
        assertNull(view[12]);
    }

    @Test
    void twoEditorsTakingTheSameItemGetItOnce() {
        target.items[0] = item(Material.DIAMOND, 5);
        Person otherStaff = new Person();
        ItemStack[] view = new ItemStack[54];
        ItemStack[] otherView = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);
        LiveInventorySession other = open(otherStaff, otherView, true);

        view[10] = null;
        staff.cursor = item(Material.DIAMOND, 5);
        otherView[10] = null;
        otherStaff.cursor = item(Material.DIAMOND, 5);
        session.sync(target.player, staff.player);
        other.sync(target.player, otherStaff.player);

        assertEquals(item(Material.DIAMOND, 5), staff.cursor);
        assertNull(otherStaff.cursor);
        assertNull(target.items[0]);
    }

    @Test
    void twoEditorsFillingTheSameSlotLoseNothing() {
        Person otherStaff = new Person();
        ItemStack[] view = new ItemStack[54];
        ItemStack[] otherView = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);
        LiveInventorySession other = open(otherStaff, otherView, true);

        view[10] = item(Material.DIRT, 1);
        otherView[10] = item(Material.DIRT, 1);
        session.sync(target.player, staff.player);
        other.sync(target.player, otherStaff.player);

        assertEquals(item(Material.DIRT, 1), target.items[0]);
        assertEquals(item(Material.DIRT, 1), otherStaff.items[0]);
    }

    @Test
    void shiftClickingAStackIntoItsOwnMirrorKeepsTheStack() {
        // Staff editing themselves: the stack leaves the real slot and is
        // merged into the same slot's picture in the editor.
        target.items[0] = item(Material.DIRT, 10);
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(target, view, true);

        target.items[0] = null;
        view[10] = item(Material.DIRT, 20);
        session.sync(target.player, target.player);
        session.sync(target.player, target.player);

        assertEquals(10, target.count(Material.DIRT));
        assertEquals(target.items[0], view[10]);
    }

    @Test
    void doubleClickingInTheOwnInventoryDoesNotCollectAStackTwice() {
        target.items[0] = item(Material.DIRT, 5);
        target.cursor = item(Material.DIRT, 10);
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(target, view, true);

        target.items[0] = null;
        view[10] = null;
        target.cursor = item(Material.DIRT, 20); // 10 + the real five + their picture
        session.sync(target.player, target.player);

        assertEquals(item(Material.DIRT, 15), target.cursor);
        assertEquals(0, target.count(Material.DIRT));
    }

    @Test
    void nothingGoesIntoTheInventoryOfAPlayerOnTheDeathScreen() {
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(staff, view, true);
        when(target.player.isDead()).thenReturn(true);

        view[10] = item(Material.DIAMOND, 5);
        session.sync(target.player, staff.player);

        assertNull(target.items[0]);
        assertNull(view[10]);
        assertEquals(item(Material.DIAMOND, 5), staff.items[0]);
    }

    @Test
    void aViewOnlyEditorNeverTouchesEitherInventory() {
        target.items[0] = item(Material.DIAMOND, 5);
        ItemStack[] view = new ItemStack[54];
        LiveInventorySession session = open(staff, view, false);

        view[10] = item(Material.DIRT, 1);
        session.sync(target.player, staff.player);

        assertEquals(item(Material.DIAMOND, 5), target.items[0]);
        assertEquals(item(Material.DIAMOND, 5), view[10]);
        assertEquals(0, staff.count(Material.DIRT));
    }

    private LiveInventorySession open(Person viewer, ItemStack[] viewItems, boolean editable) {
        GuiView view = mock(GuiView.class);
        Inventory inventory = inventory(Inventory.class, viewItems);
        when(view.getInventory()).thenReturn(inventory);
        return new LiveInventorySession(view, viewer.id, target.player, LiveInventoryKind.INVENTORY, editable, SLOTS);
    }

    private static ItemStack item(Material material, int amount) {
        return new FakeItem(material, amount);
    }

    /** An inventory over {@code items} - only what the editor uses. */
    static <T extends Inventory> T inventory(Class<T> type, ItemStack[] items) {
        T inventory = mock(type);
        when(inventory.getSize()).thenReturn(items.length);
        when(inventory.getItem(anyInt())).thenAnswer(call -> items[call.<Integer>getArgument(0)]);
        org.mockito.Mockito.doAnswer(call -> {
            items[call.<Integer>getArgument(0)] = call.getArgument(1);
            return null;
        }).when(inventory).setItem(anyInt(), any());
        when(inventory.addItem(any(ItemStack[].class))).thenAnswer(call -> {
            HashMap<Integer, ItemStack> left = new HashMap<>();
            for (int index = 0; index < call.getArguments().length; index++) {
                ItemStack added = call.getArgument(index);
                int slot = 0;
                while (slot < items.length && items[slot] != null) {
                    slot++;
                }
                if (slot < items.length) {
                    items[slot] = added.clone();
                } else {
                    left.put(index, added);
                }
            }
            return left;
        });
        return inventory;
    }

    private static final class Person {

        private final UUID id = UUID.randomUUID();
        private final ItemStack[] items = new ItemStack[9];
        private final List<ItemStack> dropped = new ArrayList<>();
        private final Player player = mock(Player.class);
        private ItemStack cursor;

        Person() {
            PlayerInventory inventory = inventory(PlayerInventory.class, items);
            World world = mock(World.class);
            when(world.dropItem(any(), any(ItemStack.class))).thenAnswer(call -> {
                dropped.add(call.getArgument(1));
                return null;
            });
            when(player.getUniqueId()).thenReturn(id);
            when(player.getName()).thenReturn("Steve");
            when(player.getWorld()).thenReturn(world);
            when(player.getInventory()).thenReturn(inventory);
            when(player.getItemOnCursor()).thenAnswer(call -> cursor);
            org.mockito.Mockito.doAnswer(call -> cursor = call.getArgument(0)).when(player).setItemOnCursor(any());
        }

        int count(Material material) {
            int count = 0;
            for (ItemStack item : items) {
                if (item != null && item.getType() == material) {
                    count += item.getAmount();
                }
            }
            return count;
        }
    }
}
