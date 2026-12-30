package dev.universaladmin.update;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import org.bukkit.plugin.Plugin;

/**
 * One plugin the update check covers: UniversalAdmin itself, or an extension
 * that registered through
 * {@link dev.universaladmin.extension.ExtensionManager#updatesFrom} or that
 * UniversalAdmin recognizes ({@link OfficialExtensions}).
 *
 * @param name           the plugin's name, as staff and the console see it
 * @param repository     {@code "owner/name"} on GitHub
 * @param assetPrefix    a release's plugin jar is {@code assetPrefix + version + ".jar"} - a release can carry
 *                       several jars (API, sources, extensions), so the name decides
 * @param currentVersion the installed version
 * @param jarFile        its jar - a downloaded update is staged under its file name
 * @param running        {@code false} if it is installed but switched off
 * @param recognized     it did not name its repository itself. Such a one is only updated after somebody confirmed it
 */
public record UpdateTarget(String name, String repository, String assetPrefix, String currentVersion, Path jarFile,
        boolean running, boolean recognized) {

    public UpdateTarget {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(repository, "repository");
        Objects.requireNonNull(assetPrefix, "assetPrefix");
        Objects.requireNonNull(currentVersion, "currentVersion");
        Objects.requireNonNull(jarFile, "jarFile");
        if (repository.split("/").length != 2) {
            throw new IllegalArgumentException("A repository is \"owner/name\": " + repository);
        }
    }

    /** One that runs and named its repository itself. */
    public UpdateTarget(String name, String repository, String assetPrefix, String currentVersion, Path jarFile) {
        this(name, repository, assetPrefix, currentVersion, jarFile, true, false);
    }

    /** The file {@code plugin} was loaded from, empty if that cannot be found out. */
    public static Optional<Path> jarOf(Plugin plugin) {
        try {
            return Optional.of(Path.of(plugin.getClass().getProtectionDomain().getCodeSource().getLocation().toURI()));
        } catch (URISyntaxException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /** Whether this is UniversalAdmin itself. */
    public boolean isCore() {
        return repository.equals(UpdateTargets.CORE_REPOSITORY);
    }
}
