package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Only a jar whose published checksum matches reaches the update folder. */
class UpdateDownloaderTest {

    private static final byte[] JAR = PluginJars.jar("name: X\nversion: 2.0.0\nmain: x.Main\n", 21);

    private static final UpdateTarget X = new UpdateTarget("X", "owner/x", "x-", "1.0.0", Path.of("installed.jar"));

    @TempDir
    private Path folder;
    private HttpServer server;

    @BeforeEach
    void serve() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void aMatchingJarIsStagedUnderTheNameOfTheInstalledOne() throws Exception {
        Path staged = stage(asset("x-2.0.0.jar", JAR), checksum(JAR));

        assertEquals(folder.resolve("installed.jar"), staged);
        assertArrayEquals(JAR, Files.readAllBytes(staged));
        try (Stream<Path> files = Files.list(folder)) {
            assertEquals(List.of(staged), files.toList(), "nothing else the server could take for a plugin");
        }
    }

    /** It said that there is no connection to GitHub. */
    @Test
    void aFolderThatCannotBeWrittenToSaysSo() throws IOException {
        Path file = Files.writeString(folder.resolve("update"), "");

        UpdateException refused = assertThrows(UpdateException.class,
                () -> stage(new UpdateDownloader(() -> Optional.of(file), "1.21.11", 21, name -> false), asset("x-2.0.0.jar", JAR), checksum(JAR)));

        assertEquals(UpdateProblem.Reason.NOT_WRITTEN, refused.problem().reason());
        assertEquals(file.toString(), refused.problem().details().getFirst());
    }

    /** The server would install one of them now and the other at the restart after. */
    @Test
    void aSecondJarOfTheSamePluginStopsIt() throws IOException {
        byte[] older = PluginJars.jar("name: X\nversion: 1.5.0\nmain: x.Main\n", 21);
        Path byHand = Files.write(folder.resolve("by-hand.jar"), older);
        Files.write(folder.resolve("other.jar"), PluginJars.jar("name: Y\nversion: 1.5.0\nmain: x.Main\n", 21));

        UpdateException refused = assertThrows(UpdateException.class, () -> stage(asset("x-2.0.0.jar", JAR), checksum(JAR)));

        assertEquals(UpdateProblem.of(UpdateProblem.Reason.SECOND_JAR, byHand.toString()), refused.problem());
        assertArrayEquals(older, Files.readAllBytes(byHand), "it is not ours to delete");
        assertFalse(Files.exists(folder.resolve("installed.jar")));

        Files.delete(byHand);
        assertDoesNotThrow(() -> stage(new ReleaseAsset("x-2.0.0.jar", url("x-2.0.0.jar")), new ReleaseAsset("x-2.0.0.jar.sha256", url("x-2.0.0.jar.sha256"))));
    }

    /** That is how an update is installed by hand. The 3.0.0 of the owner became our 2.0.0. */
    @Test
    void aJarTheOwnerPutThereIsNotOverwritten() throws Exception {
        byte[] newer = PluginJars.jar("name: X\nversion: 3.0.0\nmain: x.Main\n", 21);
        Path waiting = folder.resolve("installed.jar");
        GitHubRelease release = new GitHubRelease("v2.0.0", "", false, List.of(asset("x-2.0.0.jar", JAR), checksum(JAR)));
        UpdateState state = new UpdateState(new UpdateTargets(), Clock.systemUTC());
        try (UpdateDownloader downloader = new UpdateDownloader(() -> Optional.of(folder), "1.21.11", 21, name -> false)) {
            UpdateInstaller installer = new UpdateInstaller(state, downloader);

            Files.write(waiting, newer);
            UpdateException refused = assertThrows(UpdateException.class, () -> installer.install(X, release));
            assertEquals(UpdateProblem.of(UpdateProblem.Reason.ALREADY_THERE, waiting.toString()), refused.problem());
            assertArrayEquals(newer, Files.readAllBytes(waiting));

            Files.delete(waiting);
            installer.install(X, release);
            installer.install(X, release);
            assertArrayEquals(JAR, Files.readAllBytes(waiting), "our own may be replaced");

            Files.write(waiting, newer);
            Files.setLastModifiedTime(waiting, FileTime.from(Instant.parse("2026-12-01T12:00:00Z")));
            assertThrows(UpdateException.class, () -> installer.install(X, release), "it is not the one we downloaded any more");
            assertArrayEquals(newer, Files.readAllBytes(waiting));
        }
    }

