package dev.universaladmin.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YamlLocaleMessageServiceTest {

    @Test
    void resolvesFromTheActiveLocale(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "greeting: \"Hello, {0}!\"");
        writeLangFile(langDir, "de_DE.yml", "greeting: \"Hallo, {0}!\"");
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("de_DE"), Logger.getLogger("test"));

        assertEquals("Hallo, Welt!", service.get(MessageKey.of("greeting"), "Welt"));
    }

    @Test
    void fallsBackToEnUsWhenTheKeyIsMissingInTheActiveLocale(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "only-in-english: \"English only\"");
        writeLangFile(langDir, "de_DE.yml", "some-other-key: \"...\"");
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("de_DE"), Logger.getLogger("test"));

        assertEquals("English only", service.get(MessageKey.of("only-in-english")));
    }

    @Test
    void showsAVisibleMarkerAndLogsOnlyOnceWhenTheKeyIsMissingEverywhere(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "greeting: \"Hello!\"");
        Logger logger = Logger.getLogger("YamlLocaleMessageServiceTest-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        List<LogRecord> records = new ArrayList<>();
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("en_US"), logger);

        String first = service.get(MessageKey.of("totally.missing"));
        String second = service.get(MessageKey.of("totally.missing"));

        assertEquals("[missing: totally.missing]", first);
        assertEquals(first, second);
        assertEquals(1, records.size());
    }

    @Test
    void substitutesParametersIntoTheResolvedTemplate(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "summary: \"{0} has {1} new messages.\"");
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("en_US"), Logger.getLogger("test"));

        assertEquals("Steve has 3 new messages.", service.get(MessageKey.of("summary"), "Steve", 3));
    }

    @Test
    void fallsBackToTheBundledCopyOfTheSameLocaleForKeysMissingFromTheOverrideFile(@TempDir Path langDir) throws IOException {
        // The data-folder copy is written once and never updated - a key
        // added in a later version must still resolve from the jar's copy.
        writeLangFile(langDir, "de_DE.yml", "old-key: \"Alt (angepasst)\"");
        YamlLocaleMessageService service = new YamlLocaleMessageService(langDir,
                bundled(Map.of("lang/de_DE.yml", "old-key: \"Alt\"\nnew-key: \"Neu\"")),
                List.of("de_DE"), settingsWithLocale("de_DE"), Logger.getLogger("test"));

        assertEquals("Alt (angepasst)", service.get(MessageKey.of("old-key")));
        assertEquals("Neu", service.get(MessageKey.of("new-key")));
    }

    @Test
    void prefersTheActiveLocaleOverTheEnglishFallbackAcrossLayers(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "greeting: \"Hello (override)\"");
        YamlLocaleMessageService service = new YamlLocaleMessageService(langDir,
                bundled(Map.of("lang/de_DE.yml", "greeting: \"Hallo\"", "lang/en_US.yml", "greeting: \"Hello\"")),
                List.of("en_US", "de_DE"), settingsWithLocale("de_DE"), Logger.getLogger("test"));

        assertEquals("Hallo", service.get(MessageKey.of("greeting")));
    }

    @Test
    void escapesMiniMessageTagsInStringArguments(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "reason: \"<red>Reason: {0}\"");
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("en_US"), Logger.getLogger("test"));

        String resolved = service.get(MessageKey.of("reason"), "<click:run_command:/op me>hi");

        assertEquals("<red>Reason: \\<click:run_command:/op me>hi", resolved);
        assertEquals("Reason: <click:run_command:/op me>hi",
                PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(resolved)));
    }

    /** "&lt;red>{0}&lt;/red> by {1}" with the reason {@code spam\}: the backslash escaped the closing tag. */
    @Test
    void anArgumentCannotTouchTheTagAfterIt(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "punished: \"<red>{0}</red> by {1}\"");
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("en_US"), Logger.getLogger("test"));

        for (String reason : List.of("spam\\", "spam\\\\\\", "C:\\temp", "\\")) {
            String shown = PlainTextComponentSerializer.plainText().serialize(
                    ComponentMessages.render(service.get(MessageKey.of("punished"), reason, "Mod")));
            org.junit.jupiter.api.Assertions.assertTrue(shown.endsWith(" by Mod") && !shown.contains("</red>"), shown);
        }
        assertEquals("spam\\ by Mod", PlainTextComponentSerializer.plainText().serialize(
                ComponentMessages.render(service.get(MessageKey.of("punished"), "spam\\", "Mod"))));
        assertEquals("&cx by Mod", PlainTextComponentSerializer.plainText().serialize(
                ComponentMessages.render(service.get(MessageKey.of("punished"), "\u00a7cx", "Mod"))));
    }

    /** A server owner's text with the old colour codes made every use of it throw - a kick message then kicked nobody. */
    @Test
    void oldColourCodesInATextAreColours() {
        assertEquals(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize("<red><bold>Closed</bold></red><gray> today"),
                ComponentMessages.render("\u00a7c\u00a7lClosed\u00a77 today").compact());
        assertEquals(net.kyori.adventure.text.Component.text("x", net.kyori.adventure.text.format.TextColor.color(0x12ab3f)),
                ComponentMessages.render("\u00a7x\u00a71\u00a72\u00a7a\u00a7b\u00a73\u00a7fx").compact());
    }

    /** "/admin unwarn 1,234" is not a number any more. */
    @Test
    void wholeNumbersHaveNoSeparatorsUnlessTheTextAsksForThem(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", """
                warned: "Warning #{0} of {1}, {2} points"
                formatted: "{0,number,#,##0} {1,choice,0#none|1#one|1<{1,number,integer} notes}"
                """);
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("en_US"), Logger.getLogger("test"));

        assertEquals("Warning #1234 of 5678901234, 7 points", service.get(MessageKey.of("warned"), 1234, 5_678_901_234L, (short) 7));
        String own = service.get(MessageKey.of("formatted"), 1234, 3);
        assertEquals("1234 3 notes", own.replaceAll("[.,\u00a0\u202f\u2019']", ""), own);
        assertEquals("1234 one", service.get(MessageKey.of("formatted"), 1234, 1).replaceAll("[.,\u00a0\u202f\u2019']", ""));
        org.junit.jupiter.api.Assertions.assertNotEquals("1234", own.split(" ")[0], "an explicit format still groups");
    }

    @Test
    void substitutesExplicitlyTrustedMarkupVerbatim(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "wrapper: \"[{0}]\"");
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("en_US"), Logger.getLogger("test"));

        assertEquals("[<green>ok</green>]", service.get(MessageKey.of("wrapper"), MessageService.markup("<green>ok</green>")));
    }

    @Test
    void registeredDefaultsAreOverriddenByTheServerOwnersFile(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "myext.title: \"Custom title\"");
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("en_US"), Logger.getLogger("test"));
        service.registerDefaults("en_US", Map.of("myext.title", "Default title", "myext.body", "Default body"));

        assertEquals("Custom title", service.get(MessageKey.of("myext.title")));
        assertEquals("Default body", service.get(MessageKey.of("myext.body")));
    }

    @Test
    void aBrokenOverrideFileIsSkippedInsteadOfFailingStartup(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "greeting: [unclosed");
        YamlLocaleMessageService service = new YamlLocaleMessageService(langDir,
                bundled(Map.of("lang/en_US.yml", "greeting: \"Hello\"")),
                List.of("en_US"), settingsWithLocale("en_US"), quietLogger());

        assertEquals("Hello", service.get(MessageKey.of("greeting")));
    }

    @Test
    void reloadPicksUpEditedOverrideFiles(@TempDir Path langDir) throws IOException {
        writeLangFile(langDir, "en_US.yml", "greeting: \"Hello\"");
        YamlLocaleMessageService service =
                new YamlLocaleMessageService(langDir, settingsWithLocale("en_US"), Logger.getLogger("test"));
        writeLangFile(langDir, "en_US.yml", "greeting: \"Howdy\"");

        service.reload();

        assertEquals("Howdy", service.get(MessageKey.of("greeting")));
    }

    private Function<String, InputStream> bundled(Map<String, String> resources) {
        return name -> resources.containsKey(name)
                ? new ByteArrayInputStream(resources.get(name).getBytes(StandardCharsets.UTF_8))
                : null;
    }

    private Logger quietLogger() {
        Logger logger = Logger.getLogger("YamlLocaleMessageServiceTest-quiet-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        return logger;
    }

    private SettingsService settingsWithLocale(String locale) {
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(CoreSettings.LANGUAGE)).thenReturn(locale);
        return settings;
    }

    private void writeLangFile(Path dir, String name, String content) throws IOException {
        Files.writeString(dir.resolve(name), content);
    }
}
