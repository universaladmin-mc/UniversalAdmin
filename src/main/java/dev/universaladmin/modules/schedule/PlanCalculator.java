package dev.universaladmin.modules.schedule;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Turns a {@link SchedulePlan} into the instant it is due next. Pure
 * calculation - no clock, no server - so daylight saving changes, month ends
 * and clock jumps are plain unit tests.
 *
 * <p>Daylight saving: a time of day that does not exist (02:30 on the night
 * the clock jumps from 02:00 to 03:00) runs as much later as the clock jumped
 * (03:30); one that exists twice runs the first time only. An interval that
 * fits into an hour simply goes on through the repeated hour.
 */
public final class PlanCalculator {

    /** A weekday comes back after seven days; one more for the zone, one more for a day a zone left out. */
    private static final int DAYS_AHEAD = 9;
    /** How far ahead of the clock a run can lie that is already done: as long as the longest countdown. */
    private static final Duration DONE_AHEAD = SchedulePlan.LONGEST_LEAD;
    /**
     * How far ahead staff can skip or postpone. One generous limit for every
     * plan: a tighter one, taken from the interval, forgot the first of two
     * skipped runs. What lies further ahead comes from a clock that was wrong.
     */
    static final Duration MOVED_AHEAD = Duration.ofDays(60);

    private PlanCalculator() {
    }

    /** The first time {@code plan} is due strictly after {@code after}; empty once a {@code Once} plan is over. */
    public static Optional<Instant> next(SchedulePlan plan, Instant after, ZoneId zone) {
        return switch (plan) {
            case SchedulePlan.Once once -> Optional.of(at(once, zone)).filter(at -> at.isAfter(after));
            case SchedulePlan.Every every -> firstDay(after, zone, day -> interval(day, every.minutes(), zone));
            case SchedulePlan.Daily daily -> firstDay(after, zone, day -> times(day, daily.times(), zone));
            case SchedulePlan.Weekly weekly -> firstDay(after, zone,
                    day -> weekly.days().contains(day.getDayOfWeek()) ? times(day, weekly.times(), zone) : new TreeSet<>());
        };
    }

    private static Optional<Instant> firstDay(Instant after, ZoneId zone, Function<LocalDate, TreeSet<Instant>> runs) {
        LocalDate start = after.atZone(zone).toLocalDate();
        for (int i = 0; i <= DAYS_AHEAD; i++) {
            Instant next = runs.apply(start.plusDays(i)).higher(after);
            if (next != null) {
                return Optional.of(next);
            }
        }
        return Optional.empty();
    }

    private static TreeSet<Instant> times(LocalDate day, List<LocalTime> times, ZoneId zone) {
        TreeSet<Instant> runs = new TreeSet<>();
        for (LocalTime time : times) {
            // Java's own rule: a skipped time moves by the length of the gap, a repeated one is the first of the two.
            runs.add(ZonedDateTime.of(day, time, zone).toInstant());
        }
        return runs;
    }

    private static TreeSet<Instant> interval(LocalDate day, int minutes, ZoneId zone) {
        TreeSet<Instant> runs = new TreeSet<>();
        boolean fitsIntoHour = 60 % minutes == 0;
        for (int minute = 0; minute < SchedulePlan.MAX_INTERVAL_MINUTES; minute += minutes) {
            LocalDateTime local = day.atStartOfDay().plusMinutes(minute);
            List<ZoneOffset> offsets = zone.getRules().getValidOffsets(local);
            for (int i = 0; i < offsets.size() && (i == 0 || fitsIntoHour); i++) {
                runs.add(local.toInstant(offsets.get(i)));
            }
        }
        return runs;
    }

    /**
     * What the next run is counted from: now, or a run that was already done
     * although its time lies a little ahead - its countdown began early, or
     * the clock was set back - or the last one staff skipped. A time further
     * ahead than that comes from a clock that was wrong and is ignored, so a
     * task never waits for the year the clock once showed.
     *
     * @param lastPlanned the planned time of the last run, or {@code null}
     * @param skipUntil the planned time of the last run staff skipped, or {@code null}
     */
    static Instant baseline(SchedulePlan plan, Instant now, Instant lastPlanned, Instant skipUntil) {
        Instant done = within(now, lastPlanned,
                plan instanceof SchedulePlan.Every every ? Duration.ofMinutes(every.minutes()) : DONE_AHEAD);
        Instant skipped = within(now, skipUntil, MOVED_AHEAD);
        return done.isAfter(skipped) ? done : skipped;
    }

    /** The latest time staff can move the next run to: for a one-time task some time after its date, which may be next year. */
    static Instant furthest(SchedulePlan plan, Instant now, ZoneId zone) {
        Instant from = plan instanceof SchedulePlan.Once once && at(once, zone).isAfter(now) ? at(once, zone) : now;
        return from.plus(MOVED_AHEAD);
    }

    /** The one time of a one-time plan. */
    static Instant at(SchedulePlan.Once once, ZoneId zone) {
        return once.at().atZone(zone).toInstant();
    }

    private static Instant within(Instant now, Instant time, Duration limit) {
        return time != null && time.isAfter(now) && Duration.between(now, time).compareTo(limit) <= 0 ? time : now;
    }
}
