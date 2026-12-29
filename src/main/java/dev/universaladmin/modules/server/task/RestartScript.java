package dev.universaladmin.modules.server.task;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Whether Paper can start the server again by itself: it runs
 * {@code settings.restart-script} of {@code spigot.yml}, and just stops if
 * that file does not exist. Many servers come back anyway - a hosting panel
 * or a loop in the start script starts them - which nobody can see from the
 * inside, so this is a hint in the menu and not an error.
 */
public final class RestartScript {

    private final Path folder;
    private final String script;

    public RestartScript() {
        this(Path.of(""));
    }

    public RestartScript(Path folder) {
        this.folder = folder;
        // Read once: Paper itself only looks at it when it starts.
        this.script = YamlConfiguration.loadConfiguration(folder.resolve("spigot.yml").toFile())
                .getString("settings.restart-script", "./start.sh");
    }

    public String script() {
        return script;
    }

    public boolean exists() {
        try {
            // Like Paper: what follows the first space are arguments.
            return Files.isRegularFile(folder.resolve(script.split(" ", 2)[0]));
        } catch (InvalidPathException e) {
            return false;
        }
    }
}
