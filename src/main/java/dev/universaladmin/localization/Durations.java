package dev.universaladmin.localization;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Lengths of time the way people say them, in the language of the reader:
 * "1 day 12 hours" where {@link dev.universaladmin.core.time.DurationParser}
 * writes {@code 1d 12h}, the form staff type.
 */
public final class Durations {

    private static final int ALL_UNITS = 4;

    private Durations() {
    }

    /** All of it: "7 days", "1 day 12 hours". */
    public static String written(MessageService messages, Duration duration) {
        return join(messages, duration.toSeconds(), "format.duration.", ALL_UNITS);
    }

    /**
     * What is left of something: its two largest units, up to the next full
     * minute - a ban of seven days starts with "7 days" and not with
     * "6 days 23 hours".
     */
    public static String left(MessageService messages, Duration duration) {
        return join(messages, roundedUp(duration), "format.duration.", 2);
    }

    /** {@link #left} for where there is little room: "2d 6h". */
    public static String brief(MessageService messages, Duration duration) {
        return join(messages, roundedUp(duration), "format.duration.short.", 2);
    }

    private static long roundedUp(Duration duration) {
        long seconds = Math.max(0, duration.plusMillis(999).toSeconds());
        return seconds < 60 ? seconds : (seconds + 59) / 60 * 60;
    }

    private static String join(MessageService messages, long seconds, String keys, int most) {
        List<String> parts = new ArrayList<>();
        add(parts, messages, keys + "days", seconds / 86400);
        add(parts, messages, keys + "hours", seconds % 86400 / 3600);
        add(parts, messages, keys + "minutes", seconds % 3600 / 60);
        add(parts, messages, keys + "seconds", seconds % 60);
        return parts.isEmpty() ? messages.get(MessageKey.of(keys + "seconds"), 0)
                : String.join(" ", parts.subList(0, Math.min(most, parts.size())));
    }

    private static void add(List<String> parts, MessageService messages, String key, long amount) {
        if (amount > 0) {
            parts.add(messages.get(MessageKey.of(key), amount));
        }
    }
}
