package dev.universaladmin.update;

import dev.universaladmin.config.ServerSetting;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Downloads a release's plugin jar into Bukkit's own update folder
 * ({@code plugins/update/}, unless {@link ServerSetting#updateFolder} names another one) under the
 * exact filename of the jar currently running, so Bukkit's plugin loader
 * swaps it in at the next server start. Deliberately not a
 * live hot-swap: replacing a running plugin's classes is a far more fragile
 * problem, and Bukkit already has a safe "apply on next restart" mechanism -
 * see {@code Bukkit#getUpdateFolderFile()}.
 *
 * <p>The jar is the asset named {@code assetPrefix + version + ".jar"} -
 * never just the first {@code .jar}, since a UniversalAdmin release also
 * carries the API, its sources and javadoc and the extensions. A
 * {@code <jar>.sha256} asset next to it (see {@code release.yml}) is checked
 * before anything is written; without one, or if it does not match, nothing
 * is staged. Neither is a jar that would not start here ({@link PluginJar}).
 *
 * <p>The server takes every file in that folder which is a plugin, whatever it
 * is called. So nothing incomplete lies there, not even for a moment
 * ({@link #PARTS}), and a second jar of the same plugin stops the update: the
 * server would install one of them now and the other at the restart after.
 */
public final class UpdateDownloader implements UpdateStager, AutoCloseable {

    /** Until a download answers at all, and until it is complete - on a slow line, too. */
    private static final Duration ANSWERS_WITHIN = Duration.ofSeconds(30);
    private static final Duration COMPLETE_WITHIN = Duration.ofMinutes(10);
    /** UniversalAdmin has less than 20. */
    private static final int MOST_MEGABYTES = 100;

    /** A folder in the update folder, where the server does not look: what is written there can be moved in one step. */
    static final String PARTS = "universaladmin-download";
    /** What versions before 2.6 called a file they were still writing, next to the complete ones. */
    private static final Pattern OLD_PART = Pattern.compile("update-\\d+\\.jar\\.tmp");

    private final Supplier<Optional<Path>> updateFolder;
    private final PluginJar.Host host;
    private final LimitedHttp http = new LimitedHttp();

    /**
     * @param updateFolder     where the server picks up updates ({@link #updateFolder}), empty if it does not
     * @param minecraftVersion the server's - a version that needs a newer one is not staged
     * @param javaVersion      the server's Java, likewise
     * @param hasPlugin        whether a plugin of that name is installed
     */
    public UpdateDownloader(Supplier<Optional<Path>> updateFolder, String minecraftVersion, int javaVersion, Predicate<String> hasPlugin) {
        this.updateFolder = updateFolder;
        this.host = new PluginJar.Host(minecraftVersion, javaVersion, hasPlugin);
    }

    /**
     * The update folder, empty if the server has none: if
     * {@link ServerSetting#updateFolder} is empty, Bukkit names the folder of the
     * plugins itself, where a download would overwrite the jar that is running.
     */
    static Optional<Path> updateFolder(Path plugins, Path update) {
        return update.toAbsolutePath().normalize().equals(plugins.toAbsolutePath().normalize()) ? Optional.empty() : Optional.of(update);
    }

    @Override
    public Path stage(UpdateTarget target, GitHubRelease release, boolean replaces) throws IOException, InterruptedException {
        Path folder = updateFolder.get().orElseThrow(UpdateDownloader::noUpdateFolder);
        Path file = folder.resolve(target.jarFile().getFileName());
        refuseSecondJar(folder, file, target);
        if (!replaces && Files.exists(file)) {
            throw new UpdateException(file + " is there already, and it is not from a download since the start. The server installs it at "
                    + "the next restart - restart first, or delete it.", UpdateProblem.Reason.ALREADY_THERE, file.toString());
        }
        String jarName = target.assetPrefix() + release.version() + ".jar";
        ReleaseAsset jar = release.jarAsset(target.assetPrefix())
                .orElseThrow(() -> new UpdateException("Release " + release.version() + " of " + target.repository()
                        + " has no " + jarName, UpdateProblem.Reason.NO_JAR, jarName));
        ReleaseAsset checksum = release.sha256Of(jar)
                .orElseThrow(() -> new UpdateException("Release " + release.version() + " of " + target.repository()
                        + " has no checksum for " + jarName + " - not staged.", UpdateProblem.Reason.NO_CHECKSUM, jarName));
        byte[] jarBytes = download(jar.downloadUrl());
        String expected = parseSha256(download(checksum.downloadUrl()));
        if (!expected.equalsIgnoreCase(sha256Hex(jarBytes))) {
            throw new UpdateException("The download of " + jarName + " failed its SHA-256 check - not staged.",
                    UpdateProblem.Reason.WRONG_CHECKSUM, jarName);
        }
        PluginJar.check(jarBytes, target, release.version(), host);
        write(file, jarBytes);
        return file;
    }

    private static UpdateException noUpdateFolder() {
        ServerSetting setting = ServerSetting.updateFolder(Path.of("").toAbsolutePath());
        return new UpdateException(setting.path() + " in " + setting.file() + " is empty, so the server does not install updates",
                UpdateProblem.Reason.NO_UPDATE_FOLDER, setting.path(), setting.file());
    }

    /** @param file where {@code target} waits, or will */
    private static void refuseSecondJar(Path folder, Path file, UpdateTarget target) throws UpdateException {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (DirectoryStream<Path> waiting = Files.newDirectoryStream(folder, Files::isRegularFile)) {
            for (Path other : waiting) {
                if (!other.getFileName().equals(file.getFileName()) && PluginJar.pluginIn(other).filter(target.name()::equals).isPresent()) {
                    throw new UpdateException(other + " is a version of " + target.name() + ", too - remove it, then try again.",
                            UpdateProblem.Reason.SECOND_JAR, other.toString());
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            throw e instanceof UpdateException known ? known : notWritten(folder, e);
        }
    }

    private byte[] download(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(ANSWERS_WITHIN).GET().build();
        HttpResponse<byte[]> response = http.get(request, COMPLETE_WITHIN, MOST_MEGABYTES);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new UpdateException("Download of " + url + " returned HTTP " + response.statusCode(),
                    UpdateProblem.Reason.STATUS, Integer.toString(response.statusCode()));
        }
        return response.body();
    }

    /** {@code sha256sum}-format output ({@code "<hex>  <filename>"}, see {@code release.yml}) - only the hex digest matters here. */
    static String parseSha256(byte[] fileContents) {
        String text = new String(fileContents, StandardCharsets.UTF_8).strip();
        int firstSpace = text.indexOf(' ');
        return (firstSpace > 0 ? text.substring(0, firstSpace) : text).trim();
    }

    private static String sha256Hex(byte[] data) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            return HexFormat.of().formatHex(digest).toLowerCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is a mandatory JDK algorithm (java.security.MessageDigest spec) - unreachable in practice.
            throw new IOException("SHA-256 unavailable: " + e.getMessage(), e);
        }
    }

    private static void write(Path file, byte[] jarBytes) throws UpdateException {
        Path parts = file.resolveSibling(PARTS);
        try {
            Files.createDirectories(parts);
            Path part = parts.resolve(file.getFileName());
            Files.write(part, jarBytes);
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw notWritten(file.getParent(), e);
        } finally {
            deleteParts(parts);
        }
    }

    /** A full disk is an ordinary IOException. Only here it is clear that it does not come from the connection. */
    private static UpdateException notWritten(Path folder, Exception cause) {
        UpdateException problem = new UpdateException("could not write to " + folder + " (" + cause + ")",
                UpdateProblem.Reason.NOT_WRITTEN, folder.toString());
        problem.initCause(cause);
        return problem;
    }

    /** What is left of a download during which the server died. Called before the first new one. */
    void cleanUp() {
        updateFolder.get().filter(Files::isDirectory).ifPresent(folder -> {
            deleteParts(folder.resolve(PARTS));
            delete(folder, name -> OLD_PART.matcher(name).matches());
        });
    }

    private static void deleteParts(Path parts) {
        if (Files.isDirectory(parts)) {
            delete(parts, name -> true);
            try {
                Files.deleteIfExists(parts);
            } catch (IOException e) {
                // The next start tries again. The server does not look into it.
            }
        }
    }

    private static void delete(Path folder, Predicate<String> name) {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, file -> name.test(file.getFileName().toString()))) {
            for (Path file : files) {
                Files.deleteIfExists(file);
            }
        } catch (IOException | DirectoryIteratorException e) {
            // As above.
        }
    }

    @Override
    public void close() {
        http.close();
    }
}
