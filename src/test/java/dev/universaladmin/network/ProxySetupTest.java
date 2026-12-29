package dev.universaladmin.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProxySetupTest {

    @TempDir
    Path server;

    private ProxySetup read(String secretOfTheEnvironment) {
        return ProxySetup.read(server, secretOfTheEnvironment);
    }

    private void paper(String velocity) throws IOException {
        Files.createDirectories(server.resolve("config"));
        Files.writeString(server.resolve("config/paper-global.yml"), "proxies:\n  velocity:\n" + velocity);
    }

    @Test
    void withoutTheFilesThereIsNoProxy() {
        assertEquals(new ProxySetup(false, false, false), read(null));
        assertFalse(read("secret").behindProxy(), "the variable alone switches nothing on");
    }

    @Test
    void bungeeCordModeIsInSpigotYml() throws IOException {
        Files.writeString(server.resolve("spigot.yml"), "settings:\n  bungeecord: true\n");

        assertEquals(new ProxySetup(true, false, false), read(null));
        assertTrue(read(null).behindProxy());
    }

    @Test
    void velocityNeedsItsSecretFromTheFileOrTheEnvironment() throws IOException {
        paper("    enabled: true\n    secret: ''\n");
        assertEquals(new ProxySetup(false, true, false), read(null));
        assertEquals(new ProxySetup(false, true, false), read(""));
        assertEquals(new ProxySetup(false, true, true), read("from-the-environment"));
        assertTrue(read(null).behindProxy());

        paper("    enabled: true\n    secret: from-the-file\n");
        assertEquals(new ProxySetup(false, true, true), read(null));
    }
}
