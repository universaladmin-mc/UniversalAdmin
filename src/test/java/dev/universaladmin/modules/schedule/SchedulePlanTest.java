package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SchedulePlanTest {

    @Test
    void everyPlanSurvivesBeingStored() {
        List<SchedulePlan> plans = List.of(
                new SchedulePlan.Every(1), new SchedulePlan.Every(1440),
                new SchedulePlan.Daily(List.of(LocalTime.of(4, 0), LocalTime.of(0, 5))),
                new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY), List.of(LocalTime.NOON)),
                new SchedulePlan.Once(LocalDateTime.parse("2026-12-31T23:59")),
                new SchedulePlan.Once(LocalDateTime.parse("2027-01-01T00:00")));

        for (SchedulePlan plan : plans) {
            assertEquals(plan, SchedulePlan.parse(plan.encode()));
        }
    }

    @Test
    void theStoredFormIsReadable() {
        assertEquals("every 30m", new SchedulePlan.Every(30).encode());
        assertEquals("daily 00:05,04:00", new SchedulePlan.Daily(List.of(LocalTime.of(4, 0), LocalTime.of(0, 5), LocalTime.of(4, 0))).encode());
        assertEquals("weekly mon,sun 12:00",
                new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY), List.of(LocalTime.NOON)).encode());
        assertEquals("once 2026-12-31T23:59", new SchedulePlan.Once(LocalDateTime.parse("2026-12-31T23:59:30")).encode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "every", "every 0m", "every 1441m", "daily", "daily 25:00", "weekly 04:00", "weekly foo 04:00", "cron * * *"})
    void anythingElseIsRefused(String encoded) {
        assertThrows(IllegalArgumentException.class, () -> SchedulePlan.parse(encoded));
    }

    @Test
    void theShortestGapReachesOverMidnight() {
        assertEquals(Duration.ofMinutes(45), new SchedulePlan.Every(45).shortestGap());
        assertEquals(Duration.ofDays(1), new SchedulePlan.Daily(List.of(LocalTime.of(4, 0))).shortestGap());
        assertEquals(Duration.ofMinutes(40),
                new SchedulePlan.Daily(List.of(LocalTime.of(0, 10), LocalTime.of(12, 0), LocalTime.of(23, 30))).shortestGap());
    }
}
