package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The words people read, from the real language files. */
class ScheduleTextsTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    /** A dot in the middle of a word. */
    private static final Pattern ADDRESS = Pattern.compile("[\\w-]\\.[a-z]{2}");

    private static final Logger LOGGER = Logger.getLogger("schedule-texts-test");

    static {
        // One test has a broken kind on purpose.
        LOGGER.setLevel(Level.OFF);
    }

    private final TaskKindRegistry registry = new TaskKindRegistry();
    private final Kinds kinds = new Kinds(registry, LOGGER);
    private final ScheduleTexts texts = new ScheduleTexts(RealMessages.load("en_US"), kinds, () -> "en_US");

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

    /** Most people create a ready-made task as it is - an invite to somebody else's Discord would go to every player. */
    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void readyMadeTextsNameNoAddress(String locale) throws IOException {
        ConfigurationSection suggestions;
        try (InputStream file = getClass().getResourceAsStream("/lang/" + locale + ".yml")) {
            suggestions = YamlConfiguration.loadConfiguration(new InputStreamReader(file, StandardCharsets.UTF_8))
                    .getConfigurationSection("schedule.suggestion");
        }
        List<String> written = suggestions.getKeys(true).stream().filter(suggestions::isString).map(suggestions::getString).toList();
        assertTrue(written.size() >= 9, written::toString);
        assertEquals(List.of(), written.stream().filter(text -> ADDRESS.matcher(text).find()).toList());
    }

    @Test
    void moments() {
        Instant now = berlin("2026-06-10T23:30");
        assertEquals("today at 23:59", texts.moment(berlin("2026-06-10T23:59"), now, BERLIN));
        assertEquals("tomorrow at 00:05", texts.moment(berlin("2026-06-11T00:05"), now, BERLIN));
        assertEquals("yesterday at 04:00", texts.moment(berlin("2026-06-09T04:00"), now, BERLIN));
    }

    @Test
    void whatATaskDoesEvenIfNobodyCanDoItAnyMore() {
        ScheduledTask backup = new ScheduledTask(1, "Backup", null, true, new SchedulePlan.Every(60), Key.of("backup", "world"),
                TaskOptions.NONE, "Admin", Instant.EPOCH, Instant.EPOCH);
        assertEquals("backup:world", texts.kind(backup.kind()));
        assertEquals("Not available here (backup:world)", texts.summary(backup));

        TaskKind kind = mock(TaskKind.class);
        when(kind.id()).thenReturn(backup.kind());
        when(kind.name()).thenReturn(MessageKey.of("server.task.restart.name"));
        when(kind.summary(backup.options())).thenReturn("Back up the world");
        registry.register(kind);

        assertEquals("Neustart", LocaleScope.call("de_DE", () -> texts.kind(backup.kind())));
        assertEquals("Back up the world", texts.summary(backup));
    }

    /** One broken extension must not empty the list of tasks. */
    @Test
    void aKindThatFailsToDescribeATaskIsNamedInstead() {
        TaskKind broken = mock(TaskKind.class);
        when(broken.id()).thenReturn(Key.of("backup", "world"));
        when(broken.name()).thenReturn(MessageKey.of("server.task.restart.name"));
        when(broken.summary(TaskOptions.NONE)).thenThrow(new NoSuchMethodError("built for another version"));
        when(broken.details(TaskOptions.NONE)).thenThrow(new IllegalStateException());
        registry.register(broken);
        ScheduledTask task = new ScheduledTask(1, "Backup", null, true, new SchedulePlan.Every(60), broken.id(), TaskOptions.NONE,
                "Admin", Instant.EPOCH, Instant.EPOCH);

        assertEquals("Restart", texts.summary(task));
        assertEquals(List.of(), texts.details(task));
    }

    private void assertPlan(String english, String german, SchedulePlan plan) {
        assertEquals(english, texts.plan(plan));
        assertEquals(german, LocaleScope.call("de_DE", () -> texts.plan(plan)));
    }

    private static List<LocalTime> times(String... times) {
        return Arrays.stream(times).map(LocalTime::parse).toList();
    }

    private static Instant berlin(String local) {
        return LocalDateTime.parse(local).atZone(BERLIN).toInstant();
    }
}
