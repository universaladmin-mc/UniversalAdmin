package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.modules.chat.protection.detect.BlockedWords;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * The word list: {@code blocked-words.txt}, one entry per line, comments
 * after {@code #}. Owners edit it by hand and staff in game; changing an
 * entry in game leaves every other line of the file as it is.
 *
 * <p>Reading and writing block and belong off the main thread;
 * {@link #words()} answers from memory.
 */
public final class BlockedWordsFile {

    public static final String FILE_NAME = "blocked-words.txt";
    private static final String COMMENT = "#";

    private final Path file;
    private final Logger logger;
    private volatile BlockedWords words = BlockedWords.EMPTY;
    private final Set<String> reported = ConcurrentHashMap.newKeySet();

    public BlockedWordsFile(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    public BlockedWords words() {
        return words;
    }

    /** The entries as they are written in the file. */
    public List<String> entries() {
        return words.entries().stream().map(WordEntry::line).toList();
    }

    /** Reads the file again; lines that cannot be used go to the log. An unreadable file keeps the words read before. */
    public synchronized void reload() {
        try {
            use(Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : List.of(), true);
        } catch (IOException e) {
            logger.warning("Could not read " + FILE_NAME + " (" + e.getMessage() + ", is it saved as UTF-8?) - keeping the words read before.");
        }
    }

    /**
     * Adds a line.
     *
     * @return {@code false} if the entry is there already
     * @throws IllegalArgumentException with a readable reason if the entry is not valid
     */
    public synchronized boolean add(String entry) throws IOException {
        String line = WordEntry.parse(entry).line();
        if (line.startsWith(COMMENT) || line.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("the entry must not start with #");
        }
        List<String> lines = lines();
        if (find(lines, line).isPresent()) {
            return false;
        }
        lines.add(line);
        write(lines);
        return true;
    }

    /** Removes a line, ignoring capitals. The entry as it was written, or empty if there is none. */
    public synchronized Optional<String> remove(String entry) throws IOException {
        List<String> lines = lines();
        Optional<Integer> index = find(lines, entry.trim());
        if (index.isEmpty()) {
            return Optional.empty();
        }
        String removed = lines.remove((int) index.get()).trim();
        write(lines);
        return Optional.of(removed);
    }

    /** Tells the owner once about each expression that took too long and was switched off. */
    void reportDisabled() {
        for (String expression : words.disabledExpressions()) {
            if (reported.add(expression)) {
                logger.warning(FILE_NAME + ": " + expression + " takes too long to check and was switched off until the next /admin reload. "
                        + "Repetitions inside repetitions, such as (a+)+, are the usual reason.");
            }
        }
    }

    private List<String> lines() throws IOException {
        return Files.exists(file) ? new ArrayList<>(Files.readAllLines(file, StandardCharsets.UTF_8)) : new ArrayList<>();
    }

    private static Optional<Integer> find(List<String> lines, String entry) {
        if (entry.isEmpty() || entry.startsWith(COMMENT)) {
            return Optional.empty();
        }
        Optional<Integer> ignoringCapitals = Optional.empty();
        for (int i = lines.size() - 1; i >= 0; i--) {
            String line = lines.get(i).trim();
            if (line.equals(entry)) {
                return Optional.of(i);
            }
            // Capitals mean something in an expression: \\S is not \\s.
            if (line.equalsIgnoreCase(entry) && !entry.startsWith(WordEntry.REGEX)) {
                ignoringCapitals = Optional.of(i);
            }
        }
        return ignoringCapitals;
    }

    /** Through a temporary file, so that a crash cannot leave half a list. */
    private void write(List<String> lines) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path temporary = file.resolveSibling(FILE_NAME + ".tmp");
        Files.writeString(temporary, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        use(lines, false);
    }

    private void use(List<String> lines, boolean report) {
        List<WordEntry> entries = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).replace("\uFEFF", "").trim();
            if (line.isEmpty() || line.startsWith(COMMENT)) {
                continue;
            }
            try {
                entries.add(WordEntry.parse(line));
            } catch (IllegalArgumentException e) {
                if (report) {
                    logger.warning(FILE_NAME + ", line " + (i + 1) + ": " + e.getMessage() + " - ignored.");
                }
            }
        }
        words = BlockedWords.of(entries);
        reported.clear();
    }
}
