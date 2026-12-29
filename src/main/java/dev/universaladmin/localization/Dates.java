package dev.universaladmin.localization;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Points in time the way people write them in the language of the reader
 * ({@link LocaleScope}): 24.12.2026 18:30 or 2026-12-24 18:30. The pattern is
 * a text of the language files, so a server can have its own; one that makes
 * no sense is replaced by the international one instead of breaking the page.
 */
public final class Dates {

    private static final String FALLBACK = "yyyy-MM-dd HH:mm";

    private Dates() {
    }

    /** Day and time, in the server's time zone. */
    public static String dateTime(MessageService messages, Instant instant) {
        return format(messages, MessageKey.of("format.date-time"), instant);
    }

    /** The day alone. */
    public static String date(MessageService messages, Instant instant) {
        return format(messages, MessageKey.of("format.date"), instant);
    }

    private static String format(MessageService messages, MessageKey pattern, Instant instant) {
        try {
            return formatter(messages.get(pattern)).format(instant);
        } catch (IllegalArgumentException e) {
            return formatter(FALLBACK).format(instant);
        }
    }

    private static DateTimeFormatter formatter(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.ROOT).withZone(ZoneId.systemDefault());
    }
}
