package dev.universaladmin.doctor;

import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.MessageKey;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Free space for the worlds and for the database and backups in the plugin
 * folder - usually the same disk and then one line. What the disk itself
 * says: a host that gives every server a share of a big disk may stop it
 * earlier.
 */
record DiskCheck(Path serverFolder, Path pluginFolder, Space space) implements DoctorCheck.Body {

    private static final long ALMOST_FULL = 500 * Sizes.MEGABYTE;
    private static final long LOW = 2 * Sizes.GIGABYTE;

    /** The disk a folder is on. */
    interface Space {
        Disk of(Path folder) throws IOException;
    }

    /** @param id equal for two folders on the same disk */
    record Disk(Object id, long free) {
    }

    static DiskCheck of(Path serverFolder, Path pluginFolder) {
        return new DiskCheck(serverFolder, pluginFolder, folder -> {
            FileStore store = Files.getFileStore(folder.toRealPath());
            return new Disk(store, store.getUsableSpace());
        });
    }

    @Override
    public List<HealthResult> run() throws IOException {
        Disk server = space.of(serverFolder);
        Disk plugin = space.of(pluginFolder);
        return server.id().equals(plugin.id())
                ? List.of(line(server, "doctor.disk.server-folder"))
                : List.of(line(server, "doctor.disk.server-folder"), line(plugin, "doctor.disk.plugin-folder"));
    }

    private static HealthResult line(Disk disk, String folder) {
        MessageKey where = MessageKey.of(folder);
        String free = Sizes.text(disk.free());
        if (disk.free() < ALMOST_FULL) {
            return HealthResult.fail("doctor.disk.almost-full", free, where);
        }
        return disk.free() < LOW ? HealthResult.warn("doctor.disk.low", free, where) : HealthResult.ok("doctor.disk.ok", free, where);
    }
}
