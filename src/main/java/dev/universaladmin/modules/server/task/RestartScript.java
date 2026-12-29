package dev.universaladmin.modules.server.task;

import dev.universaladmin.config.ServerSetting;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Whether Paper can start the server again by itself: it runs the script of
 * {@link ServerSetting#restartScript}, and just stops if that file does not
 * exist. Many servers come back anyway - a hosting panel
 * or a loop in the start script starts them - which nobody can see from the
 * inside, so this is a hint in the menu and not an error.
 */
public final class RestartScript {

    private static final String USUAL = "./start.sh";

    private final Path folder;
    private final ServerSetting setting;

    public RestartScript() {
        this(Path.of(""));
    }

    public RestartScript(Path folder) {
        this.folder = folder;
        // Read once: Paper itself only looks at it when it starts.
        this.setting = ServerSetting.restartScript(folder);
    }

    public String script() {
        return setting.value() == null ? USUAL : setting.value();
    }

    /** The file in which the owner of this server can choose another one. */
    public String configuredIn() {
        return setting.file();
    }

    public boolean exists() {
        try {
            // Like Paper: what follows the first space are arguments.
            return Files.isRegularFile(folder.resolve(script().split(" ", 2)[0]));
        } catch (InvalidPathException e) {
            return false;
        }
    }
}
