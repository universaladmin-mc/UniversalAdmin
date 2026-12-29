package dev.universaladmin.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.config.ServerSetting;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code proxied} is what the server says: BungeeCord mode is on, or Velocity forwarding and it has its secret. */
class ProxySetupTest {

    private static final ServerSetting IN_SPIGOT_YML = new ServerSetting("settings.bungeecord", "spigot.yml", null);

    @TempDir
    Path server;

    private ProxySetup read(boolean proxied, String secretOfTheEnvironment) {
        return ProxySetup.read(proxied, server, secretOfTheEnvironment);
    }

    private void paper(String proxies) throws IOException {
        Files.createDirectories(server.resolve("config"));
        Files.writeString(server.resolve("config/paper-global.yml"), "proxies:\n" + proxies);
    }

    private static ProxySetup velocity(boolean on, boolean secret) {
        return new ProxySetup(false, on, secret, IN_SPIGOT_YML);
    }

    @Test
    void withoutTheFilesThereIsNoProxy() {
        assertEquals(velocity(false, false), read(false, null));
        assertFalse(read(false, "secret").behindProxy(), "the variable alone switches nothing on");
    }

    @Test
    void bungeeCordModeIsInSpigotYml() throws IOException {
        Files.writeString(server.resolve("spigot.yml"), "settings:\n  bungeecord: true\n");

        ProxySetup setup = read(true, null);
        assertTrue(setup.bungeeCord() && setup.behindProxy());
        assertEquals("spigot.yml", setup.setting().file());
    }

    /** It was looked for in spigot.yml only, so a server behind BungeeCord moved nobody any more. */
    @Test
    void sincePaper264BungeeCordModeIsInPaperGlobalYml() throws IOException {
        paper("  bungee-cord:\n    enabled: true\n    online-mode: true\n");

        ProxySetup setup = read(true, null);
        assertTrue(setup.bungeeCord() && setup.behindProxy());
        assertEquals("config/paper-global.yml", setup.setting().file());
        assertEquals("proxies.bungee-cord.enabled", setup.setting().path());
    }

    @Test
    void velocityNeedsItsSecretFromTheFileOrTheEnvironment() throws IOException {
        paper("  velocity:\n    enabled: true\n    secret: ''\n");
        assertEquals(velocity(true, false), read(false, null));
        assertEquals(velocity(true, false), read(false, ""));
        assertEquals(velocity(true, true), read(true, "from-the-environment"));
        assertTrue(read(false, null).behindProxy());

        paper("  velocity:\n    enabled: true\n    secret: from-the-file\n");
        assertEquals(velocity(true, true), read(true, null));
        assertEquals("proxies.velocity.enabled", read(true, null).setting().path());
    }

    /** Paper leaves the forwarding off then, so it is the other one the server means. */
    @Test
    void withBothOnTheOneWithoutASecretDoesNotCount() throws IOException {
        Files.writeString(server.resolve("spigot.yml"), "settings:\n  bungeecord: true\n");
        paper("  velocity:\n    enabled: true\n    secret: ''\n");

        assertTrue(read(true, null).bungeeCord());
    }
}
