package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.schedule.TaskOutcome;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** What staff is told when they skip or postpone a run is what happens - however often they do it. */
class SkipAndPostponeTest extends ScheduleBench {

    @Test
    void twoSkippedRunsStaySkipped() {
        clock.set("2026-06-10T17:00");
        Server server = new Server("local");
        long id = server.create("Restart", new SchedulePlan.Every(360), RESTART);

        assertEquals(Optional.of(berlin("2026-06-10T18:00")), server.service.skip(id, "A"));
        assertEquals(Optional.of(berlin("2026-06-11T00:00")), server.service.skip(id, "A"));

        assertEquals(berlin("2026-06-11T06:00"), server.only().next());
        server.pass(Duration.ofHours(12));
        assertEquals(0, server.operations.starts.size());
        assertEquals(berlin("2026-06-11T06:00"), new Server("local").only().next(), "also after a restart");
    }

    @Test
    void severalWeeksCanBeSkipped() {
        clock.set("2026-06-10T12:00"); // a Wednesday
        Server server = new Server("local");
        long id = server.create("Restart", sundays("04:00"), RESTART);

        server.service.skip(id, "A");
        server.service.skip(id, "A");
        assertEquals(Optional.of(berlin("2026-06-28T04:00")), server.service.skip(id, "A"));

        assertEquals(berlin("2026-07-05T04:00"), server.only().next());
    }

    @Test
    void aPostponedOneTimeRunCanBeSkipped() {
        clock.set("2026-06-10T18:00");
        Server server = new Server("local");
        long id = server.create("Restart", new SchedulePlan.Once(LocalDateTime.parse("2026-06-10T20:00")), RESTART);

        server.service.postpone(id, Duration.ofHours(1), "A");
        assertEquals(Optional.of(berlin("2026-06-10T21:00")), server.service.skip(id, "A"));

        assertTrue(server.only().over());
        server.pass(Duration.ofHours(4));
        assertEquals(0, server.operations.starts.size());
        assertTrue(new Server("local").only().over());
    }

    @Test
    void aPostponedHourlyRunCanBeSkipped() {
        clock.set("2026-06-10T14:50");
        Server server = new Server("local");
        long id = server.create("Hourly", new SchedulePlan.Every(60), MESSAGE);

        server.service.postpone(id, Duration.ofHours(1), "A");
        assertEquals(Optional.of(berlin("2026-06-10T16:00")), server.service.skip(id, "A"));

        assertEquals(berlin("2026-06-10T17:00"), server.only().next());
    }

    /** The night of the autumn change has 25 hours: more than the interval. */
    @Test
    void aSkippedRunStaysSkippedInTheAutumnNight() {
        for (int hours : new int[] {12, 24}) {
            repository.tasks.clear();
            clock.set("2026-10-25T00:10");
            Server server = new Server("local");
            long id = server.create("Restart", new SchedulePlan.Every(hours * 60), RESTART);

            Instant left = server.service.skip(id, "A").orElseThrow();

            assertTrue(server.only().next().isAfter(left), "every " + hours + " h");
        }
    }

    /** Rather a refusal than a skip that is forgotten. */
    @Test
    void thereIsAnEndToSkippingAhead() {
        Server server = new Server("local");
        long id = server.create("Restart", sundays("04:00"), RESTART);
        Instant next = server.only().next();
        int skipped = 0;
        while (server.service.skip(id, "A").isPresent()) {
            skipped++;
        }

        assertEquals(9, skipped, "about two months");
        assertEquals(next.plus(Duration.ofDays(9 * 7)), server.only().next());
        assertEquals(Optional.empty(), server.service.postpone(id, Duration.ofDays(1), "A"));
        assertEquals(next.plus(Duration.ofDays(9 * 7)), server.only().next());
    }

    /** One planned for next year can be moved as well as any other. */
    @Test
    void aOneTimeRunFarAwayCanBePostponed() {
        Server server = new Server("local");
        long id = server.create("New Year", new SchedulePlan.Once(LocalDateTime.parse("2027-01-01T00:00")), MESSAGE);

        assertEquals(Optional.of(berlin("2027-01-01T00:30")), server.service.postpone(id, Duration.ofMinutes(30), "A"));
        assertEquals(berlin("2027-01-01T00:30"), server.only().next());
    }

    /** The clock was a year ahead when somebody postponed the run. */
    @Test
    void aTimeOfAClockThatWasWrongIsNotWaitedFor() {
        clock.set("2027-06-10T19:00");
        Server server = new Server("local");
        long id = server.create("Restart", daily("20:00"), RESTART);
        server.service.postpone(id, Duration.ofMinutes(30), "A");
        server.pass(Duration.ofSeconds(1));

        clock.set("2026-06-10T19:00");
        server.pass(Duration.ofSeconds(1));

        assertEquals(berlin("2026-06-10T20:00"), server.only().next());
    }

