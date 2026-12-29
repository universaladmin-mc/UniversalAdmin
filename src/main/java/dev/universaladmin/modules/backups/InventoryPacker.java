package dev.universaladmin.modules.backups;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.bukkit.inventory.ItemStack;

/**
 * Packs the slots of an inventory into one compressed block and back, item
 * by item: an item that cannot be written or read only costs its own slot.
 *
 * <p>Paper compresses every item on its own, which hardly helps with small
 * ones. They are unpacked again here and compressed together, so an
 * inventory full of similar items takes a fraction of the space. Bytes that
 * are not compressed that way (another Minecraft version may do it
 * differently) are kept as they are.
 *
 * <p>Runs off the main thread, on copies of the items.
 */
public final class InventoryPacker {

    private static final int VERSION = 1;
    private static final int AS_GIVEN = 0;
    private static final int UNPACKED = 1;
    /** The amount written for an item that exists but could not be saved. */
    private static final int LOST = -1;

    private final ItemCodec codec;
    private final Logger logger;

    public InventoryPacker(ItemCodec codec, Logger logger) {
        this.codec = codec;
        this.logger = logger;
    }

    /**
     * @param fingerprint the same for the same items in the same slots at the same level - see
     *                    {@link BackupRules}. Progress towards the next level, health and food do not count.
     */
    public record Packed(StoredInventory stored, BackupSummary.Counts counts, String fingerprint) {
    }

    public Packed pack(InventoryCapture capture) {
        byte[] inventory = write(capture.inventory(), capture.playerName());
        byte[] enderChest = write(capture.enderChest(), capture.playerName());
        MessageDigest digest = sha256();
        digest.update(inventory);
        digest.update(enderChest);
        digest.update(Integer.toString(capture.vitals().level()).getBytes(StandardCharsets.UTF_8));
        int items = 0;
        int slots = 0;
        for (ItemStack item : capture.inventory()) {
            if (used(item)) {
                items += item.getAmount();
                slots++;
            }
        }
        int enderSlots = 0;
        for (ItemStack item : capture.enderChest()) {
            enderSlots += used(item) ? 1 : 0;
        }
        return new Packed(
                new StoredInventory(compress(inventory, Deflater.DEFAULT_COMPRESSION), compress(enderChest, Deflater.DEFAULT_COMPRESSION)),
                new BackupSummary.Counts(items, slots, enderSlots), HexFormat.of().formatHex(digest.digest()));
    }

    /** Never throws: what cannot be read is {@code null} (a whole part) or listed as unreadable (an item). */
    public BackupContents unpack(StoredInventory stored, long backupId) {
        return new BackupContents(read(stored.inventory(), backupId), read(stored.enderChest(), backupId));
    }

    private byte[] write(ItemStack[] items, String owner) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1024);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(VERSION);
            out.writeInt(items.length);
            for (ItemStack item : items) {
                writeItem(out, item, owner);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e); // memory only - cannot happen
        }
        return bytes.toByteArray();
    }

    private void writeItem(DataOutputStream out, ItemStack item, String owner) throws IOException {
        if (!used(item)) {
            out.writeInt(0);
            return;
        }
        byte[] encoded;
        try {
            encoded = codec.encode(item);
        } catch (RuntimeException | LinkageError e) {
            logger.log(Level.WARNING, "Inventory backup of " + owner + ": an item (" + item.getType()
                    + ") cannot be saved and is missing in it. Everything else is.", e);
            out.writeInt(LOST);
            return;
        }
        out.writeInt(item.getAmount());
        byte[] unpacked = decompress(encoded);
        out.writeByte(unpacked == null ? AS_GIVEN : UNPACKED);
        byte[] data = unpacked == null ? encoded : unpacked;
        out.writeInt(data.length);
        out.write(data);
    }

    private BackupContents.Part read(byte[] stored, long backupId) {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(stored)))) {
            int version = in.readUnsignedByte();
            if (version != VERSION) {
                throw new IOException("written by a newer version of UniversalAdmin (format " + version + ")");
            }
            ItemStack[] items = new ItemStack[in.readInt()];
            Set<Integer> unreadable = new HashSet<>();
            for (int slot = 0; slot < items.length; slot++) {
                int amount = in.readInt();
                if (amount == LOST) {
                    unreadable.add(slot);
                } else if (amount > 0) {
                    boolean unpacked = in.readUnsignedByte() == UNPACKED;
                    byte[] data = in.readNBytes(in.readInt());
                    try {
                        items[slot] = codec.decode(unpacked ? compress(data, Deflater.BEST_SPEED) : data, amount);
                    } catch (RuntimeException | LinkageError e) {
                        unreadable.add(slot);
                        logger.log(Level.WARNING, "Inventory backup #" + backupId + ": the item in slot " + slot
                                + " cannot be read on this server: " + e.getMessage());
                    }
                }
            }
            return new BackupContents.Part(items, Set.copyOf(unreadable));
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "Inventory backup #" + backupId + " cannot be read: " + e.getMessage());
            return null;
        }
    }

    private static boolean used(ItemStack item) {
        return item != null && !item.isEmpty();
    }

    private static byte[] compress(byte[] data, int level) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(Math.max(64, data.length / 2));
        try (GZIPOutputStream out = new GZIPOutputStream(bytes) {
            {
                def.setLevel(level);
            }
        }) {
            out.write(data);
        } catch (IOException e) {
            throw new UncheckedIOException(e); // memory only - cannot happen
        }
        return bytes.toByteArray();
    }

    /** {@code data} without its gzip compression, or {@code null} if it has none. */
    private static byte[] decompress(byte[] data) {
        if (data.length < 2 || (data[0] & 0xff) != 0x1f || (data[1] & 0xff) != 0x8b) {
            return null;
        }
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(data))) {
            return in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has it
        }
    }
}
