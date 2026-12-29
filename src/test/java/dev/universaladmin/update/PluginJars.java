package dev.universaladmin.update;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Plugin jars as small as they get. */
final class PluginJars {

    private PluginJars() {
    }

    /** @param description the plugin.yml, whose main class is {@code x.Main} */
    static byte[] jar(String description, int javaVersion) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream jar = new ZipOutputStream(bytes)) {
            jar.putNextEntry(new ZipEntry("x/Main.class"));
            jar.write(new byte[] {(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE, 0, 0, 0, (byte) (44 + javaVersion), 1, 2, 3});
            jar.putNextEntry(new ZipEntry("plugin.yml"));
            jar.write(description.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
