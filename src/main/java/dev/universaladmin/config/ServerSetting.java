package dev.universaladmin.config;

import java.nio.file.Path;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * A setting of the server itself, and where the owner of this server finds
 * it. Paper 26.4 moved what was in spigot.yml into config/paper-global.yml:
 * its first start puts the old file away (config/legacy-backup), and one
 * that somebody puts back is ignored. So what is in paper-global.yml counts;
 * older versions do not have these settings in there.
 *
 * @param path  {@code settings.restart-script}
 * @param file  {@code spigot.yml}, relative to the server folder
 * @param value {@code null} if it is not set
 */
public record ServerSetting(String path, String file, String value) {

    private static final String GLOBAL = "config/paper-global.yml";
    private static final String SPIGOT = "spigot.yml";

    /** What Paper runs to start again. */
    public static ServerSetting restartScript(Path serverFolder) {
        return find(serverFolder, "watchdog.restart-script", "settings.restart-script");
    }

    /** Whether the server believes a BungeeCord proxy in front of it. */
    public static ServerSetting bungeeCord(Path serverFolder) {
        return find(serverFolder, "proxies.bungee-cord.enabled", "settings.bungeecord");
    }

    private static ServerSetting find(Path serverFolder, String inGlobal, String inSpigot) {
        String moved = read(serverFolder, GLOBAL).getString(inGlobal);
        return moved != null ? new ServerSetting(inGlobal, GLOBAL, moved)
                : new ServerSetting(inSpigot, SPIGOT, read(serverFolder, SPIGOT).getString(inSpigot));
    }

    private static YamlConfiguration read(Path serverFolder, String file) {
        return YamlConfiguration.loadConfiguration(serverFolder.resolve(file).toFile());
    }
}
