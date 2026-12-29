package dev.universaladmin.modules.backups;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class CanonicalNbtTest {

    @FunctionalInterface
    private interface Part {
        void write(DataOutputStream out) throws IOException;
    }

    /** A sword as Minecraft writes it: its components in the given order. */
    private static byte[] sword(Part... components) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(10);
        out.writeUTF("");
        text("id", "minecraft:diamond_sword").write(out);
        compound("components", components).write(out);
        out.writeByte(0);
        return bytes.toByteArray();
    }

    private static Part compound(String name, Part... entries) {
        return out -> {
            out.writeByte(10);
            out.writeUTF(name);
            for (Part entry : entries) {
                entry.write(out);
            }
            out.writeByte(0);
        };
    }

    private static Part text(String name, String value) {
        return out -> {
            out.writeByte(8);
            out.writeUTF(name);
            out.writeUTF(value);
        };
    }

    private static Part number(String name, int value) {
        return out -> {
            out.writeByte(3);
            out.writeUTF(name);
            out.writeInt(value);
        };
    }

    /** One of every other type, a list of compounds among them. */
    private static Part rest(int first, int second) {
        return out -> {
            out.writeByte(1); out.writeUTF("byte"); out.writeByte(1);
            out.writeByte(2); out.writeUTF("short"); out.writeShort(2);
            out.writeByte(4); out.writeUTF("long"); out.writeLong(4);
            out.writeByte(5); out.writeUTF("float"); out.writeFloat(5);
            out.writeByte(6); out.writeUTF("double"); out.writeDouble(6);
            out.writeByte(7); out.writeUTF("bytes"); out.writeInt(3); out.write(new byte[] {1, 2, 3});
            out.writeByte(11); out.writeUTF("ints"); out.writeInt(2); out.writeInt(first); out.writeInt(second);
            out.writeByte(12); out.writeUTF("longs"); out.writeInt(1); out.writeLong(9);
            out.writeByte(9); out.writeUTF("empty"); out.writeByte(0); out.writeInt(0);
            out.writeByte(9); out.writeUTF("list"); out.writeByte(10); out.writeInt(2);
            for (int slot : new int[] {first, second}) {
                number("slot", slot).write(out);
                out.writeByte(0);
            }
        };
    }

    @Test
    void theOrderOfACompoundDoesNotMatterAtAnyDepth() throws IOException {
        byte[] today = sword(text("name", "Excalibür"), compound("enchantments", number("sharpness", 5), number("unbreaking", 3)), rest(1, 2));
        byte[] loadedAgain = sword(rest(1, 2), compound("enchantments", number("unbreaking", 3), number("sharpness", 5)), text("name", "Excalibür"));

        assertFalse(Arrays.equals(today, loadedAgain));
        assertArrayEquals(CanonicalNbt.of(today), CanonicalNbt.of(loadedAgain));
    }

    @Test
    void everythingElseDoes() throws IOException {
        byte[] sword = CanonicalNbt.of(sword(number("damage", 17), rest(1, 2)));

        assertFalse(Arrays.equals(sword, CanonicalNbt.of(sword(number("damage", 18), rest(1, 2)))));
        assertFalse(Arrays.equals(sword, CanonicalNbt.of(sword(number("repairs", 17), rest(1, 2)))));
        assertFalse(Arrays.equals(sword, CanonicalNbt.of(sword(rest(1, 2)))));
        assertFalse(Arrays.equals(sword, CanonicalNbt.of(sword(number("damage", 17), rest(2, 1)))), "the order of a list");
    }

    @Test
    void whatIsNotNbtStaysAsItIs() throws IOException {
        byte[] sword = sword(number("damage", 17), rest(1, 2));
        for (int length = 0; length < sword.length; length++) {
            byte[] cut = Arrays.copyOf(sword, length);
            assertSame(cut, CanonicalNbt.of(cut));
        }
        byte[] longer = Arrays.copyOf(sword, sword.length + 1);
        assertSame(longer, CanonicalNbt.of(longer));
        byte[] hugeArray = {7, 0, 0, 0x7f, -1, -1, -1};
        assertSame(hugeArray, CanonicalNbt.of(hugeArray));
        byte[] negativeArray = {7, 0, 0, -1, -1, -1, -1};
        assertSame(negativeArray, CanonicalNbt.of(negativeArray));
        byte[] hugeListOfNothing = {9, 0, 0, 0, 0x7f, -1, -1, -1};
        assertSame(hugeListOfNothing, CanonicalNbt.of(hugeListOfNothing));
    }
}
