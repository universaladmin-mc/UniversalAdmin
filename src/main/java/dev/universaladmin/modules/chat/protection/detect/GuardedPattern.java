package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * A regular expression of the server owner's that cannot hang the chat.
 * Java's matcher has no time limit, and an innocent looking pattern such as
 * {@code (a+)+b} needs longer than the server lives for forty letters "a".
 * This one counts the characters the matcher looks at and gives up after
 * {@link #BUDGET} of them - a pattern that needs more is switched off for
 * good, instead of slowing down every message.
 */
public final class GuardedPattern {

    /** Characters a pattern may look at per message; an ordinary one needs a few hundred. */
    static final int BUDGET = 60_000;
    static final int MAX_LENGTH = 300;
    /** What {@code {n}} may multiply up to - loops that read nothing cannot be counted. */
    private static final long MAX_REPETITIONS = 100_000;
    private static final int MAX_MATCHES = 20;

    private static final Pattern REPETITION = Pattern.compile("\\{\\s*(\\d+)\\s*(?:,\\s*(\\d*)\\s*)?}");

    private final Pattern pattern;
    private volatile boolean disabled;

    private GuardedPattern(Pattern pattern) {
        this.pattern = pattern;
    }

    /**
     * @throws IllegalArgumentException with a readable reason if the
     *     expression is invalid, too long, or matches every message
     */
    public static GuardedPattern compile(String regex) {
        if (regex.isBlank()) {
            throw new IllegalArgumentException("the expression is empty");
        }
        if (regex.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("the expression is longer than " + MAX_LENGTH + " characters");
        }
        long repetitions = 1;
        Matcher counts = REPETITION.matcher(regex);
        while (counts.find()) {
            String highest = counts.group(2) == null || counts.group(2).isEmpty() ? counts.group(1) : counts.group(2);
            repetitions *= highest.length() > 6 ? MAX_REPETITIONS + 1 : Math.max(1, Long.parseLong(highest));
            if (repetitions > MAX_REPETITIONS) {
                throw new IllegalArgumentException("the expression repeats something too often");
            }
        }
        GuardedPattern guarded;
        try {
            guarded = new GuardedPattern(Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException(e.getDescription() + " (at character " + (e.getIndex() + 1) + ")", e);
        } catch (StackOverflowError e) {
            throw new IllegalArgumentException("the expression is nested too deeply", e);
        }
        if (guarded.matchesNothing()) {
            throw new IllegalArgumentException("the expression also matches an empty text, so it would match every message");
        }
        return guarded;
    }

    private boolean matchesNothing() {
        try {
            return pattern.matcher(new CountedText("")).find();
        } catch (OverBudget | StackOverflowError e) {
            return false;
        }
    }

    /** Where the pattern matches in {@code text}, at most {@value #MAX_MATCHES} places. Empty once it is {@link #disabled}. */
    public List<Span> find(String text) {
        if (disabled) {
            return List.of();
        }
        List<Span> spans = new ArrayList<>();
        try {
            Matcher matcher = pattern.matcher(new CountedText(text));
            while (spans.size() < MAX_MATCHES && matcher.find()) {
                if (matcher.end() > matcher.start()) {
                    spans.add(new Span(matcher.start(), matcher.end()));
                }
            }
        } catch (OverBudget | StackOverflowError e) {
            disabled = true;
        }
        return spans;
    }

    /** Whether a message made the pattern take too long, which switched it off until the word list is read again. */
    public boolean disabled() {
        return disabled;
    }

    /** Thrown out of the matcher; without a stack trace, it is expected. */
    private static final class OverBudget extends RuntimeException {

        private static final long serialVersionUID = 1L;

        OverBudget() {
            super("over budget", null, false, false);
        }
    }

    private static final class CountedText implements CharSequence {

        private final String text;
        private int looked;

        CountedText(String text) {
            this.text = text;
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public char charAt(int index) {
            if (++looked > BUDGET) {
                throw new OverBudget();
            }
            return text.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return text.substring(start, end);
        }

        @Override
        public String toString() {
            return text;
        }
    }
}
