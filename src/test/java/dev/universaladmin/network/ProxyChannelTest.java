package dev.universaladmin.network;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProxyChannelTest {

    @Test
    void recognizesBothKindsOfProxyInTheServerDirectory(@TempDir Path server) throws IOException {
        assertFalse(ProxyChannel.detectProxy(server));

        Files.createDirectories(server.resolve("config"));
        Files.writeString(server.resolve("config/paper-global.yml"), "proxies:\n  velocity:\n    enabled: true\n");
        assertTrue(ProxyChannel.detectProxy(server));

        Files.delete(server.resolve("config/paper-global.yml"));
        Files.writeString(server.resolve("spigot.yml"), "settings:\n  bungeecord: true\n");
        assertTrue(ProxyChannel.detectProxy(server));
    }
}
