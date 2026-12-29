package dev.universaladmin.modules.backups;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class BackupTimesTest {

    @Test
    void anAgeLeavesOutWhatDoesNotMatterAnyMore() {
        assertEquals("45s", BackupTimes.age(Duration.ofSeconds(45)));
        assertEquals("3h 2m", BackupTimes.age(Duration.ofSeconds(3 * 3600 + 2 * 60 + 59)));
        assertEquals("2d 4h", BackupTimes.age(Duration.ofSeconds(2 * 86400 + 4 * 3600 + 1234)));
    }

    @Test
    void aClockThatRunsBehindDoesNotMakeItNegative() {
        assertEquals(BackupTimes.age(Duration.ZERO), BackupTimes.age(Duration.ofSeconds(-90)));
    }
}
