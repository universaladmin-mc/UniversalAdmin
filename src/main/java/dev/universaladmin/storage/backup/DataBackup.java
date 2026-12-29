package dev.universaladmin.storage.backup;

import dev.universaladmin.config.ConfigFile;
import dev.universaladmin.storage.DatabaseType;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemLoopException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.sqlite.SQLiteDataSource;

/**
 * Copies UniversalAdmin's data folder - settings, texts and the SQLite
 * database - into {@code backups/<date>_before-<version>/} before the first
 * start of another version changes any of it. See
 * docs/architecture/decisions/0034-backup-before-an-update.md.
 *
 * <p>A copy is written under a temporary name and renamed when it is
 * complete, so whatever has a real name can be used. Blocking IO.
 */
public final class DataBackup {

    private static final String FOLDER = "backups";
    private static final String VERSION_FILE = "version.txt";
    private static final String UNFINISHED = ".unfinished";
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT);
    private static final Pattern BEFORE_UPDATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}_\\d{2}-\\d{2}-\\d{2}_before-.+");
    private static final int DEFAULT_KEEP = 5;
    /** Left free on the disk - a full one stops the whole server. */
    private static final long RESERVE_BYTES = 200L * 1024 * 1024;

    private final Path dataFolder;
    private final Path backups;
    private final Clock clock;
    private final Logger logger;

    public DataBackup(Path dataFolder, Clock clock, Logger logger) {
        this.dataFolder = dataFolder;
        this.backups = dataFolder.resolve(FOLDER);
        this.clock = clock;
        this.logger = logger;
    }

    /**
     * To be called at the start before anything touches the data folder. Does
     * nothing if {@code version} ran here last time, or if there is nothing
     * to copy yet. Never stops the start: what goes wrong is logged, and the
     * next start tries again.
     */
    public void beforeUpdate(String version) {
        try {
            Path config = dataFolder.resolve("config.yml");
            if (Files.exists(config) && !version.equals(lastVersion())) {
                YamlConfiguration settings = read(config);
                int keep = settings.getInt("update.backups", DEFAULT_KEEP);
                if (keep > 0) {
                    logger.info("First start of UniversalAdmin " + version + " - copying the settings and the database"
                            + size(settings) + " first.");
                    Path copy = create(settings, "before-" + version);
                    logger.info(() -> "Copied to " + FOLDER + "/" + copy.getFileName() + (usesSqlite(settings) ? "."
                            : " - without the database: it is on a MySQL/MariaDB server, which needs its own backup."));
                    deleteOldest(keep);
                }
            }
            Files.createDirectories(backups);
            Files.writeString(backups.resolve(VERSION_FILE), version, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            logger.log(Level.WARNING, "Could not copy UniversalAdmin's data before the update - it starts without a copy: " + e.getMessage());
        }
    }

    /** " (606 MB)" - whoever waits for a large database should know why. */
    private String size(YamlConfiguration settings) throws IOException {
        Path database = database(settings);
        long megabytes = usesSqlite(settings) && Files.isRegularFile(database) ? Files.size(database) / (1024 * 1024) : 0;
        return megabytes > 0 ? " (" + megabytes + " MB)" : "";
    }

    private Path database(YamlConfiguration settings) {
        return dataFolder.resolve(settings.getString("database.file", "data.db")).normalize();
    }

    private static boolean usesSqlite(YamlConfiguration settings) {
        return !DatabaseType.MYSQL.name().equalsIgnoreCase(settings.getString("database.type"));
    }

    private Path create(YamlConfiguration settings, String why) throws IOException {
        boolean sqlite = usesSqlite(settings);
        Path database = database(settings);
        deleteUnfinished();
        boolean withDatabase = sqlite && Files.isRegularFile(database);
        if (withDatabase) {
            long needed = Files.size(database);
            Files.createDirectories(backups);
            if (Files.getFileStore(backups).getUsableSpace() < needed + RESERVE_BYTES) {
                throw new IOException("not enough free space on the disk (the database has " + needed / (1024 * 1024) + " MB)");
            }
        }
        Path folder = backups.resolve(TIMESTAMP.format(LocalDateTime.now(clock)) + "_" + why);
        if (Files.exists(folder)) {
            throw new IOException(folder.getFileName() + " exists already");
        }
        Path unfinished = backups.resolve(folder.getFileName() + UNFINISHED);
        try {
            Files.createDirectories(unfinished);
            copyFiles(sqlite ? database : null, unfinished);
            if (withDatabase) {
                copyDatabase(database, unfinished.resolve(database.getFileName()));
            }
            Files.move(unfinished, folder);
        } catch (IOException | RuntimeException e) {
            try {
                delete(unfinished);
            } catch (IOException leftover) {
                e.addSuppressed(leftover);
            }
            throw e;
        }
        return folder;
    }

    /**
     * Every file except earlier copies and the database, which cannot be
     * copied as a file while it is in use. A link - some hosts keep the
     * settings elsewhere - is copied as what it leads to.
     */
    private void copyFiles(Path database, Path to) throws IOException {
        Files.walkFileTree(dataFolder, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) throws IOException {
                if (directory.equals(backups)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(to.resolve(dataFolder.relativize(directory)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                // data.db, data.db-wal, data.db-shm
                boolean ofDatabase = database != null && file.normalize().toString().startsWith(database.toString());
                if (!ofDatabase && attributes.isRegularFile()) {
                    Files.copy(file, to.resolve(dataFolder.relativize(file)));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) throws IOException {
                if (e instanceof FileSystemLoopException) {
                    return FileVisitResult.CONTINUE; // a link to a folder it is in - copied already
                }
                throw e;
            }
        });
    }

    /** SQLite's own way to copy a database in use: one consistent state, including what is still in the {@code -wal} file. */
    private static void copyDatabase(Path database, Path to) throws IOException {
        SQLiteDataSource source = new SQLiteDataSource();
        source.setUrl("jdbc:sqlite:" + database.toAbsolutePath() + "?busy_timeout=5000");
        try (Connection connection = source.getConnection();
                PreparedStatement copy = connection.prepareStatement("VACUUM INTO ?")) {
            copy.setString(1, to.toAbsolutePath().toString());
            copy.execute();
        } catch (SQLException e) {
            throw new IOException("the database could not be copied: " + e.getMessage(), e);
        }
    }

    private void deleteOldest(int keep) throws IOException {
        List<Path> copies = copies(false);
        deleteAll(copies.subList(Math.min(keep, copies.size()), copies.size()));
    }

    /** What a start that was cut off left behind - it would never be used and never go away. */
    private void deleteUnfinished() throws IOException {
        if (Files.exists(backups)) {
            deleteAll(copies(true));
        }
    }

    /** One that cannot be deleted is only logged - no reason to go without a new copy. */
    private void deleteAll(List<Path> folders) {
        for (Path folder : folders) {
            try {
                delete(folder);
            } catch (IOException | RuntimeException e) {
                logger.log(Level.WARNING, "Could not delete " + FOLDER + "/" + folder.getFileName() + ": " + e);
            }
        }
    }

    /** The newest first. Only folders this class named itself. */
    private List<Path> copies(boolean unfinished) throws IOException {
        try (Stream<Path> entries = Files.list(backups)) {
            return entries.filter(path -> BEFORE_UPDATE.matcher(path.getFileName().toString()).matches())
                    .filter(path -> path.getFileName().toString().endsWith(UNFINISHED) == unfinished)
                    .sorted(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed())
                    .toList();
        }
    }

    private String lastVersion() throws IOException {
        Path file = backups.resolve(VERSION_FILE);
        return Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8).strip() : null;
    }

    /** A file with a mistake in it says nothing - the copy is made all the same, as with the default settings. */
    private static YamlConfiguration read(Path config) throws IOException {
        byte[] content = Files.readAllBytes(config);
        YamlConfiguration settings = new YamlConfiguration();
        try {
            settings.loadFromString(new String(content, ConfigFile.charsetOf(content)));
        } catch (InvalidConfigurationException e) {
            return new YamlConfiguration();
        }
        return settings;
    }

    private static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }
}
