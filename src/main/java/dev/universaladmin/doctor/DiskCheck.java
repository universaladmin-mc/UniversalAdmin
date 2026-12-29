package dev.universaladmin.doctor;

import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Free space for the server, the worlds and the plugin folder with the
 * database and the backups - usually the same disk and then one line - and
 * whether anything can be written at all. The free space is what the disk
 * itself says: where a host gives every server a share of a big disk, only
 * the attempt to write shows that the share is used up.
 */
record DiskCheck(List<Folder> folders, Space space) implements DoctorCheck.Body {

    private static final long ALMOST_FULL = 500 * Sizes.MEGABYTE;
    private static final long LOW = 2 * Sizes.GIGABYTE;

    /** @param name what it is called in "free for ..." */
    record Folder(Path path, MessageKey name) {
    }

    /** What the operating system says. */
    interface Space {

        /** The disk a folder is on. */
        Disk of(Path folder) throws IOException;

        /** Writes something into the folder and takes it away again. */
        void tryWriting(Path folder) throws IOException;
    }

    /**
     * @param id   equal for two folders on the same disk
     * @param free -1 if nobody knows
     */
    record Disk(Object id, long free) {
    }

    /** @param pluginFolder the last one: only there UniversalAdmin may write */
    static DiskCheck of(Path serverFolder, Path worldFolder, Path pluginFolder) {
        return new DiskCheck(List.of(new Folder(serverFolder, MessageKey.of("doctor.disk.server-folder")),
                new Folder(worldFolder, MessageKey.of("doctor.disk.world-folder")),
                new Folder(pluginFolder, MessageKey.of("doctor.disk.plugin-folder"))), new RealSpace());
    }

    @Override
    public List<HealthResult> run() {
        List<HealthResult> lines = new ArrayList<>();
        Folder own = folders.getLast();
        boolean writable = true;
        try {
            space.tryWriting(own.path());
        } catch (IOException e) {
            writable = false;
            lines.add(HealthResult.fail("doctor.disk.no-write", own.name(), ErrorText.of(e)));
        }
        List<Object> seen = new ArrayList<>();
        for (Folder folder : folders) {
            try {
                Disk disk = space.of(folder.path());
                if (disk.free() >= 0 && !seen.contains(disk.id())) {
                    seen.add(disk.id());
                    lines.add(line(disk, folder.name()));
                }
            } catch (IOException e) { // a line of its own, or it would take the others with it
                if (writable || folder != own) {
                    lines.add(HealthResult.warn("doctor.disk.not-found", folder.name(), ErrorText.of(e)));
                }
            }
        }
        return lines;
    }

    private static HealthResult line(Disk disk, MessageKey where) {
        String free = Sizes.text(disk.free());
        if (disk.free() < ALMOST_FULL) {
            return HealthResult.fail("doctor.disk.almost-full", free, where);
        }
        return disk.free() < LOW ? HealthResult.warn("doctor.disk.low", free, where) : HealthResult.ok("doctor.disk.ok", free, where);
    }

    private static final class RealSpace implements Space {

        private static final int ATTEMPT_BYTES = 64 * 1024;

        /**
         * Asks {@link java.io.File}: a {@link java.nio.file.FileStore} needs
         * the list of everything that is mounted, and in the containers of
         * many hosts the server's folder is not on it.
         */
        @Override
        public Disk of(Path folder) throws IOException {
            Path real = folder.toRealPath();
            long total = real.toFile().getTotalSpace();
            // 0 of 0 is how File says that it does not know.
            return new Disk(identity(real, total), total == 0 ? -1 : real.toFile().getUsableSpace());
        }

        private static Object identity(Path folder, long total) {
            try {
                return Files.getFileStore(folder);
            } catch (IOException | RuntimeException e) {
                return total; // two disks of exactly the same size are rarer than such a container
            }
        }

        @Override
        public void tryWriting(Path folder) throws IOException {
            Path attempt = Files.createTempFile(folder, "doctor-", ".tmp");
            try {
                Files.write(attempt, new byte[ATTEMPT_BYTES]);
            } finally {
                Files.deleteIfExists(attempt);
            }
        }
    }
}