    /** Whatever staff does in which order, on whatever plan: the next run is the announced one, and nothing runs before it. */
    @Test
    void noRunIsEverEarlierThanAnnounced() {
        List<SchedulePlan> plans = List.of(new SchedulePlan.Every(5), new SchedulePlan.Every(45), new SchedulePlan.Every(60),
                new SchedulePlan.Every(300), new SchedulePlan.Every(360), new SchedulePlan.Every(720), new SchedulePlan.Every(1440),
                daily("04:00"), new SchedulePlan.Daily(List.of(LocalTime.of(2, 30), LocalTime.of(3, 30), LocalTime.of(23, 50))),
                sundays("02:30"), new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), List.of(LocalTime.MIDNIGHT)),
                new SchedulePlan.Once(LocalDateTime.parse("2026-10-25T20:00")));
        for (SchedulePlan plan : plans) {
            for (int seed = 0; seed < 12; seed++) {
                check(plan, seed % 2 == 0 ? CLEAN_UP : MESSAGE, new Random(seed));
            }
        }
    }

    private void check(SchedulePlan plan, What what, Random random) {
        repository.tasks.clear();
        repository.states.clear();
        // Begins on the evening before the clocks change.
        clock.set("2026-10-24T18:00");
        clock.advance(Duration.ofSeconds(random.nextInt(6 * 3600)));
        Duration lead = Duration.ofSeconds(plan.shortestGap().compareTo(Duration.ofSeconds(what.leadSeconds())) > 0 ? what.leadSeconds() : 60);
        Server server = new Server("local");
        long id = server.create("Task", plan, new What(what.kind(), what.leadSeconds() == 0 ? 0 : (int) lead.toSeconds()));
        List<String> story = new ArrayList<>(List.of(plan.encode() + " from " + clock.instant()));
        for (int step = 0; step < 25; step++) {
            TaskView before = server.only();
            Instant announced = before.dueAt() != null ? before.dueAt() : before.next();
            // Skipped so often that there is an end to it.
            boolean tooFar = !(plan instanceof SchedulePlan.Once) && announced.isAfter(clock.instant().plus(Duration.ofDays(ScheduleService.DAYS_AHEAD - 1)));
            switch (random.nextInt(5)) {
                case 0, 1 -> {
                    Optional<Instant> left = server.service.skip(id, "A");
                    story.add("skipped " + left);
                    if (tooFar && left.isEmpty()) {
                        assertEquals(announced, server.only().next(), () -> story.toString());
                        continue;
                    }
                    assertEquals(Optional.ofNullable(announced), left, () -> story.toString());
                    Instant next = server.only().next();
                    assertTrue(next == null || next.isAfter(announced), () -> story + ", but next is " + next);
                }
                case 2 -> {
                    Duration by = Duration.ofMinutes(1 + random.nextInt(24 * 60));
                    Optional<Instant> until = server.service.postpone(id, by, "A");
                    story.add("postponed by " + by + " to " + until);
                    if (tooFar && until.isEmpty()) {
                        assertEquals(announced, server.only().next(), () -> story.toString());
                    } else if (announced == null) {
                        assertEquals(Optional.empty(), until, () -> story.toString());
                    } else {
                        assertEquals(announced.plus(by), until.orElse(null), () -> story.toString());
                        assertEquals(until.get(), server.only().next(), () -> story.toString());
                    }
                }
                case 3 -> {
                    server = new Server("local");
                    story.add("restarted, next " + server.only().next());
                    if (before.dueAt() == null) {
                        assertEquals(announced, server.only().next(), () -> story.toString());
                    }
                }
                default -> {
                    // Until something begins, or for a while.
                    int begun = server.operations.starts.size();
                    for (int minute = 0; minute < 600 && server.operations.starts.size() == begun; minute++) {
                        clock.advance(Duration.ofSeconds(20));
                        server.service.tick();
                        if (server.operations.starts.size() > begun) {
                            Start start = server.operations.starts.getLast();
                            Instant due = start.at().plus(start.remaining());
                            story.add("ran for " + due);
                            assertTrue(!due.isBefore(announced), () -> story + ", but announced was " + announced);
                        }
                    }
                    if (server.only().dueAt() != null && random.nextBoolean()) {
                        clock.now = server.only().dueAt();
                        server.operations.last.finished(TaskOutcome.done(MessageKey.of("test.done")));
                        assertNull(server.only().dueAt());
                    }
                }
            }
        }
    }

    private static SchedulePlan sundays(String time) {
        return new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.SUNDAY), List.of(LocalTime.parse(time)));
    }
}
