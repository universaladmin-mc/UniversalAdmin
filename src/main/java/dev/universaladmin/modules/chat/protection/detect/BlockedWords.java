package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the words of the word list in a message, also in simple disguises:
 * accents and look-alike letters, digits and symbols for letters
 * ({@code sh1t}), stretched letters, letters apart ({@code s h i t},
 * {@code s.h.i.t}) and masked ones ({@code sh*t}).
 *
 * <p>Built around whole words, because a word list that looks inside words
 * blocks "Scunthorpe" and "assistant": only an entry with {@code *} does
 * that, and the disguises are only undone where harmless text does not look
 * the same. Words are never joined across a space, or "push it" would be one.
 *
 * <p>Immutable and safe on any thread. Whole words are found with a hash
 * lookup, however long the list; only entries with {@code *}, phrases and
 * regular expressions are tried one by one.
 */
public final class BlockedWords {

    /** A blocked word in a message: where, and which line of the list. */
    public record Match(Span span, String entry) {
    }

    public static final BlockedWords EMPTY = new BlockedWords(List.of());

    /** Longer "words" are not words; they are only compared as typed. */
    private static final int MAX_DISGUISED_WORD = 48;
    private static final int MAX_JOINED = 40;
    /** Words people shorten to one letter - what may stand next to a word typed with spaces ("u r a ..."). */
    private static final String SINGLE_LETTER_WORDS = "aiuryno";
    /** Harmless words that only lose their umlaut to become a common entry. */
    private static final List<WordPattern> KNOWN_HARMLESS = List.of(WordPattern.of("schwül*"));

    private final List<WordEntry> entries;
    /** Whole words by their squeezed form, so that stretched ones are found with one lookup. */
    private final Map<String, List<Whole>> whole = new HashMap<>();
    private final Map<Integer, List<Whole>> wholeByLength = new HashMap<>();
    private final List<WordEntry> wildcards = new ArrayList<>();
    private final List<WordEntry> phrases = new ArrayList<>();
    private final List<WordEntry> regexes = new ArrayList<>();
    private final List<WordPattern> exceptions = new ArrayList<>(KNOWN_HARMLESS);

    private record Whole(String form, WordEntry entry) {
    }

    /** A run of letters and digits (or, for disguises, symbols) in the folded message. */
    private record Word(int start, int end, String text) {
    }

    private BlockedWords(Collection<WordEntry> entries) {
        this.entries = List.copyOf(entries);
        for (WordEntry entry : this.entries) {
            switch (entry.kind()) {
                case REGEX -> regexes.add(entry);
                case PHRASE -> phrases.add(entry);
                case EXCEPTION -> exceptions.addAll(entry.words());
                case WORD -> addWord(entry);
            }
        }
    }

    private void addWord(WordEntry entry) {
        WordPattern word = entry.words().getFirst();
        if (word.wildcard()) {
            wildcards.add(entry);
            return;
        }
        for (String form : word.forms()) {
            Whole item = new Whole(form, entry);
            whole.computeIfAbsent(WordPattern.squeezed(form), key -> new ArrayList<>()).add(item);
            wholeByLength.computeIfAbsent(form.length(), key -> new ArrayList<>()).add(item);
        }
    }

    public static BlockedWords of(Collection<WordEntry> entries) {
        return new BlockedWords(entries);
    }

    public List<WordEntry> entries() {
        return entries;
    }

    /** The regular expressions that took too long and are switched off now. */
    public List<String> disabledExpressions() {
        return regexes.stream().filter(entry -> entry.regex().disabled()).map(WordEntry::line).toList();
    }

    /**
     * @param original    the message as typed
     * @param message     the same, folded
     * @param playerNames names of online players in lower case - a name is not a blocked word
     */
    public List<Match> find(String original, FoldedText message, Set<String> playerNames) {
        if (entries.isEmpty()) {
            return List.of();
        }
        Search search = new Search(message, playerNames);
        if (!whole.isEmpty() || !wildcards.isEmpty()) {
            search.words();
        }
        if (!phrases.isEmpty()) {
            search.phrases();
        }
        for (WordEntry entry : regexes) {
            for (Span span : entry.regex().find(original)) {
                search.matches.add(new Match(span, entry.line()));
            }
        }
        return List.copyOf(search.matches);
    }

    /** One pass over one message. */
    private final class Search {

        private final FoldedText message;
        private final Set<String> playerNames;
        private final Set<Match> matches = new LinkedHashSet<>();

        Search(FoldedText message, Set<String> playerNames) {
            this.message = message;
            this.playerNames = playerNames;
        }