    /** With an empty settings.update-folder it is the folder of the plugins, and the jar that is running would be overwritten. */
    @Test
    void withoutAnUpdateFolderNothingIsWritten() {
        Path plugins = Path.of("plugins");
        assertEquals(Optional.empty(), UpdateDownloader.updateFolder(plugins, new java.io.File("plugins", "").toPath()));
        assertEquals(Optional.empty(), UpdateDownloader.updateFolder(plugins, Path.of("plugins", ".")));
        assertEquals(Optional.of(Path.of("plugins", "new")), UpdateDownloader.updateFolder(plugins, Path.of("plugins", "new")));

        UpdateException refused = assertThrows(UpdateException.class,
                () -> stage(new UpdateDownloader(Optional::empty, "1.21.11", 21, name -> false), asset("x-2.0.0.jar", JAR), checksum(JAR)));
        assertEquals(UpdateProblem.of(UpdateProblem.Reason.NO_UPDATE_FOLDER, "settings.update-folder", "bukkit.yml"), refused.problem());
    }

    /** The server installs whatever is a plugin in there, also under the name of a file that was still being written. */
    @Test
    void whatADownloadLeftBehindIsRemovedAtTheStart() throws IOException {
        Files.write(folder.resolve("update-1234567890.jar.tmp"), JAR);
        Files.createDirectory(folder.resolve(UpdateDownloader.PARTS));
        Files.write(folder.resolve(UpdateDownloader.PARTS).resolve("installed.jar"), JAR);
        List<Path> notOurs = List.of(folder.resolve("installed.jar"), folder.resolve("update-x.jar.tmp"));
        for (Path file : notOurs) {
            Files.write(file, JAR);
        }

        new UpdateDownloader(() -> Optional.of(folder), "1.21.11", 21, name -> false).cleanUp();

        try (Stream<Path> files = Files.list(folder)) {
            assertEquals(notOurs, files.sorted().toList());
        }
        assertDoesNotThrow(() -> new UpdateDownloader(() -> Optional.of(folder.resolve("none")), "1.21.11", 21, name -> false).cleanUp());
    }

    @Test
    void aJarThatDoesNotStartHereIsNotStaged() {
        byte[] jar = PluginJars.jar("name: X\nversion: 2.0.0\nmain: x.Main\ndepend: [Vault]\n", 21);

        assertThrows(UpdateException.class, () -> stage(asset("x-2.0.0.jar", jar), checksum(jar)));

        assertNothingStaged();
    }

    private ReleaseAsset checksum(byte[] jar) throws NoSuchAlgorithmException {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar));
        return asset("x-2.0.0.jar.sha256", (hash + "  x-2.0.0.jar\n").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aWrongChecksumStagesNothing() {
        assertThrows(IOException.class, () ->
                stage(asset("x-2.0.0.jar", JAR), asset("x-2.0.0.jar.sha256", "0".repeat(64).getBytes(StandardCharsets.UTF_8))));

        assertNothingStaged();
    }

    @Test
    void aReleaseWithoutAChecksumStagesNothing() {
        IOException refused = assertThrows(IOException.class, () -> stage(asset("x-2.0.0.jar", JAR)));

        assertTrue(refused.getMessage().contains("no checksum"), refused.getMessage());
        assertNothingStaged();
    }

    private void assertNothingStaged() {
        try (Stream<Path> files = Files.list(folder)) {
            assertEquals(0, files.count());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private Path stage(ReleaseAsset... assets) throws IOException, InterruptedException {
        return stage(new UpdateDownloader(() -> Optional.of(folder), "1.21.11", 21, name -> false), assets);
    }

    private static Path stage(UpdateDownloader downloader, ReleaseAsset... assets) throws IOException, InterruptedException {
        try (downloader) {
            return downloader.stage(X, new GitHubRelease("v2.0.0", "", false, List.of(assets)), false);
        }
    }

    private ReleaseAsset asset(String name, byte[] content) {
        server.createContext("/" + name, exchange -> {
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        return new ReleaseAsset(name, url(name));
    }

    private String url(String name) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/" + name;
    }
}
