package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ScheduleInputTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "04:00|04:00", "4:00|04:00", "4|04:00", "16.30|16:30", "16 Uhr|16:00", "4 pm|16:00", "12am|00:00", "12:15 PM|12:15", "24:00|00:00",
    })
    void oneTime(String typed, String time) {
        assertEquals(Optional.of(List.of(LocalTime.parse(time))), ScheduleInput.times(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"4:00, 16:00", "4:00 16:00", "4:00;16:00", "4:00 und 16:00 Uhr", "4 am and 4 pm"})
    void severalTimes(String typed) {
        assertEquals(Optional.of(List.of(LocalTime.of(4, 0), LocalTime.of(16, 0))), ScheduleInput.times(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "25:00", "04:60", "0400", "four", "4:00 tomorrow", "13 pm", "-4:00"})
    void notATime(String typed) {
        assertTrue(ScheduleInput.times(typed).isEmpty());
    }

    @Test
    void dates() {
        LocalDate silvester = LocalDate.of(2026, 12, 31);
        assertEquals(Optional.of(silvester), ScheduleInput.date("2026-12-31"));
        assertEquals(Optional.of(silvester), ScheduleInput.date(" 31.12.2026 "));
        assertEquals(Optional.of(LocalDate.of(2027, 2, 1)), ScheduleInput.date("1.2.2027"));
        assertTrue(ScheduleInput.date("30.02.2027").isEmpty());
        assertTrue(ScheduleInput.date("soon").isEmpty());
        assertEquals("31.12.2026", ScheduleInput.format(silvester, Locale.GERMANY));
        assertEquals("2026-12-31", ScheduleInput.format(silvester, Locale.US));
    }

    @Test
    void warnings() {
        assertEquals(Optional.of(List.of(900, 300, 60, 10)), ScheduleInput.warnings("15m, 5m, 1m, 10s"));
        assertEquals(Optional.of(List.of(900, 60)), ScheduleInput.warnings("15 min 1 Minute"));
        assertEquals(Optional.of(List.of(3600, 30)), ScheduleInput.warnings("1 Std, 30 Sek"));
        assertEquals(Optional.of(List.of()), ScheduleInput.warnings("  "));
        // Minutes or seconds? Better ask than guess.
        assertTrue(ScheduleInput.warnings("15, 5, 1").isEmpty());
        assertTrue(ScheduleInput.warnings("7h").isEmpty());
        assertTrue(ScheduleInput.warnings("0s").isEmpty());
        assertTrue(ScheduleInput.warnings("5 months").isEmpty());
    }

    @Test
    void warningsAreEditedAsTheyWereTyped() {
        assertEquals("1h, 15m, 90s, 10s", ScheduleInput.formatWarnings(List.of(3600, 900, 90, 10)));
        assertEquals(Optional.of(List.of(3600, 900, 90, 10)), ScheduleInput.warnings("1h, 15m, 90s, 10s"));
    }

    @Test
    void linesThatSaySomething() {
        assertEquals(List.of("one", "two"), ScheduleInput.lines("  one \n\n   \r\ntwo"));
    }
}
