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

    @Test
    void ofAnExtensionsArgumentsOnlyNumbersAndTranslatedTextsLeaveTheServer() {
        messages.registerDefaults("en_US", Map.of("example.name", "Bot", "example.bot", "{0} / {1} / {2} / {3}",
                "example.channel", "the channel"));
        DoctorLine line = extension(HealthResult.warn("example.bot", "s3cr3t", 7, MessageKey.of("example.channel"),
                new StringBuilder("t0ken")));

        assertEquals("s3cr3t / 7 / the channel / t0ken", DoctorTexts.forViewer(messages).text(line));
        assertEquals("(not shown) / 7 / the channel / (not shown)", DoctorTexts.forReport(messages).text(line));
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
