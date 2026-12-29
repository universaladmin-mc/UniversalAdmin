package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.chat.protection.detect.FoldedText;
import dev.universaladmin.modules.chat.protection.detect.InvalidEntryException;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BlockedWordsFileTest {

    @TempDir
    private Path dir;
    private final List<String> log = new ArrayList<>();
    private final List<String> switchedOff = new ArrayList<>();
    private Path file;
    private BlockedWordsFile words;

    @BeforeEach
    void setUp() {
        file = dir.resolve(BlockedWordsFile.FILE_NAME);
        words = new BlockedWordsFile(file, ProtectionFixture.logInto(log), switchedOff::add);
    }

    @Test
    void readsEntriesAndReportsLinesItCannotUse() throws IOException {
        Files.writeString(file, "\uFEFF# comment\n\nBadword\r\n  idiot*  \n*\nregex:(\n!class\n");

        words.reload();

        assertEquals(List.of("Badword", "idiot*", "!class"), words.entries());
        assertEquals(2, log.size(), log::toString);
        assertTrue(log.getFirst().startsWith("blocked-words.txt, line 5: "), log::toString);
        assertTrue(log.getLast().startsWith("blocked-words.txt, line 6: "), log::toString);
    }

    @Test
    void changingAnEntryLeavesTheRestOfTheFileAsItIs() throws IOException {
        Files.writeString(file, "# my list\n\nbadword # not a comment\nidiot*\n# end\n");
        words.reload();

        assertTrue(words.add(" new word "));
        assertFalse(words.add("IDIOT*"));
        assertEquals(Optional.of("idiot*"), words.remove("Idiot*"));
        assertEquals(Optional.empty(), words.remove("idiot*"));
        assertEquals(Optional.empty(), words.remove("# my list"));

        assertEquals("# my list\n\nbadword # not a comment\n# end\nnew word\n", Files.readString(file));
        assertTrue(words.entries().contains("new word"));
        assertFalse(words.entries().contains("idiot*"));
    }

    @Test
    void anInvalidEntryIsNotWritten() throws IOException {
        words.reload();

        for (String invalid : List.of("", "#word", "*", "regex:(", "regex:.*", "!two words")) {
            assertThrows(InvalidEntryException.class, () -> words.add(invalid), invalid);
        }
        assertFalse(Files.exists(file));
        // A second line would be an entry nobody checked.
        assertTrue(words.add("bad\nword"));
        assertEquals("bad word\n", Files.readString(file));
    }

    @Test
    void expressionsDifferByCapitals() throws IOException {
        assertTrue(words.add("regex:a\\sb"));
        assertTrue(words.add("regex:a\\Sb"));
        assertEquals(Optional.of("regex:a\\Sb"), words.remove("regex:a\\Sb"));
        assertEquals(List.of("regex:a\\sb"), words.entries());
    }

    @Test
    void anExpressionThatIsSwitchedOffIsReportedOnceAndAtOnce() throws IOException {
        Files.writeString(file, "regex:a*a*a*a*a*b\nregex:.*free nitro.*\n");
        words.reload();
        for (String text : List.of("a".repeat(32), "a".repeat(32), "a".repeat(32), "a".repeat(32), "get your free nitro", "x".repeat(256))) {
            words.words().find(text, FoldedText.of(text), Set.of());
        }

        assertEquals(List.of("regex:a*a*a*a*a*b"), switchedOff);
        assertEquals(1, log.size(), log::toString);
        assertTrue(log.getFirst().contains("regex:a*a*a*a*a*b takes too long"), log::toString);
        assertEquals(List.of("regex:a*a*a*a*a*b"), off());

        words.reload();
        assertEquals(List.of(), off());
    }

    private List<String> off() {
        return words.words().entries().stream().filter(WordEntry::switchedOff).map(WordEntry::line).toList();
    }

    @Test
    void anUnreadableFileKeepsTheWordsReadBefore() throws IOException {
        Files.writeString(file, "badword\n");
        words.reload();
        Files.write(file, new byte[] {(byte) 0xC3, (byte) 0x28, '\n'});

        words.reload();

        assertEquals(List.of("badword"), words.entries());
        assertEquals(1, log.size(), log::toString);
    }

    @Test
    void theFileThatComesWithThePluginIsAnExplanationWithoutEntries() throws IOException {
        Files.copy(Path.of("src/main/resources", BlockedWordsFile.FILE_NAME), file);

        words.reload();

        assertEquals(List.of(), words.entries());
        assertEquals(List.of(), log);
    }
}
