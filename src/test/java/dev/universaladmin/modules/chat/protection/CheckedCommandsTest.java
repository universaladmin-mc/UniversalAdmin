package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CheckedCommandsTest {

    /** What the server's command map knows: every label with the other names of its command. */
    private static final Map<String, List<String>> SERVER = Map.of(
            "ewhisper", List.of("msg", "ewhisper", "emsg"),
            "schreib", List.of("me"),
            "home", List.of("homes"));
    private static final Function<String, List<String>> NAMES = label -> SERVER.getOrDefault(label, List.of());

    private final CheckedCommands commands = new CheckedCommands(CheckedCommands.DEFAULTS);

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            /msg Notch hello there            | /msg Notch            | hello there      | notch
            /MSG Notch hello                  | /MSG Notch            | hello            | notch
            /minecraft:msg Notch hello        | /minecraft:msg Notch  | hello            | notch
            /minecraft:tell Notch hello       | /minecraft:tell Notch | hello            | notch
            /essentials:w Notch hello         | /essentials:w Notch   | hello            | notch
            /ewhisper Notch hello             | /ewhisper Notch       | hello            | notch
            /schreib waves                    | /schreib              | waves            | ''
            /me waves at everyone             | /me                   | waves at everyone | ''
            /minecraft:me waves               | /minecraft:me         | waves            | ''
            /r on my way                      | /r                    | on my way        | ''
            /mail send Notch call me          | /mail send Notch      | call me          | notch
            /teammsg to the base              | /teammsg              | to the base      | ''
            """)
    void findsTheTextOfACommand(String line, String prefix, String text, String recipient) {
        assertEquals(Optional.of(new CheckedCommands.Match(prefix + " ", text, recipient)), commands.find(line, NAMES));
    }

    @Test
    void keepsTheSpacesOfTheOriginal() {
        CheckedCommands.Match match = commands.find("/msg  Notch   hello  you ", NAMES).orElseThrow();

        assertEquals("/msg  Notch   ", match.prefix());
        assertEquals("hello  you ", match.text());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/msg", "/msg ", "/msg Notch", "/msg Notch ", "/home example.com", "/mail read 2", "/mail clear",
            "/message-of-the-day a b", "/", "/ msg Notch hello", "/admin mute Notch example.com"})
    void leavesEverythingElseAlone(String line) {
        assertEquals(Optional.empty(), commands.find(line, NAMES));
    }

    @Test
    void ownCommandsCanBeAdded() {
        CheckedCommands own = new CheckedCommands(List.of("/shout <text>", "party chat <party> <text>"));

        assertEquals("hello all", own.find("/shout hello all", NAMES).orElseThrow().text());
        assertEquals("hi", own.find("/party chat blue hi", NAMES).orElseThrow().text());
        assertEquals(Optional.empty(), own.find("/party kick blue hi", NAMES));
        assertEquals(Optional.empty(), own.find("/msg Notch hello", NAMES));
    }

    @Test
    void saysWhatIsWrongWithALine() {
        assertEquals(Optional.empty(), CheckedCommands.problem(CheckedCommands.DEFAULTS));
        for (String wrong : List.of("msg", "msg <player>", "<text>", "", "msg <text> <player>")) {
            assertTrue(CheckedCommands.problem(List.of("me <text>", wrong)).orElseThrow().contains("'" + wrong + "'"), wrong);
        }
    }
}
