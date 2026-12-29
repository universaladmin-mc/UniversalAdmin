package dev.universaladmin.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class DurationsTest {

    private final MessageService english = RealMessages.load("en_US");
    private final MessageService german = RealMessages.load("de_DE");

    @Test
    void oneOfSomethingIsNotSeveral() {
        assertEquals("1 day", Durations.written(english, Duration.ofDays(1)));
        assertEquals("30 minutes", Durations.written(english, Duration.ofMinutes(30)));
        assertEquals("1 day 12 hours", Durations.written(english, Duration.ofHours(36)));
        assertEquals("1 Stunde", Durations.written(german, Duration.ofHours(1)));
        assertEquals("7 Tage", Durations.written(german, Duration.ofDays(7)));
        assertEquals("1 Tag 1 Minute 1 Sekunde", Durations.written(german, Duration.ofSeconds(86461)));
        assertEquals("0 Sekunden", Durations.written(german, Duration.ZERO));
    }

    /** A ban of seven days has 6 days, 23 hours, 59 minutes and 59 seconds left as soon as it is there. */
    @Test
    void whatIsLeftStartsWithWhatWasGiven() {
        assertEquals("7 days", Durations.left(english, Duration.ofDays(7).minusMillis(300)));
        assertEquals("2 days 6 hours", Durations.left(english, Duration.ofDays(2).plusHours(6).plusMinutes(12)));
        assertEquals("5 seconds", Durations.left(english, Duration.ofMillis(4200)));
        assertEquals("0 seconds", Durations.left(english, Duration.ofSeconds(-3)));
    }

    @Test
    void briefWhereThereIsLittleRoom() {
        assertEquals("2d 6h", Durations.brief(english, Duration.ofDays(2).plusHours(6).plusMinutes(12)));
        assertEquals("45 Min", Durations.brief(german, Duration.ofMinutes(45)));
    }
}
