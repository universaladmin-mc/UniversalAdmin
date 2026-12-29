package dev.universaladmin.modules.backups;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/**
 * Item data in a form that can be compared. Minecraft keeps the entries of a
 * compound in no particular order: the same sword has its name before its
 * enchantments today and after them once it was loaded again. Here they are
 * sorted. Only for comparing - what is stored stays as the server wrote it.
 */
final class CanonicalNbt {

    private static final int END = 0;
    private static final int LIST = 9;
    private static final int COMPOUND = 10;
    /** Minecraft itself stops at 512. */
    private static final int DEEPEST = 600;

    private CanonicalNbt() {
    }

    /** The same for the same data in any order; {@code data} itself if it is no NBT. */
    static byte[] of(byte[] data) {
        ByteBuffer in = ByteBuffer.wrap(data);
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length);
        try {
            int type = in.get();
            out.write(type);
            copy(in, out, name(in));
            value(type, in, out, 0);
            return in.hasRemaining() ? data : out.toByteArray();
        } catch (IOException | BufferUnderflowException | IndexOutOfBoundsException | IllegalArgumentException | ArithmeticException e) {
            return data;
        }
    }

    private static void value(int type, ByteBuffer in, ByteArrayOutputStream out, int depth) throws IOException {
        if (depth > DEEPEST) {
            throw new IOException("nested too deeply");
        }
        switch (type) {
            case 1 -> copy(in, out, 1);
            case 2 -> copy(in, out, 2);
            case 3, 5 -> copy(in, out, 4);
            case 4, 6 -> copy(in, out, 8);
            case 7 -> copy(in, out, array(in, 1));
            case 8 -> copy(in, out, name(in));
            case 11 -> copy(in, out, array(in, 4));
            case 12 -> copy(in, out, array(in, 8));
            case LIST -> {
                int position = in.position();
                int of = in.get();
                int size = in.getInt();
                in.position(position);
                copy(in, out, 5);
                if (of == END && size > 0) {
                    throw new IOException("a list of nothing");
                }
                for (int i = 0; i < size; i++) {
                    value(of, in, out, depth + 1);
                }
            }
            case COMPOUND -> {
                Map<String, byte[]> entries = new TreeMap<>();
                for (int entry = in.get(); entry != END; entry = in.get()) {
                    int length = name(in);
                    if (length > in.remaining()) {
                        throw new BufferUnderflowException();
                    }
                    byte[] name = new byte[length];
                    in.get(name);
                    ByteArrayOutputStream value = new ByteArrayOutputStream();
                    value.write(entry);
                    value.write(name);
                    value(entry, in, value, depth + 1);
                    entries.put(new String(name, StandardCharsets.ISO_8859_1), value.toByteArray());
                }
                for (byte[] entry : entries.values()) {
                    out.write(entry);
                }
                out.write(END);
            }
            default -> throw new IOException("unknown type " + type);
        }
    }

    /** How many bytes the text at the current position takes, including its length. */
    private static int name(ByteBuffer in) {
        return 2 + Short.toUnsignedInt(in.getShort(in.position()));
    }

    /** How many bytes the array at the current position takes, including its length. */
    private static int array(ByteBuffer in, int each) {
        return Math.addExact(4, Math.multiplyExact(in.getInt(in.position()), each));
    }

    private static void copy(ByteBuffer in, ByteArrayOutputStream out, int length) {
        if (length < 0 || length > in.remaining()) {
            throw new BufferUnderflowException();
        }
        out.write(in.array(), in.position(), length);
        in.position(in.position() + length);
    }
}