        void words() {
            List<Word> letters = new ArrayList<>();
            int length = message.length();
            for (int start = 0; start < length; ) {
                if (message.charAt(start) == ' ') {
                    start++;
                    continue;
                }
                int end = start;
                while (end < length && message.charAt(end) != ' ') {
                    end++;
                }
                chunk(start, end, letters);
                start = end;
            }
            spacedOut(letters);
        }

        /** Everything between two spaces. {@code letters} collects the single letters in a row across chunks. */
        private void chunk(int start, int end, List<Word> letters) {
            if (isPlayerName(start, end)) {
                spacedOut(letters);
                return;
            }
            List<Word> plain = split(start, end, false);
            for (Word word : plain) {
                String entry = entryFor(word.text(), true);
                if (entry != null) {
                    add(word.start(), word.end(), entry);
                }
            }
            for (Word word : split(start, end, true)) {
                disguised(word);
                if (word.text().length() == 1) {
                    letters.add(word);
                } else {
                    spacedOut(letters);
                }
            }
            if (plain.size() > 1 && end - start <= MAX_JOINED) {
                joined(plain);
            }
        }

        /** Digits and symbols for letters, and masked letters. */
        private void disguised(Word word) {
            String text = word.text();
            if (text.length() > MAX_DISGUISED_WORD) {
                return;
            }
            int letters = 0;
            int standIns = 0;
            int masks = 0;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.isLetter(c)) {
                    letters++;
                } else if (isMask(c)) {
                    masks++;
                } else {
                    standIns++;
                }
            }
            // "a55" is a road or a phone, not a word: letters must not be outnumbered.
            if (letters < 2 || standIns + masks > letters) {
                return;
            }
            if (masks > 0) {
                if (standIns == 0 && text.length() >= 4) {
                    masked(word);
                }
            } else if (standIns > 0) {
                for (String reading : readings(text)) {
                    String entry = entryFor(reading, true);
                    if (entry != null) {
                        add(word.start(), word.end(), entry);
                        return;
                    }
                }
            }
        }

        private void masked(Word word) {
            String text = word.text();
            for (Whole candidate : wholeByLength.getOrDefault(text.length(), List.of())) {
                boolean same = true;
                for (int i = 0; i < text.length() && same; i++) {
                    char c = text.charAt(i);
                    same = isMask(c) || c == candidate.form().charAt(i);
                }
                if (same) {
                    add(word.start(), word.end(), candidate.entry().line());
                    return;
                }
            }
        }

        /** {@code f.u.c.k} and {@code fu-ck}: a chunk without the characters between its letters. */
        private void joined(List<Word> plain) {
            boolean singles = plain.stream().allMatch(word -> word.text().length() == 1);
            StringBuilder text = new StringBuilder();
            for (Word word : plain) {
                text.append(word.text());
            }
            // "he'll" and "we'll" are two words, not a disguise.
            for (int i = plain.getFirst().end(); !singles && i < plain.getLast().start(); i++) {
                if (message.charAt(i) == '\'') {
                    return;
                }
            }
            // Entries with * would find words that only meet here ("push.it").
            String entry = entryFor(text.toString(), singles);
            if (entry != null) {
                add(plain.getFirst().start(), plain.getLast().end(), entry);
            }
        }

        /** {@code f u c k}: three or more single letters in a row, read as one word. Empties {@code letters}. */
        private void spacedOut(List<Word> letters) {
            int count = letters.size();
            if (count >= 3 && count <= MAX_JOINED) {
                StringBuilder all = new StringBuilder();
                letters.forEach(letter -> all.append(letter.text()));
                Match match = spacedOutWord(letters, all.toString());
                if (match != null) {
                    matches.add(match);
                }
            }
            letters.clear();
        }

        private Match spacedOutWord(List<Word> letters, String all) {
            int count = all.length();
            for (int from = 0; from <= 3 && from < count && skippable(all, 0, from); from++) {
                for (int to = count; to >= count - 3 && to - from >= 3 && skippable(all, to, count); to--) {
                    String text = all.substring(from, to);
                    long real = text.chars().filter(Character::isLetter).count();
                    if (real * 2 < text.length()) {
                        continue;
                    }
                    for (String reading : real == text.length() ? List.of(text) : readings(text)) {
                        String entry = entryFor(reading, true);
                        if (entry != null) {
                            return new Match(message.original(letters.get(from).start(), letters.get(to - 1).end()), entry);
                        }
                    }
                }
            }
            return null;
        }

        void phrases() {
            List<Word> all = split(0, message.length(), false);
            for (WordEntry phrase : phrases) {
                List<WordPattern> wanted = phrase.words();
                for (int i = 0; i + wanted.size() <= all.size(); i++) {
                    boolean same = true;
                    for (int j = 0; j < wanted.size() && same; j++) {
                        same = matchesTyped(wanted.get(j), all.get(i + j).text());
                    }
                    if (same) {
                        add(all.get(i).start(), all.get(i + wanted.size() - 1).end(), phrase.line());
                    }
                }
            }
        }

        private boolean isPlayerName(int start, int end) {
            if (playerNames.isEmpty()) {
                return false;
            }
            int from = start;
            int to = end;
            while (from < to && !isNameCharacter(message.charAt(from))) {
                from++;
            }
            while (to > from && !isNameCharacter(message.charAt(to - 1))) {
                to--;
            }
            return to > from && playerNames.contains(message.text().substring(from, to));
        }

        private List<Word> split(int start, int end, boolean symbols) {
            List<Word> words = new ArrayList<>();
            for (int i = start; i < end; ) {
                if (!isPart(i, start, end, symbols)) {
                    i++;
                    continue;
                }
                int from = i;
                while (i < end && isPart(i, start, end, symbols)) {
                    i++;
                }
                words.add(new Word(from, i, message.text().substring(from, i)));
            }
            return words;
        }

        private boolean isPart(int index, int start, int end, boolean symbols) {
            char c = message.charAt(index);
            if (Character.isLetterOrDigit(c)) {
                return true;
            }
            if (!symbols) {
                return false;
            }
            if (c == '@' || c == '$' || c == '€') {
                return true;
            }
            // Only between letters: "shit!" ends with an exclamation mark, "sh!t" has one for an i.
            return (c == '!' || c == '|' || c == '+' || isMask(c)) && index > start && index + 1 < end
                    && joins(message.charAt(index - 1)) && joins(message.charAt(index + 1));
        }

        private void add(int start, int end, String entry) {
            matches.add(new Match(message.original(start, end), entry));
        }
    }

    private static boolean joins(char neighbour) {
        return Character.isLetterOrDigit(neighbour) || isMask(neighbour);
    }

    private static boolean isNameCharacter(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static boolean isMask(char c) {
        return c == '*' || c == '#' || c == '%';
    }

    /** Whether everything from {@code from} to {@code to} is a word of its own in chat shorthand. */
    private static boolean skippable(String letters, int from, int to) {
        for (int i = from; i < to; i++) {
            if (SINGLE_LETTER_WORDS.indexOf(letters.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesTyped(WordPattern pattern, String word) {
        if (pattern.matches(word)) {
            return true;
        }
        String plain = FoldedText.withoutUmlauts(word);
        return !plain.equals(word) && pattern.matches(plain);
    }

    /** The entry that blocks {@code word}, tried as typed, without umlauts and without look-alike letters. */
    private String entryFor(String word, boolean withWildcards) {
        for (WordPattern exception : exceptions) {
            if (exception.matches(word)) {
                return null;
            }
        }
        String entry = lookup(word, withWildcards);
        String plain = FoldedText.withoutUmlauts(word);
        if (entry == null && !plain.equals(word)) {
            entry = lookup(plain, withWildcards);
        }
        if (entry == null) {
            String latin = FoldedText.withoutLookalikes(plain);
            entry = latin == null ? null : lookup(latin, withWildcards);
        }
        return entry;
    }

    private String lookup(String word, boolean withWildcards) {
        for (Whole candidate : whole.getOrDefault(WordPattern.squeezed(word), List.of())) {
            if (WordPattern.sameWord(candidate.form(), word)) {
                return candidate.entry().line();
            }
        }
        if (withWildcards) {
            for (WordEntry entry : wildcards) {
                if (entry.words().getFirst().matches(word)) {
                    return entry.line();
                }
            }
        }
        return null;
    }

    /** What a word with digits and symbols can stand for. 1, ! and | are an i or an l. */
    private static List<String> readings(String word) {
        List<StringBuilder> readings = new ArrayList<>();
        readings.add(new StringBuilder(word.length()));
        int ambiguous = 0;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            boolean iOrL = c == '1' || c == '!' || c == '|';
            if (iOrL && ++ambiguous <= 3) {
                for (StringBuilder reading : List.copyOf(readings)) {
                    readings.add(new StringBuilder(reading).append('l'));
                    reading.append('i');
                }
                continue;
            }
            char letter = iOrL ? 'i' : switch (c) {
                case '0' -> 'o';
                case '3', '€' -> 'e';
                case '4', '@' -> 'a';
                case '5', '$' -> 's';
                case '7', '+' -> 't';
                case '8' -> 'b';
                case '9' -> 'g';
                default -> c;
            };
            readings.forEach(reading -> reading.append(letter));
        }
        return readings.stream().map(StringBuilder::toString).toList();
    }
}
