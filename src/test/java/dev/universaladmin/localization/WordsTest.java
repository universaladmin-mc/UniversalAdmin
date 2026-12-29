package dev.universaladmin.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class WordsTest {

    private final Words words = new Words(RealMessages.load("en_US"));

    @Test
    void theTwoLargestUnitsAndSecondsOnlyWhenItIsClose() {
        assertEquals("45 s", words.duration(Duration.ofSeconds(45)));
        assertEquals("5 min 30 s", words.duration(Duration.ofSeconds(330)));
        assertEquals("15 min", words.duration(Duration.ofMinutes(15)));
        assertEquals("3 h 12 min", words.duration(Duration.ofMinutes(192)));
        assertEquals("6 d 1 h", words.duration(Duration.ofHours(145)));
        assertEquals("2 Std.", LocaleScope.call("de_DE", () -> words.duration(Duration.ofHours(2))));
        // A countdown begins a moment after the mark - it still is a minute.
        assertEquals("1 min", words.duration(Duration.ofMillis(59_800)));
    }

    @Test
    void enumerations() {
        assertEquals("", words.list(List.of()));
        assertEquals("a", words.list(List.of("a")));
        assertEquals("a and b", words.list(List.of("a", "b")));
        assertEquals("a, b und c", LocaleScope.call("de_DE", () -> words.list(List.of("a", "b", "c"))));
    }
}
