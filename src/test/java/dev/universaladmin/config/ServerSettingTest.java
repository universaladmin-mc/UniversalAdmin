package dev.universaladmin.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the two files look like is copied from servers with Paper 1.21.11 and 26.4.1. */
class ServerSettingTest {

    @TempDir
    private Path server;

    @BeforeEach
    void folder() throws IOException {
        Files.createDirectories(server.resolve("config"));
    }

    private void spigot(boolean bungeeCord, String script) throws IOException {
        Files.writeString(server.resolve("spigot.yml"), """
                settings:
                  bungeecord: %s
                  restart-script: %s
                config-version: 12
                """.formatted(bungeeCord, script));
    }

    private void global(String more, String script) throws IOException {
        Files.writeString(server.resolve("config/paper-global.yml"), """
                proxies:
                  bungee-cord:
                %s    online-mode: true
                  velocity:
                    enabled: false
                watchdog:
                  early-warning-delay: 10000
                %s""".formatted(more, script));
    }

    @Test
    void upTo263BothAreInSpigotYml() throws IOException {
        spigot(true, "./again.sh");
        global("", "");

        assertEquals(new ServerSetting("settings.bungeecord", "spigot.yml", "true"), ServerSetting.bungeeCord(server));
        assertEquals(new ServerSetting("settings.restart-script", "spigot.yml", "./again.sh"), ServerSetting.restartScript(server));
    }

    /** Paper says so in its log: "Not importing 'spigot.yml', as it was already imported". */
    @Test
    void since264BothAreInPaperGlobalYmlEvenIfSomebodyPutsTheOldFileBack() throws IOException {
        global("    enabled: false\n", "  restart-script: ./again.sh\n");

        for (int withOldFile = 0; withOldFile < 2; withOldFile++) {
            assertEquals(new ServerSetting("proxies.bungee-cord.enabled", "config/paper-global.yml", "false"), ServerSetting.bungeeCord(server));
            assertEquals(new ServerSetting("watchdog.restart-script", "config/paper-global.yml", "./again.sh"),
                    ServerSetting.restartScript(server));
            spigot(true, "./put-back.sh");
        }
    }

    @Test
    void theUpdateFolderWasInBukkitYml() throws IOException {
        Files.writeString(server.resolve("bukkit.yml"), "settings:\n  update-folder: new\n");
        assertEquals(new ServerSetting("settings.update-folder", "bukkit.yml", "new"), ServerSetting.updateFolder(server));

        Files.writeString(server.resolve("config/paper-global.yml"), "misc:\n  update-folder: ''\n");
        assertEquals(new ServerSetting("misc.update-folder", "config/paper-global.yml", ""), ServerSetting.updateFolder(server));
    }

    @Test
    void withoutTheFilesNothingIsSet() {
        assertEquals(new ServerSetting("settings.restart-script", "spigot.yml", null), ServerSetting.restartScript(server));
    }
}
