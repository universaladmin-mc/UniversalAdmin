package dev.universaladmin.modules.server.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Reads the warning times of a restart as people type them: "15m, 5m, 1m, 10s", "15 min 1 Minute". */
final class Warnings {

    /** Six hours ahead is a very early warning already. */
    private static final int LONGEST_SECONDS = 6 * 60 * 60;
    private static final int MAX = 20;

    private static final Pattern DURATION = Pattern.compile(
            "(\\d{1,6})\\s*(hours?|h|std|stunden?|minutes?|minuten?|min|m|seconds?|sekunden?|sek|sec|s)(?![\\p{L}])");
    /** What may stand between two of them. */
    private static final Pattern SEPARATORS = Pattern.compile("(?:[\\s,;&+/]|and|und)*");

    private Warnings() {
    }

    /** In seconds before it, the longest first; empty if it cannot be read. Blank text means no warnings. */
    static Optional<List<Integer>> parse(String raw) {
        List<Long> seconds = new ArrayList<>();
        String rest = DURATION.matcher(raw.toLowerCase(Locale.ROOT)).replaceAll(match -> {
            seconds.add(Long.parseLong(match.group(1)) * unit(match.group(2)));
            return " ";
        });
        boolean understood = SEPARATORS.matcher(rest).matches() && seconds.size() <= MAX
                && seconds.stream().allMatch(value -> value >= 1 && value <= LONGEST_SECONDS);
        return understood ? Optional.of(seconds.stream().distinct().sorted(Comparator.reverseOrder()).map(Long::intValue).toList())
                : Optional.empty();
    }

    private static int unit(String name) {
        return switch (name.charAt(0)) {
            case 'h' -> 3600;
            case 's' -> name.startsWith("st") ? 3600 : 1;
            default -> 60;
        };
    }
}
