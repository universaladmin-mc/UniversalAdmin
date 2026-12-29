package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Only a jar whose published checksum matches reaches the update folder. */
class UpdateDownloaderTest {

    private static final byte[] JAR = PluginJars.jar("name: X\nmain: x.Main\n", 21);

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
        stage(asset("x-2.0.0.jar", JAR), checksum(JAR));

        assertArrayEquals(JAR, Files.readAllBytes(folder.resolve("installed.jar")));
    }

    @Test
    void aJarThatDoesNotStartHereIsNotStaged() {
        byte[] jar = PluginJars.jar("name: X\nmain: x.Main\ndepend: [Vault]\n", 21);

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

    private void stage(ReleaseAsset... assets) throws IOException, InterruptedException {
        UpdateTarget target = new UpdateTarget("X", "owner/x", "x-", "1.0.0", Path.of("installed.jar"));
        new UpdateDownloader(() -> folder, "1.21.11", 21, name -> false).stage(target, new GitHubRelease("v2.0.0", "", false, List.of(assets)));
    }

    private ReleaseAsset asset(String name, byte[] content) {
        server.createContext("/" + name, exchange -> {
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        return new ReleaseAsset(name, "http://127.0.0.1:" + server.getAddress().getPort() + "/" + name);
    }
}
