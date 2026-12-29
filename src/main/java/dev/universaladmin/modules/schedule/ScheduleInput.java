package dev.universaladmin.modules.schedule;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads what people type into the forms - generously: "4:00, 16.30",
 * "4 pm", "16 Uhr", "31.12.2026". Empty means it was not
 * understood, and the form says so.
 */
public final class ScheduleInput {

    private static final Pattern TIME = Pattern.compile("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(uhr|am|pm)?");
    /** What may stand between two values. */
    private static final Pattern SEPARATORS = Pattern.compile("(?:[\\s,;&+/]|and|und)*");
    private static final List<DateTimeFormatter> DATES = List.of(
            DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d.M.uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT));

    private ScheduleInput() {
    }

    /** One or more times of the day. */
    public static Optional<List<LocalTime>> times(String raw) {
        List<LocalTime> times = new ArrayList<>();
        boolean understood = readAll(raw, TIME, matcher -> {
            Optional<LocalTime> time = time(matcher);
            time.ifPresent(times::add);
            return time.isPresent();
        });
        return understood && !times.isEmpty() && times.stream().distinct().count() <= SchedulePlan.MAX_TIMES
                ? Optional.of(List.copyOf(times)) : Optional.empty();
    }

    private static Optional<LocalTime> time(Matcher matcher) {
        int hour = Integer.parseInt(matcher.group(1));
        int minute = matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2));
        String half = matcher.group(3);
        if ("am".equals(half) || "pm".equals(half)) {
            if (hour < 1 || hour > 12) {
                return Optional.empty();
            }
            hour = hour % 12 + ("pm".equals(half) ? 12 : 0);
        }
        if (hour == 24 && minute == 0) {
            hour = 0;
        }
        return hour < 24 && minute < 60 ? Optional.of(LocalTime.of(hour, minute)) : Optional.empty();
    }

    /** A date like {@code 2026-12-31} or {@code 31.12.2026}. */
    public static Optional<LocalDate> date(String raw) {
        for (DateTimeFormatter format : DATES) {
            try {
                return Optional.of(LocalDate.parse(raw.trim(), format));
            } catch (DateTimeException e) {
                // the next one
            }
        }
        return Optional.empty();
    }

    /** How {@link #date} is written in {@code locale}. */
    public static String format(LocalDate date, Locale locale) {
        return locale.getLanguage().equals("de") ? DateTimeFormatter.ofPattern("dd.MM.uuuu", Locale.ROOT).format(date) : date.toString();
    }

    public static OptionalInt number(String raw) {
        try {
            return OptionalInt.of(Integer.parseInt(raw.trim()));
        } catch (NumberFormatException e) {
            return OptionalInt.empty();
        }
    }

    private static boolean readAll(String raw, Pattern value, Predicate<Matcher> read) {
        String text = raw.toLowerCase(Locale.ROOT);
        Matcher matcher = value.matcher(text);
        int end = 0;
        while (matcher.find()) {
            String between = text.substring(end, matcher.start());
            boolean glued = end > 0 && between.isEmpty() && Character.isDigit(text.charAt(end - 1));
            if (glued || !SEPARATORS.matcher(between).matches() || !read.test(matcher)) {
                return false;
            }
            end = matcher.end();
        }
        return SEPARATORS.matcher(text.substring(end)).matches();
    }
}
