package dev.universaladmin.network;

import dev.universaladmin.config.ServerSetting;
import java.nio.file.Path;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * How this server is set up for a proxy in front of it.
 *
 * @param bungeeCord        BungeeCord mode: the server believes whoever connects about who they are - nothing
 *                          proves that it is the proxy
 * @param velocity          Velocity forwarding in config/paper-global.yml: only who knows the secret can connect
 * @param velocitySecret    whether that secret is there. Without it Paper leaves the forwarding off
 * @param bungeeCordSetting where BungeeCord mode is switched on and off on this server
 */
public record ProxySetup(boolean bungeeCord, boolean velocity, boolean velocitySecret, ServerSetting bungeeCordSetting) {

    /** Overrides the secret in paper-global.yml. */
    private static final String SECRET_VARIABLE = "PAPER_VELOCITY_SECRET";
    private static final ServerSetting VELOCITY = new ServerSetting("proxies.velocity.enabled", "config/paper-global.yml", "true");

    /**
     * What is in the server's files applies from the next start on, so once is enough.
     *
     * @param proxied what the server says itself ({@code ServerConfiguration#isProxyEnabled}): one of the two is on.
     *                Only the files say which
     */
    static ProxySetup read(boolean proxied, Path serverDirectory) {
        return read(proxied, serverDirectory, System.getenv(SECRET_VARIABLE));
    }

    static ProxySetup read(boolean proxied, Path serverDirectory, String secretOfTheEnvironment) {
        YamlConfiguration paper = YamlConfiguration.loadConfiguration(serverDirectory.resolve("config/paper-global.yml").toFile());
        boolean secret = !paper.getString("proxies.velocity.secret", "").isEmpty()
                || secretOfTheEnvironment != null && !secretOfTheEnvironment.isEmpty();
        boolean velocity = paper.getBoolean("proxies.velocity.enabled", false);
        // With both on, Velocity is the one that is asked.
        return new ProxySetup(proxied && !(velocity && secret), velocity, secret, ServerSetting.bungeeCord(serverDirectory));
    }

    /** What the owner has to switch off if there is no proxy any more. */
    public ServerSetting setting() {
        return bungeeCord ? bungeeCordSetting : VELOCITY;
    }

    /** Whether the server expects a proxy at all. */
    public boolean behindProxy() {
        return bungeeCord || velocity;
    }
}
