package dev.universaladmin.localization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class DatesTest {

    private final Instant christmas = LocalDateTime.of(2026, 12, 24, 18, 30).atZone(ZoneId.systemDefault()).toInstant();

    @Test
    void aDateIsWrittenTheWayItsReadersWriteIt() {
        assertEquals("24.12.2026 18:30", Dates.dateTime(RealMessages.load("de_DE"), christmas));
        assertEquals("24.12.2026", Dates.date(RealMessages.load("de_DE"), christmas));
        assertEquals("2026-12-24 18:30", Dates.dateTime(RealMessages.load("en_US"), christmas));
    }

    @Test
    void aBrokenPatternInTheOwnersLanguageFileDoesNotBreakThePage() {
        MessageService messages = mock(MessageService.class);
        when(messages.get(any(MessageKey.class))).thenReturn("Tag bla {");

        assertEquals("2026-12-24 18:30", Dates.dateTime(messages, christmas));
    }
}
