package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DoctorTextsTest {

    private final MessageService messages = RealMessages.load("de_DE");

    private static DoctorLine own(HealthResult result) {
        return new DoctorLine(Key.core("network"), MessageKey.of("doctor.name.network"), result, true);
    }

    private static DoctorLine extension(HealthResult result) {
        return new DoctorLine(Key.of("example", "bot"), MessageKey.of("example.name"), result, false);
    }

    @Test
    void theViewerReadsTheirLanguageAndTheReportIsEnglish() {
        DoctorLine line = own(HealthResult.warn("doctor.network.silent", PrivateText.of("survival"), "2h"));

        assertEquals("Netzwerk", DoctorTexts.forViewer(messages).name(line));
        assertTrue(DoctorTexts.forViewer(messages).text(line).startsWith("survival hat sich seit 2h nicht gemeldet."));
        assertTrue(LocaleScope.call("en_US", () -> DoctorTexts.forViewer(messages).text(line)).startsWith("survival has not"));

        String report = DoctorTexts.forReport(messages).text(line);
        assertTrue(report.startsWith("(not shown) has not been in touch for 2h."), report);
        assertEquals("Network", DoctorTexts.forReport(messages).name(line));
    }

    @Test
    void anArgumentThatIsAKeyIsTranslated() {
        DoctorLine line = own(HealthResult.ok("doctor.disk.ok", "48 GB", MessageKey.of("doctor.disk.server-folder")));

        assertEquals("48 GB frei für den Serverordner", DoctorTexts.forViewer(messages).text(line));
        assertEquals("48 GB free for the server folder", DoctorTexts.forReport(messages).text(line));
    }

    /** A number is the id of an account just as well, so it takes a word of the extension's author. */
    @Test
    void ofAnExtensionsArgumentsOnlyTranslatedTextsAndHarmlessOnesLeaveTheServer() {
        messages.registerDefaults("en_US", Map.of("example.name", "Bot", "example.bot", "{0} / {1} / {2} / {3} / {4}",
                "example.channel", "the channel"));
        DoctorLine line = extension(HealthResult.warn("example.bot", "s3cr3t", 4711, MessageKey.of("example.channel"),
                HealthResult.harmless("5.6.1"), HealthResult.harmless(MessageKey.of("example.channel"))));

        assertEquals("s3cr3t / 4711 / the channel / 5.6.1 / the channel",
                DoctorTexts.forViewer(messages).text(line).replace(",", "").replace("4.711", "4711"));
        assertEquals("(not shown) / (not shown) / the channel / 5.6.1 / the channel", DoctorTexts.forReport(messages).text(line));
    }

    /** {@code HealthResult.fail} takes any text, so the finished sentence is the easiest thing to pass. */
    @Test
    void aSentenceInsteadOfAKeyStaysOnTheServer() {
        messages.registerDefaults("en_US", Map.of("example.name", "Bot", "example.bot", "Cannot reach {0}"));
        String sentence = "Login to 203.0.113.7 failed: bad token abc";
        DoctorLine line = extension(HealthResult.fail(sentence));

        assertTrue(DoctorTexts.forViewer(messages).text(line).contains(sentence), "the owner sees what their extension says");
        assertEquals("(not shown)", DoctorTexts.forReport(messages).text(line));
        for (Object argument : List.of(MessageKey.of(sentence), HealthResult.harmless(MessageKey.of(sentence)))) {
            assertEquals("Cannot reach (not shown)",
                    DoctorTexts.forReport(messages).text(extension(HealthResult.fail("example.bot", argument))));
        }
        assertEquals("(not shown)", DoctorTexts.forReport(messages).name(new DoctorLine(Key.of("example", "bot"),
                MessageKey.of("203.0.113.7"), HealthResult.ok("example.bot", 1), false)));
    }

    /** The key alone would be there, too - with the wrong words around it, but all of them ours. */
    @Test
    void textsInsideATextAreInTheLanguageOfTheReader() {
        DoctorLine line = own(HealthResult.fail("doctor.modules.needs-failed", new Words.Name(MessageKey.of("menu.core.chat.name"), "x"),
                new Words.Many(List.of(new Words.Name(MessageKey.of("menu.core.worlds.name"), "x"),
                        new Words.Name(MessageKey.of("menu.example.bot.name"), "Discord bot")))));

        assertTrue(DoctorTexts.forViewer(messages).text(line).startsWith("Chat ist nicht gestartet, weil es Welten, Discord bot braucht"),
                DoctorTexts.forViewer(messages).text(line));
        assertTrue(DoctorTexts.forReport(messages).text(line).startsWith("Chat did not start because it needs Worlds, Discord bot"),
                DoctorTexts.forReport(messages).text(line));
    }

    @Test
    void colourTagsInAnArgumentAreOnlyText() {
        messages.registerDefaults("en_US", Map.of("example.bot", "<red>Bot {0}"));

        assertEquals("Bot <click:run_command:/op me>x</click>", DoctorTexts.forViewer(messages)
                .text(extension(HealthResult.warn("example.bot", "<click:run_command:/op me>x</click>"))));
    }

    @Test
    void anExtensionThatBreaksItsOwnLineBreaksNothingElse() {
        Object broken = new Object() {
            @Override
            public String toString() {
                throw new IllegalStateException("no");
            }
        };
        messages.registerDefaults("en_US", Map.of("example.bot", "Bot {0}", "example.half", "Bot {0"));

        assertTrue(DoctorTexts.forViewer(messages).text(extension(HealthResult.warn("example.bot", broken)))
                .contains("IllegalStateException"));
        assertFalse(DoctorTexts.forViewer(messages).text(extension(HealthResult.warn("example.half", "x"))).isBlank());
        assertTrue(DoctorTexts.forViewer(messages).text(extension(HealthResult.warn("example.bot", (Object) null))).contains("null"));
    }

    @Test
    void aTextOfAnyLengthStaysALine() {
        messages.registerDefaults("en_US", Map.of("example.bot", "{0}"));

        assertTrue(DoctorTexts.forViewer(messages).text(extension(HealthResult.warn("example.bot", "x\ny ".repeat(5000)))).length() < 600);
    }

    @Test
    void linesAreBrokenBetweenWords() {
        assertEquals(List.of("one two", "three", "averylongword", "four"), DoctorTexts.wrap("one two three averylongword four", 7));
        assertEquals(List.of(""), DoctorTexts.wrap("", 7));
    }
}
