package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReasonPresetsTest {

    @Test
    void withoutAListOfItsOwnAServerGetsTheOneOfItsLanguage() {
        assertEquals(List.of("Beleidigung", "Spam", "Cheating", "Griefing", "Werbung", "Bugs ausgenutzt"), offered("de_DE", List.of()));
        assertEquals("Insults", offered("en_US", List.of()).getFirst());
    }

    /** Every config.yml before 2.5 has the English list in it - nobody chose it. */
    @Test
    void theFormerDefaultIsNoListOfItsOwn() {
        assertEquals("Beleidigung", offered("de_DE", ReasonPresets.FORMER_DEFAULT).getFirst());
    }

    @Test
    void aListInTheConfigWins() {
        assertEquals(List.of("X-Ray", "Spam"), offered("de_DE", List.of("X-Ray", " ", "Spam")));
    }

    private static List<String> offered(String language, List<String> configured) {
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(ModerationSettings.REASON_PRESETS)).thenReturn(configured);
        return ReasonPresets.offered(settings, RealMessages.load(language));
    }
}
