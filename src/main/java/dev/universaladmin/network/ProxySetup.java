package dev.universaladmin.network;

import java.nio.file.Path;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * How this server is set up for a proxy in front of it.
 *
 * @param bungeeCord     {@code settings.bungeecord} in spigot.yml: the server believes whoever connects about
 *                       who they are - nothing proves that it is the proxy
 * @param velocity       Velocity forwarding in config/paper-global.yml: only who knows the secret can connect
 * @param velocitySecret whether that secret is there. Without it Paper leaves the forwarding off
 */
public record ProxySetup(boolean bungeeCord, boolean velocity, boolean velocitySecret) {

    /** Overrides the secret in paper-global.yml. */
    private static final String SECRET_VARIABLE = "PAPER_VELOCITY_SECRET";

    /** Reads the server's files - what is in them applies from the next start on, so once is enough. */
    static ProxySetup read(Path serverDirectory) {
        return read(serverDirectory, System.getenv(SECRET_VARIABLE));
    }

    static ProxySetup read(Path serverDirectory, String secretOfTheEnvironment) {
        YamlConfiguration spigot = YamlConfiguration.loadConfiguration(serverDirectory.resolve("spigot.yml").toFile());
        YamlConfiguration paper = YamlConfiguration.loadConfiguration(serverDirectory.resolve("config/paper-global.yml").toFile());
        boolean secret = !paper.getString("proxies.velocity.secret", "").isEmpty()
                || secretOfTheEnvironment != null && !secretOfTheEnvironment.isEmpty();
        return new ProxySetup(spigot.getBoolean("settings.bungeecord", false), paper.getBoolean("proxies.velocity.enabled", false), secret);
    }

    /** Whether the server expects a proxy at all. */
    public boolean behindProxy() {
        return bungeeCord || velocity;
    }
}
