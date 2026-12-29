package dev.universaladmin.modules.chat.protection.detect;

import java.util.Locale;

/**
 * An entry the word list cannot use, and why. The message is for the log;
 * players are told in their language, by {@link #problem()}.
 */
public final class InvalidEntryException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** Why an entry is refused. {@code {0}} is the {@link InvalidEntryException#detail()}. */
    public enum Problem {
        EMPTY("the entry is empty"),
        COMMENT("an entry must not start with #"),
        TOO_LONG("the entry is longer than {0} characters"),
        NO_LETTERS("the entry has no letters or digits - symbols need a regular expression"),
        TOO_GENERAL("with * the entry needs at least two letters, or it would match almost everything"),
        LONG_EXCEPTION("an exception is a single word"),
        BROKEN_EXPRESSION("the regular expression is not valid: {0}"),
        ENDLESS_EXPRESSION("the regular expression repeats something too often"),
        MATCHES_EVERYTHING("the regular expression would match every message");

        private final String text;

        Problem(String text) {
            this.text = text;
        }

        /** Its name in the language files. */
        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    private final Problem problem;
    private final String detail;

    public InvalidEntryException(Problem problem) {
        this(problem, "");
    }

    public InvalidEntryException(Problem problem, String detail) {
        super(problem.text.replace("{0}", detail));
        this.problem = problem;
        this.detail = detail;
    }

    public Problem problem() {
        return problem;
    }

    public String detail() {
        return detail;
    }
}
