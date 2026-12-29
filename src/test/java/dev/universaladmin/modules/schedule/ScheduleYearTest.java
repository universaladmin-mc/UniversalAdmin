package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Every plan against somebody who only looks at a clock on the wall, minute
 * by minute, on both sides of the Atlantic - around the nights the clocks
 * change, where the days have 23 and 25 hours. The offsets are written down
 * here and not asked of {@code java.time}, or both sides would make the same
 * mistake.
 */
class ScheduleYearTest extends ScheduleBench {

    private static final long HOUR = 60;
    private static final long DAY = 24 * HOUR;

    /** A time zone as a poster on the wall: when its clocks are moved, in minutes, and how far they are from UTC. */
    private record Wall(String zone, long spring, long autumn, int winter) {

        private long at(long minute) {
            return minute + winter + (minute >= spring && minute < autumn ? HOUR : 0);
        }
    }

    private static final Wall GERMANY = new Wall("Europe/Berlin", minute("2026-03-29T01:00"), minute("2026-10-25T01:00"), 60);
    private static final Wall NEW_YORK = new Wall("America/New_York", minute("2026-03-08T07:00"), minute("2026-11-01T06:00"), -300);

    private static final List<SchedulePlan> PLANS = List.of(
            every(1), every(5), every(7), every(15), every(20), every(30), every(45), every(60), every(90), every(120), every(180),
            every(300), every(360), every(720), every(1000), every(1440),
            at("04:00"), at("00:00"), at("02:00"), at("02:30"), at("01:30"), at("03:00"), at("23:59"),
            at("02:30", "03:30", "16:00"), at("01:15", "02:15", "03:15"),
            new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.SUNDAY), times("02:30", "04:00")),
            new SchedulePlan.Weekly(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), times("00:00", "20:00")),
            new SchedulePlan.Weekly(EnumSet.allOf(DayOfWeek.class), times("02:00")),
            new SchedulePlan.Once(LocalDateTime.parse("2026-03-29T02:30")),
            new SchedulePlan.Once(LocalDateTime.parse("2026-10-25T02:30")),
            new SchedulePlan.Once(LocalDateTime.parse("2026-11-01T01:30")));

    @Test
    void everyPlanRunsWhenTheClockOnTheWallSaysSo() {
        for (Wall wall : List.of(GERMANY, NEW_YORK)) {
            for (long change : new long[] {wall.spring(), wall.autumn()}) {
                for (SchedulePlan plan : PLANS) {
                    // The week around it for the weekly ones; what happens every day is seen in two days.
                    long around = plan instanceof SchedulePlan.Every every && every.minutes() < 60 ? 4 * HOUR
                            : plan instanceof SchedulePlan.Weekly ? 4 * DAY : DAY + HOUR;
                    everyRunOnTime(wall, plan, change - around, change + around);
                }
            }
        }
    }

    private void everyRunOnTime(Wall wall, SchedulePlan plan, long from, long to) {
        repository.tasks.clear();
        repository.states.clear();
        clock.now = Instant.ofEpochSecond(from * 60);
        Server server = new Server("local", ZoneId.of(wall.zone()));
        server.create("Plan", plan, MESSAGE);
        List<Long> announced = new ArrayList<>();
        for (long minute = from + 1; minute <= to; minute++) {
            Instant said = server.only().next();
            int before = server.operations.starts.size();
            clock.now = Instant.ofEpochSecond(minute * 60);
            server.service.tick();
            if (server.operations.starts.size() > before) {
                announced.add(said.getEpochSecond() / 60);
            }
        }

        List<Long> runs = server.operations.starts.stream().map(start -> start.at().getEpochSecond() / 60).toList();
        assertEquals(expected(plan, wall, from, to), runs, wall.zone() + ", " + plan.encode());
        assertEquals(runs, announced, "what the menu said for " + wall.zone() + ", " + plan.encode());
    }

    /** The same for a restart: due at the planned time, once, although the server is new after each of them. */
    @Test
    void everyRestartHappensOnceAndOnTime() {
        for (Wall wall : List.of(GERMANY, NEW_YORK)) {
            for (long change : new long[] {wall.spring(), wall.autumn()}) {
                for (SchedulePlan plan : List.of(at("04:00"), at("02:30"), every(360), every(60), at("01:00", "03:00"))) {
                    restartsOnTime(wall, plan, change - DAY, change + DAY);
                }
            }
        }
    }

    private void restartsOnTime(Wall wall, SchedulePlan plan, long from, long to) {
        repository.tasks.clear();
        repository.states.clear();
        long second = from * 60 + 30;
        clock.now = Instant.ofEpochSecond(second);
        Server server = new Server("local", ZoneId.of(wall.zone()));
        server.create("Restart", plan, RESTART);
        List<Long> restarts = new ArrayList<>();
        while (second < to * 60) {
            second += 13; // uneven, like a server that lags
            clock.now = Instant.ofEpochSecond(second);
            server.service.tick();
            Instant due = server.only().dueAt();
            if (due != null && !clock.now.isBefore(due)) {
                restarts.add(due.getEpochSecond() / 60);
                second += 40;
                clock.now = Instant.ofEpochSecond(second);
                server = new Server("local", ZoneId.of(wall.zone()));
            }
        }

        assertEquals(expected(plan, wall, from, to), restarts, wall.zone() + ", " + plan.encode());
    }

    /**
     * What the documentation promises, read off the wall: a time runs the
     * first time the clock shows it, an interval that fits into an hour also
     * the second time, and a time the clock left out runs an hour later.
     */
    private static List<Long> expected(SchedulePlan plan, Wall wall, long from, long to) {
        List<Long> runs = new ArrayList<>();
        Set<Long> shown = new HashSet<>();
        for (long minute = from - 3 * HOUR; minute <= to; minute++) {
            long time = wall.at(minute);
            boolean again = !shown.add(time);
            boolean due = matches(plan, time) && (!again || plan instanceof SchedulePlan.Every every && 60 % every.minutes() == 0);
            boolean leftOut = minute > from - 2 * HOUR && !shown.contains(time - HOUR);
            if (leftOut && !(plan instanceof SchedulePlan.Every) && matches(plan, time - HOUR)) {
                due = true;
            }
            if (due && minute > from) {
                runs.add(minute);
            }
        }
        return runs;
    }

    private static boolean matches(SchedulePlan plan, long wallMinute) {
        int minuteOfDay = (int) Math.floorMod(wallMinute, DAY);
        return switch (plan) {
            case SchedulePlan.Every every -> minuteOfDay % every.minutes() == 0;
            case SchedulePlan.Daily daily -> daily.times().contains(LocalTime.of(minuteOfDay / 60, minuteOfDay % 60));
            case SchedulePlan.Weekly weekly -> weekly.times().contains(LocalTime.of(minuteOfDay / 60, minuteOfDay % 60))
                    && weekly.days().contains(LocalDateTime.ofEpochSecond(wallMinute * 60, 0, ZoneOffset.UTC).getDayOfWeek());
            case SchedulePlan.Once once -> once.at().toEpochSecond(ZoneOffset.UTC) == wallMinute * 60;
        };
    }

    private static long minute(String utc) {
        return LocalDateTime.parse(utc).toEpochSecond(ZoneOffset.UTC) / 60;
    }

    private static SchedulePlan every(int minutes) {
        return new SchedulePlan.Every(minutes);
    }

    private static SchedulePlan at(String... times) {
        return new SchedulePlan.Daily(times(times));
    }

    private static List<LocalTime> times(String... times) {
        return Arrays.stream(times).map(LocalTime::parse).toList();
    }
}
