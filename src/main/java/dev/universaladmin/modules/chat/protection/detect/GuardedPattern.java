package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * A regular expression of the server owner's that cannot hang the chat.
 * Java's matcher has no time limit, and an innocent looking pattern such as
 * {@code (a+)+b} needs longer than the server lives for forty letters "a".
 * This one counts the characters the matcher looks at and gives up when it
 * needs far more than an expression that reads the text over and over again
 * ({@link #budget}).
 *
 * <p>Giving up lets that one message through. Only an expression that fails
 * again and again with <em>short</em> texts is switched off: those that are
 * merely slow would otherwise be easy to get rid of, for everybody, with one
 * long message.
 */
public final class GuardedPattern {

    /** Characters a pattern may look at in any case; an ordinary one needs a few hundred. */
    private static final int BASE_BUDGET = 60_000;
    /** On top, how often it may look at every character from every place it starts at. */
    private static final int PASSES = 8;
    /** Up to this length only an expression that explodes is over the budget, not one that is slow. */
    static final int SHORT_TEXT = 32;
    /** So many short texts have to be too much for it. */
    static final int OVERRUNS = 3;
    static final int MAX_LENGTH = 300;
    /** What {@code {n}} may multiply up to - loops that read nothing cannot be counted. */
    private static final long MAX_REPETITIONS = 100_000;
    private static final int MAX_MATCHES = 20;
    /** No ordinary expression needs so many for a {@link #SHORT_TEXT}, whatever else the server is doing. */
    private static final int NEVER_ORDINARY = 10_000;
    /** After so many characters it asks the {@link Effort} whether there is any left. */
    private static final int ASK_EVERY = 1_000;

    /** {@code .*} at the beginning, in brackets or not, after flags such as {@code (?i)}. */
    private static final Pattern ANYTHING_FIRST = Pattern.compile("^((?:\\(\\?[ius]+\\))?)(?:\\.\\*\\??(?![+?{])|\\(\\.\\*\\??\\)(?![*+?{]))");
    /** {@code .*} at the end; the group before it are the backslashes that may belong to its dot. */
    private static final Pattern ANYTHING_LAST = Pattern.compile("(?<!\\\\)((?:\\\\\\\\)*)(?:\\.\\*[?+]?|\\(\\.\\*[?+]?\\))$");
    /** Expressions in which leaving out a part could change the meaning of the rest: numbered groups, quotes, comments, look-around. */
    private static final Pattern NOT_TO_SHORTEN = Pattern.compile("\\\\[1-9kQ]|\\(\\?(?:[a-zA-Z]*x|[=!<>])");

    private static final Pattern REPETITION = Pattern.compile("\\{\\s*(\\d+)\\s*(?:,\\s*(\\d*)\\s*)?}");

    private final Pattern pattern;
    private final AtomicInteger overruns = new AtomicInteger();

    /**
     * What a check found.
     *
     * @param switchedOff whether this text was the last straw: the expression is {@link #disabled} from now on
     */
    record Result(List<Span> spans, boolean switchedOff) {

        private static final Result NOTHING = new Result(List.of(), false);
    }

    private GuardedPattern(Pattern pattern) {
        this.pattern = pattern;
    }

    /**
     * @throws InvalidEntryException if the expression is invalid, too long, or matches every message
     */
    public static GuardedPattern compile(String regex) {
        if (regex.isBlank()) {
            throw new InvalidEntryException(InvalidEntryException.Problem.EMPTY);
        }
        if (regex.length() > MAX_LENGTH) {
            throw new InvalidEntryException(InvalidEntryException.Problem.TOO_LONG, Integer.toString(MAX_LENGTH));
        }
        long repetitions = 1;
        Matcher counts = REPETITION.matcher(regex);
        while (counts.find()) {
            String highest = counts.group(2) == null || counts.group(2).isEmpty() ? counts.group(1) : counts.group(2);
            repetitions *= highest.length() > 6 ? MAX_REPETITIONS + 1 : Math.max(1, Long.parseLong(highest));
            if (repetitions > MAX_REPETITIONS) {
                throw new InvalidEntryException(InvalidEntryException.Problem.ENDLESS_EXPRESSION);
            }
        }
        GuardedPattern guarded;
        try {
            guarded = new GuardedPattern(Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
        } catch (PatternSyntaxException e) {
            throw new InvalidEntryException(InvalidEntryException.Problem.BROKEN_EXPRESSION, e.getDescription());
        } catch (StackOverflowError e) {
            throw new InvalidEntryException(InvalidEntryException.Problem.ENDLESS_EXPRESSION);
        }
        if (guarded.matchesNothing()) {
            throw new InvalidEntryException(InvalidEntryException.Problem.MATCHES_EVERYTHING);
        }
        String shorter = shortened(regex);
        return shorter.equals(regex) ? guarded : new GuardedPattern(Pattern.compile(shorter, guarded.pattern.flags()));
    }

    /**
     * {@code regex} without a {@code .*} at its beginning and end. They are a
     * habit from tools that compare the whole message. Here a match may be
     * anywhere, so they only cost time - with the length of the message
     * squared - and make the match longer than what the owner meant.
     */
    static String shortened(String regex) {
        if (NOT_TO_SHORTEN.matcher(regex).find()) {
            return regex;
        }
        return ANYTHING_LAST.matcher(ANYTHING_FIRST.matcher(regex).replaceFirst("$1")).replaceFirst("$1");
    }

    private boolean matchesNothing() {
        try {
            return pattern.matcher(new CountedText("", BASE_BUDGET, new Effort())).find();
        } catch (OverBudget | StackOverflowError e) {
            return false;
        }
    }

    /** Where the pattern matches in {@code text}, at most {@value #MAX_MATCHES} places. Nothing if that takes too long. */
    Result find(String text, Effort effort) {
        if (disabled() || effort.exhausted()) {
            return Result.NOTHING;
        }
        int budget = budget(text.length());
        CountedText counted = new CountedText(text, budget, effort);
        List<Span> spans = new ArrayList<>();
        boolean tooSlow = false;
        try {
            Matcher matcher = pattern.matcher(counted);
            while (spans.size() < MAX_MATCHES && matcher.find()) {
                if (matcher.end() > matcher.start()) {
                    spans.add(new Span(matcher.start(), matcher.end()));
                }
            }
        } catch (OverBudget e) {
            // What it found so far counts - and it is not its fault if others used up the effort, or the server was busy.
            tooSlow = counted.looked > (effort.outOfTime() ? NEVER_ORDINARY : budget);
        } catch (StackOverflowError e) {
            tooSlow = true;
        }
        effort.spend(counted.looked % ASK_EVERY);
        return new Result(spans, tooSlow && text.length() <= SHORT_TEXT && overruns.incrementAndGet() == OVERRUNS);
    }

    /** Enough for every expression that is not worse than quadratic. */
    private static int budget(int length) {
        return (int) Math.min(Effort.LIMIT, BASE_BUDGET + (long) PASSES * length * length);
    }

    /** Whether the pattern took too long too often, which switched it off until the word list is read again. */
    public boolean disabled() {
        return overruns.get() >= OVERRUNS;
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
        private final int budget;
        private final Effort effort;
        private int looked;

        CountedText(String text, int budget, Effort effort) {
            this.text = text;
            this.budget = budget;
            this.effort = effort;
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public char charAt(int index) {
            if (++looked > budget) {
                throw new OverBudget();
            }
            if (looked % ASK_EVERY == 0) {
                effort.spend(ASK_EVERY);
                if (effort.exhausted()) {
                    throw new OverBudget();
                }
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
