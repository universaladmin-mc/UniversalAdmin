package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.modules.chat.protection.detect.BlockedWords;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Hundreds of messages as people really type them, against the default
 * settings. What happens to each is written down next to it in the two files
 * of {@code src/test/resources/chat}.
 */
class OrdinaryChatTest {

    private static final Path LINES = Path.of("src/test/resources/chat/ordinary-lines.txt");
    private static final Path ADVERTS = Path.of("src/test/resources/chat/adverts.txt");
    private static final String MARK = " => ";
    private static final Set<String> ONLINE = Set.of("steve");

    /** What a server owner typically blocks. */
    private static final BlockedWords WORDS = BlockedWords.of(Stream.of("shit", "fuck*", "*nigg*", "bitch*", "ass", "asshole*", "cunt", "whore",
            "slut", "retard*", "kys", "kill yourself", "nazi*", "hitler", "arsch*", "arschloch", "hure*", "hurensohn", "fotze*", "wichser*", "wix*",
            "missgeburt", "schwuchtel", "spast*", "behindert*", "scheiße", "scheiss*", "fick*", "ficken", "penis", "sex", "porn*", "hs", "nutte*",
            "bastard*", "idiot*").map(WordEntry::parse).toList());

    @Test
    void ordinaryMessagesAreLeftAlone() throws IOException {
        compare(LINES, line -> outcome(check(line, BlockedWords.EMPTY, Set.of())));
    }

    @Test
    void aTypicalWordListFindsOnlyWhoReallySwears() throws IOException {
        Set<ProtectionRule> onlyWords = EnumSet.complementOf(EnumSet.of(ProtectionRule.WORDS));
        assertEquals(List.of("der creeper hat mein haus gesprengt so ne scheiße", "this shit is so hard", "you are such an idiot haha jk"), messages(LINES).map(OrdinaryChatTest::withoutMark)
                .filter(line -> !check(line, WORDS, onlyWords).hits().isEmpty()).toList());
    }

    @Test
    void advertsAreFound() throws IOException {
        compare(ADVERTS, line -> check(line, BlockedWords.EMPTY, Set.of()).blocked() ? "" : "passes");
    }

    /** Shows every line that is different at once, ready to be copied into the file. */
    private static void compare(Path file, Function<String, String> outcome) throws IOException {
        List<String> expected = messages(file).toList();
        List<String> actual = expected.stream().map(OrdinaryChatTest::withoutMark).map(line -> {
            String result = outcome.apply(line);
            return result.isEmpty() ? line : line + MARK + result;
        }).toList();
        assertEquals(String.join("\n", expected.stream().filter(line -> !actual.contains(line)).toList()),
                String.join("\n", actual.stream().filter(line -> !expected.contains(line)).toList()));
    }

    private static Stream<String> messages(Path file) throws IOException {
        return Files.readAllLines(file).stream().filter(line -> !line.isBlank() && !line.startsWith("# ") && !line.startsWith("## ") && !line.equals("#"));
    }

    private static String withoutMark(String line) {
        int mark = line.lastIndexOf(MARK);
        return mark < 0 ? line : line.substring(0, mark);
    }

    private static String outcome(ChatProtection.Verdict verdict) {
        return verdict.blocked() ? "blocked: " + verdict.blockedBy().rule().id() : verdict.changed() ? "changed: " + verdict.text() : "";
    }

    private static ChatProtection.Verdict check(String line, BlockedWords words, Set<ProtectionRule> exempt) {
        ProtectionFixture fixture = new ProtectionFixture().with("advertising.allowed", List.of("example.org"));
        return new ChatProtection(fixture.settings, () -> words, fixture.clock)
                .check(new ChatProtection.Message(UUID.randomUUID(), line, Surface.CHAT, exempt, ONLINE));
    }
}
