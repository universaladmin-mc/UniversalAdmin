package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InventoryPackerTest {

    private final Items codec = new Items();
    private final Logger logger = Logger.getLogger("InventoryPackerTest");
    private final InventoryPacker packer = new InventoryPacker(codec, logger);

    @BeforeEach
    void quiet() {
        logger.setLevel(Level.OFF); // the warnings are part of what is tested here
    }

    private static InventoryCapture capture(int level, ItemStack[] inventory, ItemStack[] enderChest) {
        return Captures.of(BackupCause.QUIT, level, inventory, enderChest);
    }

    @Test
    void everyItemComesBackInItsSlotWithItsAmount() {
        ItemStack[] inventory = new ItemStack[41];
        inventory[0] = item("sword", 1);
        inventory[35] = item("stone", 64);
        inventory[39] = item("helmet", 1);
        inventory[40] = item("too-many", 127); // more than Minecraft would write
        ItemStack[] enderChest = new ItemStack[27];
        enderChest[26] = item("pearl", 16);

        InventoryPacker.Packed packed = packer.pack(capture(0, inventory, enderChest));
        BackupContents contents = packer.unpack(packed.stored(), 1);

        assertArrayEquals(inventory, contents.inventory().items());
        assertArrayEquals(enderChest, contents.enderChest().items());
        assertEquals(new BackupSummary.Counts(1 + 64 + 1 + 127, 4, 1), packed.counts());
    }

    @Test
    void itemsAPaperVersionDoesNotCompressWorkTheSameWay() {
        codec.compressed = false;
        ItemStack[] inventory = Items.inventory(item("sword", 1), item("stone", 64));

        assertArrayEquals(inventory, packer.unpack(packer.pack(capture(0, inventory, new ItemStack[27])).stored(), 1).inventory().items());
    }

    @Test
    void anItemThatCannotBeReadOnlyCostsItsOwnSlot() {
        StoredInventory stored = packer.pack(capture(0, Items.inventory(item("sword", 1), item("future", 3), item("stone", 64)), new ItemStack[27])).stored();
        codec.unreadable.add("future");

        BackupContents contents = packer.unpack(stored, 1);

        assertEquals(item("sword", 1), contents.inventory().item(0));
        assertNull(contents.inventory().item(1));
        assertEquals(item("stone", 64), contents.inventory().item(2));
        assertEquals(Set.of(1), contents.inventory().unreadable());
        assertTrue(contents.readable(RestoreScope.EVERYTHING));
        assertEquals(1, contents.unreadable(RestoreScope.INVENTORY));
        assertEquals(0, contents.unreadable(RestoreScope.ENDER_CHEST));
    }

    @Test
    void anItemThatCannotBeSavedIsKnownToBeMissing() {
        codec.unwritable.add("broken");

        BackupContents contents = packer.unpack(
                packer.pack(capture(0, Items.inventory(item("broken", 1), item("stone", 64)), new ItemStack[27])).stored(), 1);

        assertEquals(Set.of(0), contents.inventory().unreadable());
        assertEquals(item("stone", 64), contents.inventory().item(1));
    }

    @Test
    void aBackupOnlyFromAnotherVersionIsNotRestoredAsAnEmptyInventory() {
        StoredInventory stored = packer.pack(capture(0, Items.inventory(item("future", 3)), new ItemStack[27])).stored();
        codec.unreadable.add("future");

        BackupContents contents = packer.unpack(stored, 1);

        assertFalse(contents.readable(RestoreScope.EVERYTHING));
        assertFalse(contents.readable(RestoreScope.INVENTORY));
        assertTrue(contents.readable(RestoreScope.ENDER_CHEST));
        assertTrue(contents.readable(RestoreScope.EXPERIENCE));
    }

    @Test
    void damagedBytesCostThatPartOnly() {
        StoredInventory good = packer.pack(capture(0, Items.inventory(item("sword", 1)), new ItemStack[27])).stored();
        byte[] cut = Arrays.copyOf(good.inventory(), good.inventory().length / 2);

        for (byte[] damaged : new byte[][] {new byte[0], "nonsense".getBytes(StandardCharsets.UTF_8), cut}) {
            BackupContents contents = packer.unpack(new StoredInventory(damaged, good.enderChest()), 1);
            assertNull(contents.inventory());
            assertFalse(contents.readable(RestoreScope.EVERYTHING));
            assertTrue(contents.readable(RestoreScope.ENDER_CHEST));
        }
    }

    @Test
    void theFingerprintIsAboutItemsSlotsAndLevelOnly() {
        ItemStack[] none = new ItemStack[27];
        String first = packer.pack(capture(5, Items.inventory(item("sword", 1), null), none)).fingerprint();

        assertEquals(first, packer.pack(Captures.of(BackupCause.DEATH, 5, Items.inventory(item("sword", 1)), none)).fingerprint());
        assertNotEquals(first, packer.pack(capture(6, Items.inventory(item("sword", 1)), none)).fingerprint());
        assertNotEquals(first, packer.pack(capture(5, Items.inventory(null, item("sword", 1)), none)).fingerprint());
        assertNotEquals(first, packer.pack(capture(5, Items.inventory(item("sword", 2)), none)).fingerprint());
        ItemStack[] pearls = new ItemStack[27];
        pearls[0] = item("pearl", 1);
        assertNotEquals(first, packer.pack(capture(5, Items.inventory(item("sword", 1)), pearls)).fingerprint());
    }
}
