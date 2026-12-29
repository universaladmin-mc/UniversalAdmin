package dev.universaladmin.config;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * The server's {@code config.yml}: reading, upgrading and writing it.
 *
 * <p>Used instead of {@code JavaPlugin}'s own config methods because those
 * hide the two failures that cost a server owner their settings: a YAML
 * mistake reads as an <i>empty</i> file (which the upgrade below would then
 * fill with defaults and write back, database password and all), and a file
 * that cannot be written is only logged. Here a broken file is never
 * written, a reload keeps the values that are in use, and a failed write
 * reaches the caller.
 */
public final class ConfigFile {

    private static final Pattern POSITION = Pattern.compile("line (\\d+), column (\\d+)");

    private final Path file;
    /** The last config.yml that could be read, see {@link #load()}. */
    private final Path lastGood;
    private final Supplier<YamlConfiguration> bundled;
    private final ConfigMigrationRunner migrations;
    private final Logger logger;

    private volatile FileConfiguration config = new YamlConfiguration();
    /** Why the file on disk cannot be used, {@code null} while it can. Nothing is written as long as this is set. */
    private volatile String broken;
    /** The file as last read or written - anything else on disk is an edit that has not been read yet. */
    private byte[] known;

    /**
     * @param bundled the config.yml inside the jar, comments included - what {@link ConfigCompletion} adds from
     */
    public ConfigFile(Path file, Supplier<YamlConfiguration> bundled, ConfigMigrationRunner migrations, Logger logger) {
        this.file = file;
        this.lastGood = file.resolveSibling("config-last-good.yml");
        this.bundled = bundled;
        this.migrations = migrations;
        this.logger = logger;
    }

    /** What is in use - the file as last read, plus in-game changes. */
    public FileConfiguration config() {
        return config;
    }

    /**
     * {@link #config()} to change a value in and {@link #save()} afterwards.
     * If the server owner edited the file since it was last read, it is read
     * again first - otherwise saving would undo that edit.
     *
     * @throws ConfigFileException if the edited file cannot be read
     */
    public synchronized FileConfiguration editable() {
        try {
            if (Files.exists(file) && !Arrays.equals(known, Files.readAllBytes(file))) {
                reload();
            }
        } catch (IOException e) {
            throw unreadable(e);
        }
        return config;
    }

    /** Why the file on disk cannot be used, as one English sentence - empty while it can. */
    public Optional<String> problem() {
        return Optional.ofNullable(broken);
    }

    /**
     * Whether the server owner edited the file since it was last read or
     * written, so that something in it is not in use yet. Reads the file.
     */
    public synchronized boolean hasUnreadEdit() throws IOException {
        return known != null && Files.exists(file) && !Arrays.equals(known, Files.readAllBytes(file));
    }

    /**
     * Reads the file at startup. Never throws: with a file that cannot be
     * read the settings of the last start apply until it is fixed, and the
     * file is left alone. Not the defaults - those would mean another
     * database on a server that uses MySQL, one without its bans.
     */
    public synchronized void load() {
        try {
            reload();
        } catch (ConfigFileException e) {
            FileConfiguration previous = previous();
            config = previous != null ? previous : defaults();
            logger.severe(e.getMessage() + (previous != null
                    ? " UniversalAdmin runs with the settings it last started with (" + lastGood.getFileName() + ") until "
                    : " UniversalAdmin runs with its DEFAULT settings (including the database!) until ")
                    + "this is fixed; the file was not changed. Fix it and restart the server.");
        }
    }

    /** The defaults for a server that is no new one: it has a file, just not a readable one. */
    private FileConfiguration defaults() {
        YamlConfiguration defaults = new YamlConfiguration();
        ConfigCompletion.complete(defaults, bundled.get());
        return defaults;
    }

    /** The settings from {@link #lastGood}, or {@code null} if there are none. */
    private FileConfiguration previous() {
        if (Files.notExists(lastGood)) {
            return null;
        }
        try {
            YamlConfiguration read = new YamlConfiguration();
            read.loadFromString(decode(Files.readAllBytes(lastGood)));
            migrations.run(read);
            ConfigCompletion.complete(read, bundled.get());
            return read;
        } catch (IOException | InvalidConfigurationException e) {
            logger.log(Level.WARNING, lastGood.getFileName() + " could not be read either.", e);
            return null;
        }
    }

