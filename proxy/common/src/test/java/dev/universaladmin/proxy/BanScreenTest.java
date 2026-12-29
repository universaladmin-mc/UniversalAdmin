package dev.universaladmin.proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class BanScreenTest {

    private final BanScreen screen = new BanScreen("Banned: <reason>", "Banned: <reason> until <expires> (<remaining>)",
            "No reason", "yyyy-MM-dd", log());

    private static final List<String> WARNINGS = new ArrayList<>();

    private static ProxyLog log() {
        return new ProxyLog() {
            @Override
            public void info(String message) {
            }

            @Override
            public void warn(String message) {
                WARNINGS.add(message);
            }
        };
    }

    /** It used to end the plugin's start, with every check off. */
    @Test
    void anInvalidDatePatternFallsBackToTheDefault() {
        for (String pattern : List.of("dd.MM.yyyy bbbbb", "{", "")) {
            WARNINGS.clear();
            BanScreen broken = new BanScreen("p", "until <expires>", "none", pattern, log());
            String text = plain(broken.render(new BanLookup.Ban("x", Instant.now().plusSeconds(60)), Instant.now()));
            assertTrue(text.matches("until (\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d)?"), text);
            assertEquals(pattern.isEmpty() ? 0 : 1, WARNINGS.size());
        }
    }

    @Test
    void oldColourCodesStillShowABanScreen() {
        BanScreen legacy = new BanScreen("\u00a7cBanned: <reason>", "t", "none", "yyyy", log());
        assertEquals("&cBanned: x", plain(legacy.render(new BanLookup.Ban("x", null), Instant.now())));
    }

    private static String plain(net.kyori.adventure.text.Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void theReasonIsInsertedAsPlainText() {
        // A reason must never be able to add formatting or click events.
        String text = plain(screen.render(new BanLookup.Ban("<red>x <click:run_command:/op me>y", null), Instant.now()));
        assertEquals("Banned: <red>x <click:run_command:/op me>y", text);
    }

    @Test
    void aMissingReasonUsesTheConfiguredText() {
        assertEquals("Banned: No reason", plain(screen.render(new BanLookup.Ban(" ", null), Instant.now())));
    }

    @Test
    void remainingTimeIsShortAndReadable() {
        assertEquals("2d 3h", BanScreen.remaining(Duration.ofHours(51)));
        assertEquals("1h 30m", BanScreen.remaining(Duration.ofMinutes(90)));
        assertEquals("45m", BanScreen.remaining(Duration.ofMinutes(45)));
        assertEquals("30s", BanScreen.remaining(Duration.ofSeconds(30)));
        assertEquals("1s", BanScreen.remaining(Duration.ZERO));
    }
}
