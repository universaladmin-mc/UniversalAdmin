package dev.universaladmin.localization;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

/** The message service over the shipped language files, for tests that care about the actual texts. */
public final class RealMessages {

    private RealMessages() {
    }

    /** With {@code language} as the server's language and one language per player switched on. */
    public static MessageService load(String language) {
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(any())).thenReturn(null);
        when(settings.get(CoreSettings.LANGUAGE)).thenReturn(language);
        when(settings.get(CoreSettings.PER_PLAYER_LANGUAGE)).thenReturn(true);
        return new YamlLocaleMessageService(Path.of("build", "no-overrides"), RealMessages::open, List.of("en_US", "de_DE"),
                settings, Logger.getLogger("RealMessages"));
    }

    private static InputStream open(String resource) {
        try {
            return Files.newInputStream(Path.of("src/main/resources", resource));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
