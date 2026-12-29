package dev.universaladmin.update;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * What a downloaded jar says about where it runs, read before it is staged:
 * the server replaces the old version with it before it finds out that the
 * new one does not start. Asks only what the server itself would refuse.
 */
final class PluginJar {

    /** Class files of Java 21 have the major version 65, those of Java 25 have 69. */
    private static final int CLASS_VERSION_OF_JAVA_0 = 44;
    /** Where a plugin says what it is, the first one counts. */
    private static final List<String> DESCRIPTIONS = List.of("paper-plugin.yml", "plugin.yml");
    /** More than any description needs. */
    private static final int LONGEST_DESCRIPTION = 1024 * 1024;

    /**
     * What a new version has to run on.
     *
     * @param minecraftVersion the server's, e.g. {@code 1.21.11}
     * @param javaVersion      its Java, e.g. {@code 21}
     * @param hasPlugin        whether a plugin of that name is installed
     */
    record Host(String minecraftVersion, int javaVersion, Predicate<String> hasPlugin) {
    }

    private PluginJar() {
    }

    /** @throws UpdateException if {@code jar} is not {@code version} of {@code target}, or does not start on {@code host} */
    static void check(byte[] jar, UpdateTarget target, String version, Host host) throws UpdateException {
        YamlConfiguration description = description(jar, target);
        // The server looks for the name inside the jar, not for that of the file.
        if (!target.name().equals(nameIn(description))) {
            throw wrongPlugin(target, null);
        }
        // Nobody confirmed any other. It could be older than what runs, and would be offered again after every restart.
        String inside = description.getString("version", "?");
        if (!SemanticVersion.isSame(inside, version)) {
            throw new UpdateException("the file of release " + version + " says it is version " + inside + " - not staged.",
                    UpdateProblem.Reason.WRONG_VERSION, inside);
        }
        String api = description.getString("api-version", "");
        if (SemanticVersion.parse(api).isPresent() && SemanticVersion.parse(host.minecraftVersion()).isPresent()
                && !SemanticVersion.isAtLeast(host.minecraftVersion(), api)) {
            throw new UpdateException("it needs Minecraft " + api + " or newer, this is " + host.minecraftVersion() + " - not staged.",
                    UpdateProblem.Reason.NEEDS_MINECRAFT, api);
        }
        int java = javaVersion(jar, description.getString("main", ""), target);
        if (java > host.javaVersion()) {
            throw new UpdateException("it needs Java " + java + ", this server runs on Java " + host.javaVersion() + " - not staged.",
                    UpdateProblem.Reason.NEEDS_JAVA, Integer.toString(java));
        }
        for (String needed : description.getStringList("depend")) {
            if (!host.hasPlugin().test(needed)) {
                throw new UpdateException("it needs the plugin " + needed + ", which is not installed - not staged.",
                        UpdateProblem.Reason.NEEDS_PLUGIN, needed);
            }
        }
    }

    /** The name of the plugin in {@code file}, empty if there is none in it. */
    static Optional<String> pluginIn(Path file) {
        try (ZipFile jar = new ZipFile(file.toFile())) {
            for (String name : DESCRIPTIONS) {
                ZipEntry entry = jar.getEntry(name);
                if (entry != null) {
                    try (InputStream content = jar.getInputStream(entry)) {
                        return Optional.of(nameIn(parse(content.readNBytes(LONGEST_DESCRIPTION))));
                    }
                }
            }
        } catch (IOException | InvalidConfigurationException e) {
            // Not a plugin.
        }
        return Optional.empty();
    }

    private static String nameIn(YamlConfiguration description) {
        return description.getString("name", "").replace(' ', '_');
    }

    private static YamlConfiguration parse(byte[] file) throws InvalidConfigurationException {
        YamlConfiguration description = new YamlConfiguration();
        description.loadFromString(new String(file, StandardCharsets.UTF_8));
        return description;
    }

    private static YamlConfiguration description(byte[] jar, UpdateTarget target) throws UpdateException {
        try {
            for (String name : DESCRIPTIONS) {
                byte[] file = file(jar, name, LONGEST_DESCRIPTION);
                if (file != null) {
                    return parse(file);
                }
            }
        } catch (IOException | InvalidConfigurationException e) {
            throw wrongPlugin(target, e);
        }
        throw wrongPlugin(target, null);
    }

    /** From the header of the main class: magic number, minor version, major version. */
    private static int javaVersion(byte[] jar, String mainClass, UpdateTarget target) throws UpdateException {
        try {
            byte[] header = file(jar, mainClass.replace('.', '/') + ".class", 8);
            if (header != null && header.length == 8) {
                return ((header[6] & 0xFF) << 8 | header[7] & 0xFF) - CLASS_VERSION_OF_JAVA_0;
            }
        } catch (IOException e) {
            throw wrongPlugin(target, e);
        }
        throw wrongPlugin(target, null);
    }

    /** The first {@code limit} bytes of a file in the jar, {@code null} if there is none of that name. */
    private static byte[] file(byte[] jar, String name, int limit) throws IOException {
        try (ZipInputStream files = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry entry = files.getNextEntry(); entry != null; entry = files.getNextEntry()) {
                if (entry.getName().equals(name)) {
                    return files.readNBytes(limit);
                }
            }
            return null;
        }
    }

    private static UpdateException wrongPlugin(UpdateTarget target, Exception cause) {
        UpdateException wrong = new UpdateException("The download is not a version of " + target.name() + " - not staged.",
                UpdateProblem.Reason.WRONG_PLUGIN, target.name());
        if (cause != null) {
            wrong.initCause(cause);
        }
        return wrong;
    }
}
