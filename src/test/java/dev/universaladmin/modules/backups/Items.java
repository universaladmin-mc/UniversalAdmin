package dev.universaladmin.modules.backups;

import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * Items without a server: an item is a name and an amount, and the same
 * name and amount is the same item. Written like Paper does it - every item
 * compressed on its own.
 */
final class Items implements ItemCodec {

    private static final Map<String, ItemStack> ITEMS = new ConcurrentHashMap<>();
    private static final Map<ItemStack, String> NAMES = new ConcurrentHashMap<>();

    /** Items this "server" cannot read, or not write. */
    final Set<String> unreadable = new HashSet<>();
    final Set<String> unwritable = new HashSet<>();
    /** Another Minecraft version could write plain bytes. */
    boolean compressed = true;

    static ItemStack item(String name, int amount) {
        return ITEMS.computeIfAbsent(name + "*" + amount, key -> {
            ItemStack item = mock(ItemStack.class);
            lenient().when(item.getAmount()).thenReturn(amount);
            lenient().when(item.isEmpty()).thenReturn(false);
            lenient().when(item.getType()).thenReturn(Material.STONE);
            lenient().when(item.clone()).thenReturn(item);
            NAMES.put(item, name);
            return item;
        });
    }

    static ItemStack[] inventory(ItemStack... items) {
        ItemStack[] inventory = new ItemStack[41];
        System.arraycopy(items, 0, inventory, 0, items.length);
        return inventory;
    }

    @Override
    public byte[] encode(ItemStack item) {
        String name = NAMES.get(item);
        if (unwritable.contains(name)) {
            throw new IllegalStateException("cannot write " + name);
        }
        byte[] plain = name.getBytes(StandardCharsets.UTF_8);
        if (!compressed) {
            return plain;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(plain);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    @Override
    public ItemStack decode(byte[] bytes, int amount) {
        String name;
        if (compressed) {
            try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                name = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        } else {
            name = new String(bytes, StandardCharsets.UTF_8);
        }
        if (unreadable.contains(name)) {
            throw new IllegalArgumentException("unknown item " + name);
        }
        return item(name, amount);
    }
}
