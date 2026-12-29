package dev.universaladmin.network;

import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The name the proxy told this server, kept in the data folder. Without
 * {@code network.server-name} the server would otherwise be nameless after
 * every restart until the first player joins, and would not find what it
 * stored under its name - a skipped restart, an inventory backup. The port is
 * kept with it: a copy of the server folder runs on another one, and must not
 * take the name of the server it was copied from.
 */
final class RememberedServerName {

    static final String FILE = "network-server-name.properties";

    private static final String NAME = "name";
    private static final String PORT = "port";
    private static final String COMMENT = " What the proxy called this server last time. Written by UniversalAdmin;"
            + " to choose the name yourself, set network.server-name in config.yml.";

    private final Path file;
    private final int port;
    private final Logger logger;

    RememberedServerName(Path dataFolder, int port, Logger logger) {
        this.file = dataFolder.resolve(FILE);
        this.port = port;
        this.logger = logger;
    }

    /** Empty if the proxy never told one, or told it to a server on another port. */
    Optional<String> read() {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        Properties stored = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            stored.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            // Only until the first player joins, then the proxy tells it again.
            logger.log(Level.FINE, "Network mode: could not read " + FILE, e);
            return Optional.empty();
        }
        return Optional.of(stored.getProperty(NAME, "").trim())
                .filter(name -> !name.isEmpty() && String.valueOf(port).equals(stored.getProperty(PORT)));
    }

    /** Blocking - call it on a background thread. */
    void write(String name) {
        if (read().filter(name::equals).isPresent()) {
            return;
        }
        Properties stored = new Properties();
        stored.setProperty(NAME, name);
        stored.setProperty(PORT, String.valueOf(port));
        try {
            StringWriter text = new StringWriter();
            stored.store(text, COMMENT);
            Files.createDirectories(file.getParent());
            Files.writeString(file, text.toString());
        } catch (IOException e) {
            logger.log(Level.WARNING, "Network mode: could not remember this server's name in " + FILE
                    + " - after a restart it is unknown until the first player joins. Set network.server-name to avoid that.", e);
        }
    }
}
