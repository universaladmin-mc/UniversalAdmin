package dev.universaladmin.modules.schedule;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * When a task runs. Times are wall-clock times in the schedule's time zone;
 * {@link PlanCalculator} turns a plan into instants, {@link #encode} into the
 * short form it is stored in ({@code daily 04:00,16:00}).
 */
public sealed interface SchedulePlan {

    /** The longest interval - anything rarer is a time of the day. */
    int MAX_INTERVAL_MINUTES = 24 * 60;
    /** More times a day than this is an interval. */
    int MAX_TIMES = 24;

    /** The form it is stored in, the opposite of {@link #parse}. */
    String encode();

    /**
     * Every {@code minutes} minutes, counted from midnight: every 30 minutes
     * is 00:00, 00:30, 01:00, ... - the same times after every restart.
     */
    record Every(int minutes) implements SchedulePlan {

        public Every {
            if (minutes < 1 || minutes > MAX_INTERVAL_MINUTES) {
                throw new IllegalArgumentException("Interval out of range: " + minutes + " minutes");
            }
        }

        @Override
        public String encode() {
            return "every " + minutes + "m";
        }
    }

    /** Every day at each of {@code times}. */
    record Daily(List<LocalTime> times) implements SchedulePlan {

        public Daily {
            times = sortedTimes(times);
        }

        @Override
        public String encode() {
            return "daily " + join(times);
        }
    }

    /** On each of {@code days}, at each of {@code times}. */
    record Weekly(Set<DayOfWeek> days, List<LocalTime> times) implements SchedulePlan {

        public Weekly {
            if (days.isEmpty()) {
                throw new IllegalArgumentException("A weekly plan needs at least one day");
            }
            days = Collections.unmodifiableSet(EnumSet.copyOf(days));
            times = sortedTimes(times);
        }

        @Override
        public String encode() {
            return "weekly " + days.stream().map(day -> day.name().substring(0, 3).toLowerCase(Locale.ROOT))
                    .collect(Collectors.joining(",")) + " " + join(times);
        }
    }

    /** Once, at a date and time. */
    record Once(LocalDateTime at) implements SchedulePlan {

        public Once {
            at = at.truncatedTo(ChronoUnit.MINUTES);
        }

        @Override
        public String encode() {
            return "once " + at;
        }
    }

    /** The shortest time between two runs - what a countdown has to fit into. */
    default Duration shortestGap() {
        return switch (this) {
            case Every every -> Duration.ofMinutes(every.minutes());
            case Daily daily -> shortestGap(daily.times());
            case Weekly weekly -> shortestGap(weekly.times());
            case Once once -> Duration.ofDays(1);
        };
    }

    private static Duration shortestGap(List<LocalTime> times) {
        int shortest = MAX_INTERVAL_MINUTES;
        for (int i = 0; i < times.size(); i++) {
            int next = i + 1 < times.size() ? minuteOfDay(times.get(i + 1)) : minuteOfDay(times.get(0)) + MAX_INTERVAL_MINUTES;
            shortest = Math.min(shortest, next - minuteOfDay(times.get(i)));
        }
        return Duration.ofMinutes(shortest);
    }

    private static int minuteOfDay(LocalTime time) {
        return time.toSecondOfDay() / 60;
    }

    /** @throws IllegalArgumentException if {@code encoded} is not a plan */
    static SchedulePlan parse(String encoded) {
        String[] parts = encoded.trim().toLowerCase(Locale.ROOT).split("\\s+");
        try {
            return switch (parts[0]) {
                case "every" -> new Every(Integer.parseInt(parts[1].substring(0, parts[1].length() - 1)));
                case "daily" -> new Daily(times(parts[1]));
                case "weekly" -> new Weekly(days(parts[1]), times(parts[2]));
                case "once" -> new Once(LocalDateTime.parse(parts[1].toUpperCase(Locale.ROOT)));
                default -> throw new IllegalArgumentException("Unknown plan: " + encoded);
            };
        } catch (IndexOutOfBoundsException | NumberFormatException | DateTimeException e) {
            throw new IllegalArgumentException("Not a plan: " + encoded, e);
        }
    }

    private static List<LocalTime> times(String joined) {
        return Arrays.stream(joined.split(",")).map(LocalTime::parse).toList();
    }

    private static Set<DayOfWeek> days(String joined) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String name : joined.split(",")) {
            days.add(Arrays.stream(DayOfWeek.values())
                    .filter(day -> day.name().substring(0, 3).equalsIgnoreCase(name)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Not a weekday: " + name)));
        }
        return days;
    }

    private static List<LocalTime> sortedTimes(Collection<LocalTime> times) {
        List<LocalTime> sorted = new ArrayList<>(times.stream()
                .map(time -> time.truncatedTo(ChronoUnit.MINUTES)).collect(Collectors.toCollection(TreeSet::new)));
        if (sorted.isEmpty() || sorted.size() > MAX_TIMES) {
            throw new IllegalArgumentException("A plan needs 1 to " + MAX_TIMES + " times, got " + sorted.size());
        }
        return List.copyOf(sorted);
    }

    private static String join(List<LocalTime> times) {
        return times.stream().map(LocalTime::toString).collect(Collectors.joining(","));
    }
}
