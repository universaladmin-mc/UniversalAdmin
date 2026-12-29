package dev.universaladmin.proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BanScreenTest {

    private final BanScreen screen = new BanScreen("Banned: <reason>", "Banned: <reason> until <expires> (<remaining>)",
            "No reason", "", "", "yyyy-MM-dd", log());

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
            BanScreen broken = new BanScreen("p", "until <expires>", "none", "", "", pattern, log());
            String text = plain(broken.render(new BanLookup.Ban(7, "x", Instant.now().plusSeconds(60)), Instant.now()));
            assertTrue(text.matches("until (\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d)?"), text);
            assertEquals(pattern.isEmpty() ? 0 : 1, WARNINGS.size());
        }
    }

    @Test
    void oldColourCodesStillShowABanScreen() {
        BanScreen legacy = new BanScreen("\u00a7cBanned: <reason>", "t", "none", "", "", "yyyy", log());
        assertEquals("&cBanned: x", plain(legacy.render(new BanLookup.Ban(7, "x", null), Instant.now())));
    }

    private static String plain(net.kyori.adventure.text.Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void theReasonIsInsertedAsPlainText() {
        // A reason must never be able to add formatting or click events.
        String text = plain(screen.render(new BanLookup.Ban(7, "<red>x <click:run_command:/op me>y", null), Instant.now()));
        assertEquals("Banned: <red>x <click:run_command:/op me>y", text);
    }

    @Test
    void aMissingReasonUsesTheConfiguredText() {
        assertEquals("Banned: No reason", plain(screen.render(new BanLookup.Ban(7, " ", null), Instant.now())));
    }

    @Test
    void theNumberAndTheOwnersLineComeBehindTheText() {
        BanScreen own = new BanScreen("<red>Banned: <reason>", "Until <expires>, see <number>", "none", "\n<gray>Ban #<number>",
                "<gray>Appeal: <white>https://example.com", "yyyy", log());
        Instant now = Instant.parse("2026-10-19T12:00:00Z");

        assertEquals("Banned: x\nBan #1234\nAppeal: https://example.com", plain(own.render(new BanLookup.Ban(1234, "x", null), now)));
        assertEquals("Until 2027, see 1234\nBan #1234\nAppeal: https://example.com",
                plain(own.render(new BanLookup.Ban(1234, "x", now.plus(Duration.ofDays(200))), now)));
    }

    /** What an owner gets who has the config.yml of an older version: the number, and nothing else new. */
    @Test
    void aConfigFromBeforeShowsTheNumberOnly(@TempDir Path folder) throws IOException {
        Files.writeString(folder.resolve("config.yml"), "messages:\n  banned-permanent: \"Gone: <reason>\"\n");
        ProxySettings settings = ProxySettings.load(folder);
        BanScreen screen = new BanScreen(settings.bannedPermanent(), settings.bannedTemporary(), settings.noReason(),
                settings.banNumber(), settings.extraLine(), settings.datePattern(), log());

        assertEquals("Gone: x\nBan #12", plain(screen.render(new BanLookup.Ban(12, "x", null), Instant.now())));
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
