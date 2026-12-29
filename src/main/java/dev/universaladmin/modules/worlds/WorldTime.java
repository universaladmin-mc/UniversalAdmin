package dev.universaladmin.modules.worlds;

import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The time of day the way people say it, in the ticks the game counts: a day has 24000, and tick 0 is 06:00. */
public enum WorldTime {
    MORNING(0),
    NOON(6000),
    EVENING(12000),
    NIGHT(14000);

    private static final Pattern CLOCK = Pattern.compile("([01]?\\d|2[0-4])[:.]([0-5]\\d)");
    private static final int TICKS_PER_DAY = 24000;

    private final long ticks;

    WorldTime(long ticks) {
        this.ticks = ticks;
    }

    public long ticks() {
        return ticks;
    }

    /** {@code 14:30} or {@code 14.30} as a time, a plain number as ticks; empty for anything else. */
    public static OptionalLong parse(String typed) {
        String text = typed == null ? "" : typed.trim();
        Matcher clock = CLOCK.matcher(text);
        if (clock.matches()) {
            long hours = Long.parseLong(clock.group(1));
            // Rounded up, so that the clock shows the very minute that was typed.
            long minutes = Long.parseLong(clock.group(2));
            return OptionalLong.of(Math.floorMod((hours - 6) * 1000 + (minutes * 1000 + 59) / 60, TICKS_PER_DAY));
        }
        if (text.matches("\\d{1,5}") && Long.parseLong(text) <= TICKS_PER_DAY) {
            return OptionalLong.of(Long.parseLong(text));
        }
        return OptionalLong.empty();
    }
}
