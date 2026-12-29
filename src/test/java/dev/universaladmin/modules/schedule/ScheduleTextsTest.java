package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.YamlLocaleMessageService;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.Difficulty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The words people read, from the real language files. */
class ScheduleTextsTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    @TempDir
    private Path langDirectory;
    private ScheduleTexts texts;

    @BeforeEach
    void setUp() {
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(CoreSettings.LANGUAGE)).thenReturn("en_US");
        MessageService messages = new YamlLocaleMessageService(langDirectory,
                name -> ScheduleTextsTest.class.getClassLoader().getResourceAsStream(name), List.of("en_US", "de_DE"), settings,
                Logger.getLogger("test"));
        texts = new ScheduleTexts(messages, () -> "en_US");
    }

    @Test
    void plansInWords() {
        assertPlan("every minute", "jede Minute", new SchedulePlan.Every(1));
        assertPlan("every 90 minutes", "alle 90 Minuten", new SchedulePlan.Every(90));
        assertPlan("every 2 hours", "alle 2 Stunden", new SchedulePlan.Every(120));
        assertPlan("every day at 04:00 and 16:00", "jeden Tag um 04:00 und 16:00", new SchedulePlan.Daily(times("16:00", "04:00")));
        assertPlan("Monday to Friday at 04:00", "Montag bis Freitag um 04:00",
                new SchedulePlan.Weekly(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), times("04:00")));
        assertPlan("every Saturday at 20:00", "jeden Samstag um 20:00",
                new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.SATURDAY), times("20:00")));
        assertPlan("Mon, Wed and Fri at 04:00", "Mo, Mi und Fr um 04:00",
                new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), times("04:00")));
        assertPlan("every day at 04:00", "jeden Tag um 04:00", new SchedulePlan.Weekly(EnumSet.allOf(DayOfWeek.class), times("04:00")));
    }

    @Test
    void durationsAndMoments() {
        assertEquals("45 s", texts.duration(Duration.ofSeconds(45)));
        assertEquals("5 min 30 s", texts.duration(Duration.ofSeconds(330)));
        assertEquals("15 min", texts.duration(Duration.ofMinutes(15)));
        assertEquals("3 h 12 min", texts.duration(Duration.ofMinutes(192)));
        assertEquals("6 d 1 h", texts.duration(Duration.ofHours(145)));
        // A countdown begins a moment after the mark - it still is a minute.
        assertEquals("1 min", texts.duration(Duration.ofMillis(59_800)));

        Instant now = berlin("2026-06-10T23:30");
        assertEquals("today at 23:59", texts.moment(berlin("2026-06-10T23:59"), now, BERLIN));
        assertEquals("tomorrow at 00:05", texts.moment(berlin("2026-06-11T00:05"), now, BERLIN));
        assertEquals("yesterday at 04:00", texts.moment(berlin("2026-06-09T04:00"), now, BERLIN));
    }

    @Test
    void whatATaskDoes() {
        TaskAction night = new TaskAction.WorldSettings(null, 13000L, TaskAction.Weather.RAIN, Difficulty.HARD);

        assertEquals("World: time night, weather rain, difficulty Hard (all worlds)", texts.action(night));
        assertEquals("Welt: Tageszeit Nacht, Wetter Regen, Schwierigkeit Schwer (alle Welten)",
                LocaleScope.call("de_DE", () -> texts.action(night)));
        assertEquals("Restart, with warnings 15 min, 1 min and 10 s before",
                texts.action(new TaskAction.Shutdown(true, List.of(900, 60, 10))));
        assertEquals("Stop the server without a warning", texts.action(new TaskAction.Shutdown(false, List.of())));
    }

    private void assertPlan(String english, String german, SchedulePlan plan) {
        assertEquals(english, texts.plan(plan));
        assertEquals(german, LocaleScope.call("de_DE", () -> texts.plan(plan)));
    }

    private static List<LocalTime> times(String... times) {
        return java.util.Arrays.stream(times).map(LocalTime::parse).toList();
    }

    private static Instant berlin(String local) {
        return LocalDateTime.parse(local).atZone(BERLIN).toInstant();
    }
}
