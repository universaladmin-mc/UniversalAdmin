package dev.universaladmin.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Each player gets UniversalAdmin in the language of their game - when it has texts in it. */
class PerPlayerLanguageTest {

    @TempDir
    Path langDir;

    private final SettingsService settings = mock(SettingsService.class);

    private YamlLocaleMessageService service() {
        when(settings.get(CoreSettings.LANGUAGE)).thenReturn("en_US");
        when(settings.get(CoreSettings.PER_PLAYER_LANGUAGE)).thenReturn(true);
        YamlLocaleMessageService service = new YamlLocaleMessageService(langDir, settings, Logger.getLogger("test"));
        service.registerDefaults("en_US", Map.of("hello", "Hello {0}", "only.english", "Only English"));
        service.registerDefaults("de_DE", Map.of("hello", "Hallo {0}"));
        return service;
    }

    private static Player playing(Locale locale) {
        Player player = mock(Player.class);
        when(player.locale()).thenReturn(locale);
        return player;
    }

    @Test
    void theScopeChoosesTheLanguageAndAMissingTextFallsBackToTheServers() {
        YamlLocaleMessageService messages = service();

        assertEquals("Hello Notch", messages.get(MessageKey.of("hello"), "Notch"));
        LocaleScope.run("de_DE", () -> {
            assertEquals("Hallo Notch", messages.get(MessageKey.of("hello"), "Notch"));
            assertEquals("Only English", messages.get(MessageKey.of("only.english")));
        });
        assertEquals("Hello Notch", messages.get(MessageKey.of("hello"), "Notch"));
    }

    @Test
    void theGamesLanguageMapsToOneUniversalAdminHas() {
        YamlLocaleMessageService messages = service();

        assertEquals("de_DE", messages.localeOf(playing(Locale.GERMANY)));
        assertEquals("de_DE", messages.localeOf(playing(Locale.of("de", "AT"))));
        assertEquals("en_US", messages.localeOf(playing(Locale.UK)));
        assertNull(messages.localeOf(playing(Locale.FRANCE)));
        assertEquals("Hallo Notch", messages.get(playing(Locale.of("de", "CH")), MessageKey.of("hello"), "Notch"));
    }

    @Test
    void switchedOffEveryoneGetsTheServersLanguage() {
        YamlLocaleMessageService messages = service();
        when(settings.get(CoreSettings.PER_PLAYER_LANGUAGE)).thenReturn(false);

        assertNull(messages.localeOf(playing(Locale.GERMANY)));
        assertEquals("Hello Notch", messages.get(playing(Locale.GERMANY), MessageKey.of("hello"), "Notch"));
    }

    @Test
    void aWrappedTaskKeepsItsLanguageOnAnotherThread() throws Exception {
        AtomicReference<String> seen = new AtomicReference<>("none");
        Runnable task = LocaleScope.call("de_DE", () -> LocaleScope.wrap(() -> seen.set(LocaleScope.current())));

        CompletableFuture.runAsync(task).get();

        assertEquals("de_DE", seen.get());
        assertNull(LocaleScope.current());
    }
}
