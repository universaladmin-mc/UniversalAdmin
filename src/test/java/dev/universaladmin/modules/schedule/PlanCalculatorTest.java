package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * In 2026 Germany changes its clocks on 29 March (02:00 becomes 03:00) and
 * on 25 October (03:00 becomes 02:00 again).
 */
class PlanCalculatorTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final ZoneId UTC = ZoneId.of("UTC");

    @Test
    void dailyIsTheNextOfItsTimes() {
        SchedulePlan plan = daily("04:00", "16:30");

        assertEquals(berlin("2026-06-10T04:00"), next(plan, berlin("2026-06-10T03:59")));
        assertEquals(berlin("2026-06-10T16:30"), next(plan, berlin("2026-06-10T04:00:01")));
        assertEquals(berlin("2026-06-11T04:00"), next(plan, berlin("2026-06-10T16:31")));
    }

    @Test
    void theNextRunIsStrictlyLater() {
        assertEquals(berlin("2026-06-11T04:00"), next(daily("04:00"), berlin("2026-06-10T04:00")));
        assertEquals(berlin("2026-06-10T12:05"), next(new SchedulePlan.Every(5), berlin("2026-06-10T12:00")));
    }

    @Test
    void theTimeOfDayIsTheOneOfTheZoneNotOfTheServer() {
        Instant evening = Instant.parse("2026-06-10T23:00:00Z");

        assertEquals(Instant.parse("2026-06-11T02:00:00Z"), next(daily("04:00"), evening));
        assertEquals(Instant.parse("2026-06-11T04:00:00Z"), PlanCalculator.next(daily("04:00"), evening, UTC).orElseThrow());
    }

    @Test
    void monthAndYearEnds() {
        assertEquals(berlin("2026-03-01T04:00"), next(daily("04:00"), berlin("2026-02-28T04:00")));
        assertEquals(berlin("2028-02-29T04:00"), next(daily("04:00"), berlin("2028-02-28T04:00")));
        assertEquals(berlin("2027-01-01T00:00"), next(daily("00:00"), berlin("2026-12-31T00:00")));
        assertEquals(berlin("2027-01-01T00:00"), next(new SchedulePlan.Every(30), berlin("2026-12-31T23:30")));
    }

    @Test
    void weekdaysAreASet() {
        SchedulePlan plan = new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), times("04:00", "20:00"));

        // 2026-06-12 is a Friday.
        assertEquals(berlin("2026-06-12T04:00"), next(plan, berlin("2026-06-10T12:00")));
        assertEquals(berlin("2026-06-12T20:00"), next(plan, berlin("2026-06-12T04:00")));
        assertEquals(berlin("2026-06-15T04:00"), next(plan, berlin("2026-06-12T20:00")));
    }

    @Test
    void oneWeekdayComesBackAfterAWeek() {
        SchedulePlan plan = new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.WEDNESDAY), times("04:00"));

        assertEquals(berlin("2026-06-17T04:00"), next(plan, berlin("2026-06-10T04:00")));
        // Across the change of the clocks it is still 04:00, not a fixed number of hours later.
        assertEquals(berlin("2026-04-01T04:00"), next(plan, berlin("2026-03-25T04:00")));
    }

    @Test
    void aTimeSkippedInSpringRunsAsMuchLater() {
        SchedulePlan plan = daily("02:30");

        assertEquals(berlin("2026-03-28T02:30"), next(plan, berlin("2026-03-27T12:00")));
        Instant shifted = next(plan, berlin("2026-03-28T02:30"));
        assertEquals(Instant.parse("2026-03-29T01:30:00Z"), shifted); // 03:30 summer time
        assertEquals(berlin("2026-03-30T02:30"), next(plan, shifted));
    }

    @Test
    void twoTimesThatBecomeTheSameInSpringRunOnce() {
        SchedulePlan plan = daily("02:30", "03:30");

        assertEquals(List.of("2026-03-29T01:30:00Z", "2026-03-30T00:30:00Z", "2026-03-30T01:30:00Z"),
                following(plan, berlin("2026-03-28T12:00"), 3));
    }

    @Test
    void aTimeThatExistsTwiceInAutumnRunsOnce() {
        SchedulePlan plan = daily("02:30");

        assertEquals(List.of("2026-10-24T00:30:00Z", "2026-10-25T00:30:00Z", "2026-10-26T01:30:00Z"),
                following(plan, berlin("2026-10-23T12:00"), 3));
    }

    @Test
    void aNightlyRestartKeepsItsTimeAcrossBothChanges() {
        SchedulePlan plan = daily("04:00");

        assertEquals(berlin("2026-03-29T04:00"), next(plan, berlin("2026-03-28T04:00")));
        assertEquals(berlin("2026-10-25T04:00"), next(plan, berlin("2026-10-24T04:00")));
        assertEquals(23, hoursBetween("2026-03-28T04:00", "2026-03-29T04:00"));
        assertEquals(25, hoursBetween("2026-10-24T04:00", "2026-10-25T04:00"));
    }

    @Test
    void intervalsCountFromMidnight() {
        assertEquals(berlin("2026-06-10T00:45"), next(new SchedulePlan.Every(45), berlin("2026-06-10T00:01")));
        // 45 minutes do not divide a day: it starts over at midnight.
        assertEquals(berlin("2026-06-11T00:00"), next(new SchedulePlan.Every(45), berlin("2026-06-10T23:15")));
        assertEquals(berlin("2026-06-10T20:00"), next(new SchedulePlan.Every(5 * 60), berlin("2026-06-10T15:00")));
        assertEquals(berlin("2026-06-11T00:00"), next(new SchedulePlan.Every(5 * 60), berlin("2026-06-10T20:00")));
        assertEquals(berlin("2026-06-11T00:00"), next(new SchedulePlan.Every(24 * 60), berlin("2026-06-10T00:00")));
    }

    @Test
    void shortIntervalsGoOnThroughBothChanges() {
        SchedulePlan plan = new SchedulePlan.Every(30);

        assertEquals(List.of("2026-03-29T00:30:00Z", "2026-03-29T01:00:00Z", "2026-03-29T01:30:00Z"),
                following(plan, Instant.parse("2026-03-29T00:00:00Z"), 3));
        // 02:00 to 03:00 happens twice: a message every 30 minutes does not pause for an hour.
        assertEquals(List.of("2026-10-25T00:00:00Z", "2026-10-25T00:30:00Z", "2026-10-25T01:00:00Z", "2026-10-25T01:30:00Z",
                "2026-10-25T02:00:00Z"), following(plan, Instant.parse("2026-10-24T23:30:00Z"), 5));
    }

    @Test
    void longIntervalsRunOncePerTimeOfDay() {
        SchedulePlan plan = new SchedulePlan.Every(2 * 60);

        assertEquals(List.of("2026-10-25T00:00:00Z", "2026-10-25T03:00:00Z"), following(plan, berlin("2026-10-25T00:00"), 2));
    }

    @Test
    void onceIsOverAfterItsTime() {
        SchedulePlan plan = new SchedulePlan.Once(LocalDateTime.parse("2026-12-31T23:59"));

        assertEquals(berlin("2026-12-31T23:59"), next(plan, berlin("2026-06-10T00:00")));
        assertTrue(PlanCalculator.next(plan, berlin("2026-12-31T23:59"), BERLIN).isEmpty());
    }

    @Test
    void aZoneThatSkippedADay() {
        // Samoa went from 29 to 31 December 2011: there was no Friday.
        ZoneId samoa = ZoneId.of("Pacific/Apia");
        SchedulePlan friday = new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.FRIDAY), times("04:00"));

        Optional<Instant> next = PlanCalculator.next(friday, LocalDateTime.parse("2011-12-29T12:00").atZone(samoa).toInstant(), samoa);

        assertTrue(next.isPresent());
    }

    // --- What the next run is counted from -------------------------------------------

    @Test
    void aRunThatBeganEarlyIsNotRepeated() {
        // The countdown for 04:00 began at 03:45; the server was restarted by hand at 03:50.
        Instant now = berlin("2026-06-10T03:50");

        assertEquals(berlin("2026-06-10T04:00"),
                PlanCalculator.baseline(daily("04:00"), now, berlin("2026-06-10T04:00"), null));
    }

    @Test
    void aPlannedTimeOfAClockThatWasWrongIsIgnored() {
        Instant now = berlin("2026-06-10T03:50");

        assertEquals(now, PlanCalculator.baseline(daily("04:00"), now, berlin("2031-01-01T04:00"), null));
        assertEquals(now, PlanCalculator.baseline(new SchedulePlan.Every(5), now, berlin("2026-06-10T04:50"), null));
        assertEquals(berlin("2026-06-10T03:55"),
                PlanCalculator.baseline(new SchedulePlan.Every(5), now, berlin("2026-06-10T03:55"), null));
    }

    @Test
    void aSkippedRunCanBeAWeekAhead() {
        SchedulePlan plan = new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.WEDNESDAY), times("04:00"));
        Instant now = berlin("2026-06-10T05:00");
        Instant skipped = berlin("2026-06-17T04:00");

        assertEquals(skipped, PlanCalculator.baseline(plan, now, berlin("2026-06-10T04:00"), skipped));
    }

    private static long hoursBetween(String from, String to) {
        return java.time.Duration.between(berlin(from), berlin(to)).toHours();
    }

    private static List<String> following(SchedulePlan plan, Instant after, int count) {
        List<String> runs = new ArrayList<>();
        Instant at = after;
        for (int i = 0; i < count; i++) {
            at = next(plan, at);
            runs.add(at.toString());
        }
        return runs;
    }

    private static Instant next(SchedulePlan plan, Instant after) {
        return PlanCalculator.next(plan, after, BERLIN).orElseThrow();
    }

    private static SchedulePlan daily(String... times) {
        return new SchedulePlan.Daily(times(times));
    }

    private static List<LocalTime> times(String... times) {
        return java.util.Arrays.stream(times).map(LocalTime::parse).toList();
    }

    private static Instant berlin(String local) {
        return LocalDateTime.parse(local).atZone(BERLIN).toInstant();
    }
}
