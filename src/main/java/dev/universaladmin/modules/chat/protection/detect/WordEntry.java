package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One line of the word list, ready to compare with folded messages:
 *
 * <ul>
 *   <li>{@code word} - this word, not a part of another one</li>
 *   <li>{@code word*}, {@code *word}, {@code *word*} - also with something after, before or around it</li>
 *   <li>{@code several words} - these words in a row</li>
 *   <li>{@code regex:...} - a regular expression</li>
 *   <li>{@code !word} - never blocked, whatever else matches</li>
 * </ul>
 */
public final class WordEntry {

    public static final String REGEX = "regex:";
    public static final String COMMENT = "#";
    private static final String EXCEPTION = "!";
    private static final int MAX_LENGTH = 100;

    /** What a line asks for. */
    public enum Kind { WORD, PHRASE, REGEX, EXCEPTION }

    private final String line;
    private final Kind kind;
    private final List<WordPattern> words;
    private final GuardedPattern regex;

    private WordEntry(String line, Kind kind, List<WordPattern> words, GuardedPattern regex) {
        this.line = line;
        this.kind = kind;
        this.words = words;
        this.regex = regex;
    }

    /**
     * @throws InvalidEntryException if nothing useful can be made of {@code line}
     */
    public static WordEntry parse(String line) {
        String trimmed = line.trim();
        if (trimmed.isEmpty()) {
            throw new InvalidEntryException(InvalidEntryException.Problem.EMPTY);
        }
        if (trimmed.startsWith(COMMENT)) {
            throw new InvalidEntryException(InvalidEntryException.Problem.COMMENT);
        }
        if (trimmed.toLowerCase(Locale.ROOT).startsWith(REGEX)) {
            return new WordEntry(trimmed, Kind.REGEX, List.of(), GuardedPattern.compile(trimmed.substring(REGEX.length()).trim()));
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new InvalidEntryException(InvalidEntryException.Problem.TOO_LONG, Integer.toString(MAX_LENGTH));
        }
        boolean exception = trimmed.startsWith(EXCEPTION);
        List<WordPattern> words = new ArrayList<>();
        for (String part : split(FoldedText.fold(exception ? trimmed.substring(1) : trimmed))) {
            words.add(WordPattern.of(part));
        }
        if (words.isEmpty()) {
            throw new InvalidEntryException(InvalidEntryException.Problem.NO_LETTERS);
        }
        if (exception && words.size() > 1) {
            throw new InvalidEntryException(InvalidEntryException.Problem.LONG_EXCEPTION);
        }
        if (words.size() == 1 && words.getFirst().tooGeneral()) {
            throw new InvalidEntryException(InvalidEntryException.Problem.TOO_GENERAL);
        }
        return new WordEntry(trimmed, exception ? Kind.EXCEPTION : words.size() > 1 ? Kind.PHRASE : Kind.WORD, List.copyOf(words), null);
    }

    private static List<String> split(String folded) {
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        for (int i = 0; i <= folded.length(); i++) {
            char c = i < folded.length() ? folded.charAt(i) : ' ';
            if (Character.isLetterOrDigit(c) || c == '*') {
                part.append(c);
            } else if (!part.isEmpty()) {
                if (part.chars().anyMatch(letter -> letter != '*')) {
                    parts.add(part.toString());
                }
                part.setLength(0);
            }
        }
        return parts;
    }

    /** The line as the owner wrote it. */
    public String line() {
        return line;
    }

    public Kind kind() {
        return kind;
    }

    /** Whether this is a regular expression that took too long and is not used until the list is read again. */
    public boolean switchedOff() {
        return regex != null && regex.disabled();
    }

    /** The word, or the words of a phrase; empty for a regular expression. */
    List<WordPattern> words() {
        return words;
    }

    GuardedPattern regex() {
        return regex;
    }
}