    /** Keeps a copy of the file that could just be read or written - with its access rights, it may hold a password. */
    private void rememberAsGood() {
        try {
            if (Files.exists(lastGood)) {
                lastGood.toFile().setWritable(true); // Windows does not replace the copy of a read-only file
            }
            Files.copy(file, lastGood, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (IOException e) {
            logger.log(Level.FINE, "Could not write " + lastGood.getFileName(), e);
        }
    }

    /**
     * Reads the file again, upgrades it if it is from an older version and
     * adds the options it lacks.
     *
     * @throws ConfigFileException if it cannot be read - what was in use stays in use
     */
    public synchronized void reload() {
        boolean missing = Files.notExists(file);
        FileConfiguration read;
        try {
            read = read();
        } catch (ConfigFileException e) {
            broken = e.getMessage();
            throw e;
        }
        broken = null;
        boolean changed = migrations.run(read);
        // Options added in this version are written into an existing file with
        // their explanation, so they can be found next to the others.
        List<String> added = ConfigCompletion.complete(read, bundled.get());
        config = read;
        if (!added.isEmpty()) {
            logger.info(() -> "Added " + added.size() + " new option(s) to config.yml: " + String.join(", ", added));
            ConfigCompletion.notices(read, added).forEach(logger::info);
        }
        if (changed || missing || !added.isEmpty()) {
            try {
                save();
            } catch (ConfigFileException e) {
                // Not worth failing for: the upgrade is applied in memory and tried again next time.
                logger.warning(e.getMessage() + " The upgraded config.yml only applies in memory.");
            }
        } else {
            rememberAsGood();
        }
    }

    /**
     * Writes {@link #config()} to disk.
     *
     * @throws ConfigFileException if that fails, or if the file on disk has a mistake that writing would wipe out
     */
    public synchronized void save() {
        if (broken != null) {
            throw new ConfigFileException(broken + " Fix it and run /admin reload first.");
        }
        if (Files.exists(file) && !Files.isWritable(file)) {
            throw new ConfigFileException(file.getFileName() + " is read-only.");
        }
        byte[] content = config.saveToString().getBytes(StandardCharsets.UTF_8);
        Path copy = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            // Written next to it first: on a full disk this fails before config.yml
            // is touched. Then in place, which keeps its permissions and links.
            if (Files.exists(file)) {
                Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
            Files.write(copy, content);
            Files.write(file, content);
            known = content;
        } catch (IOException e) {
            throw new ConfigFileException(file.getFileName() + " could not be written (" + describe(e) + ").", e);
        } finally {
            try {
                Files.deleteIfExists(copy);
            } catch (IOException e) {
                logger.log(Level.FINE, "Could not delete " + copy.getFileName(), e);
            }
        }
        rememberAsGood();
    }

    private FileConfiguration read() {
        if (Files.notExists(file)) {
            return bundled.get();
        }
        YamlConfiguration read = new YamlConfiguration();
        try {
            byte[] content = Files.readAllBytes(file);
            String text = decode(content);
            if (text.isBlank() && Files.exists(lastGood)) {
                // Cut off by a crash or a full disk - filling it with defaults would lose every setting.
                throw new ConfigFileException(file.getFileName() + " is empty. To start over with the defaults, delete it.");
            }
            read.loadFromString(text);
            known = content;
        } catch (InvalidConfigurationException e) {
            throw new ConfigFileException(file.getFileName() + " has a mistake" + position(e) + " and could not be read.", e);
        } catch (IOException e) {
            throw unreadable(e);
        }
        return read;
    }

    private ConfigFileException unreadable(IOException e) {
        return new ConfigFileException(file.getFileName() + " could not be read (" + describe(e) + ").", e);
    }

    private String decode(byte[] content) {
        Charset charset = charsetOf(content);
        if (charset != StandardCharsets.UTF_8) {
            logger.warning(file.getFileName() + " is not saved as UTF-8 - read as Windows-1252 instead.");
        }
        return new String(content, charset);
    }

    /** UTF-8, or - for a file saved by an old Windows editor - its code page, so umlauts survive the next save. */
    public static Charset charsetOf(byte[] content) {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content));
            return StandardCharsets.UTF_8;
        } catch (CharacterCodingException e) {
            return Charset.forName("windows-1252");
        }
    }

    /** Where the YAML parser gave up. Its message names the start of the block first and the mistake last. */
    private static String position(InvalidConfigurationException e) {
        Matcher matcher = POSITION.matcher(String.valueOf(e.getMessage()));
        String position = "";
        while (matcher.find()) {
            position = " in line " + matcher.group(1) + ", column " + matcher.group(2);
        }
        return position;
    }

    private static String describe(IOException e) {
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }
}
