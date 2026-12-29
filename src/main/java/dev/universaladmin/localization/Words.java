package dev.universaladmin.localization;

import java.time.Duration;
import java.util.List;

/**
 * Durations and enumerations in words - "3 h 12 min", "a, b and c" - in the
 * reader's language ({@link LocaleScope}).
 */
public final class Words {

    /** Below this, seconds matter. */
    private static final Duration WITH_SECONDS = Duration.ofMinutes(10);

    private final MessageService messages;

    public Words(MessageService messages) {
        this.messages = messages;
    }

    /** "3 h 12 min", "12 min", "45 s" - the two largest units; seconds only when it is close. */
    public String duration(Duration duration) {
        long seconds = Math.max(0, Math.ceilDiv(duration.toMillis(), 1000L));
        if (seconds < 60) {
            return text("words.seconds", seconds);
        }
        if (seconds < WITH_SECONDS.toSeconds()) {
            return seconds % 60 == 0 ? text("words.minutes", seconds / 60) : text("words.minutes-seconds", seconds / 60, seconds % 60);
        }
        long minutes = Math.ceilDiv(seconds, 60L);
        if (minutes < 60) {
            return text("words.minutes", minutes);
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return minutes % 60 == 0 ? text("words.hours", hours) : text("words.hours-minutes", hours, minutes % 60);
        }
        return hours % 24 == 0 ? text("words.days", hours / 24) : text("words.days-hours", hours / 24, hours % 24);
    }

    /** "a", "a and b", "a, b and c". */
    public String list(List<String> parts) {
        return switch (parts.size()) {
            case 0 -> "";
            case 1 -> parts.getFirst();
            default -> messages.get(MessageKey.of("words.and"), String.join(", ", parts.subList(0, parts.size() - 1)), parts.getLast());
        };
    }

    /** Numbers as text - a text file must not turn 1000 into "1,000". */
    private String text(String key, long... numbers) {
        Object[] args = new Object[numbers.length];
        for (int i = 0; i < numbers.length; i++) {
            args[i] = String.valueOf(numbers[i]);
        }
        return messages.get(MessageKey.of(key), args);
    }
}
