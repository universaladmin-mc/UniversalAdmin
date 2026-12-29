package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Which words of a list match a word of a message, without trying them one by
 * one: whole words by a hash lookup, those with {@code *} by looking for
 * their longest part ({@link LiteralSearch}).
 */
final class WordIndex {

    /** One spelling of a listed word; {@code rank} is the place of its entry in the list. */
    private record Item(int rank, String form, WordEntry entry) {
    }

    /**
     * A spelling with {@code *}.
     *
     * @param literal its longest part without {@code *}
     * @param simple  whether that is its only part
     */
    private record Wild(Item item, String literal, boolean atStart, boolean atEnd, boolean simple) {

        static Wild of(Item item) {
            String longest = "";
            int parts = 0;
            for (String part : item.form().split("\\*")) {
                parts += part.isEmpty() ? 0 : 1;
                longest = part.length() > longest.length() ? part : longest;
            }
            return new Wild(item, longest, item.form().charAt(0) != '*', item.form().charAt(item.form().length() - 1) != '*', parts == 1);
        }

        /** Whether it matches a {@code word} that has its {@link #literal} up to {@code end}. */
        boolean matches(String word, int end) {
            return simple ? (!atStart || end == literal.length()) && (!atEnd || end == word.length())
                    : WordPattern.glob(item.form(), word);
        }
    }

    private static final Comparator<Item> BY_RANK = Comparator.comparingInt(Item::rank);

    /** By their squeezed form, so that stretched ones are found with one lookup. */
    private final Map<String, List<Item>> whole = new HashMap<>();
    private final Map<Integer, List<Item>> wholeByLength = new HashMap<>();
    private final List<Wild> wild = new ArrayList<>();
    /** Those with one part, by its first letter, for masked words. */
    private final Map<Character, List<Wild>> wildByLetter = new HashMap<>();
    private final LiteralSearch literals;
    private final boolean empty;

    /** @param entries what to find, by the first word of each */
    WordIndex(List<WordEntry> entries) {
        for (int rank = 0; rank < entries.size(); rank++) {
            WordEntry entry = entries.get(rank);
            WordPattern word = entry.words().getFirst();
            for (String form : word.forms()) {
                Item item = new Item(rank, form, entry);
                if (word.wildcard()) {
                    Wild added = Wild.of(item);
                    wild.add(added);
                    if (added.simple()) {
                        wildByLetter.computeIfAbsent(added.literal().charAt(0), key -> new ArrayList<>()).add(added);
                    }
                } else {
                    whole.computeIfAbsent(WordPattern.squeezed(form), key -> new ArrayList<>()).add(item);
                    wholeByLength.computeIfAbsent(form.length(), key -> new ArrayList<>()).add(item);
                }
            }
        }
        this.literals = new LiteralSearch(wild.stream().map(Wild::literal).toList());
        this.empty = entries.isEmpty();
    }

    boolean isEmpty() {
        return empty;
    }

    /** The first entry that matches {@code word} - those without {@code *} before the others - or {@code null}. */
    WordEntry first(String word, boolean withWildcards, Effort effort) {
        if (empty) {
            return null;
        }
        effort.spend(word.length());
        for (Item candidate : whole.getOrDefault(WordPattern.squeezed(word), List.of())) {
            effort.spend(candidate.form().length());
            if (WordPattern.sameWord(candidate.form(), word)) {
                return candidate.entry();
            }
            if (effort.exhausted()) {
                return null;
            }
        }
        if (!withWildcards || wild.isEmpty()) {
            return null;
        }
        Item[] first = new Item[1];
        eachWild(word, effort, item -> first[0] = first[0] == null || item.rank() < first[0].rank() ? item : first[0]);
        return first[0] == null ? null : first[0].entry();
    }

    /** Every entry that matches {@code word}, in the order of the list. */
    List<WordEntry> all(String word, Effort effort) {
        TreeSet<Item> found = new TreeSet<>(BY_RANK);
        effort.spend(word.length());
        for (Item candidate : whole.getOrDefault(WordPattern.squeezed(word), List.of())) {
            effort.spend(candidate.form().length());
            if (effort.exhausted()) {
                break;
            }
            if (WordPattern.sameWord(candidate.form(), word)) {
                found.add(candidate);
            }
        }
        eachWild(word, effort, found::add);
        return found.stream().map(Item::entry).toList();
    }

    private interface Found {
        void item(Item item);
    }

    private void eachWild(String word, Effort effort, Found found) {
        if (wild.isEmpty()) {
            return;
        }
        searchWild(word, effort, found);
        String once = WordPattern.shortened(word, 1);
        if (!once.equals(word)) {
            searchWild(once, effort, found);
            searchWild(WordPattern.shortened(word, 2), effort, found);
        }
    }

    private void searchWild(String word, Effort effort, Found found) {
        effort.spend(word.length());
        literals.find(word, (literal, end) -> {
            Wild candidate = wild.get(literal);
            effort.spend(candidate.simple() ? 1 : word.length());
            if (effort.exhausted()) {
                return false;
            }
            if (candidate.matches(word, end)) {
                found.item(candidate.item());
            }
            return true;
        });
    }

    /**
     * The first entry that {@code word} can stand for if every masked letter
     * ({@code sh*t}) is any letter, or {@code null}. For an entry with
     * {@code *}, the first and the last letter of its part have to be typed,
     * or "gr*ss" would be a disguise of {@code *ass*}.
     */
    WordEntry masked(String word, Effort effort) {
        for (Item candidate : wholeByLength.getOrDefault(word.length(), List.of())) {
            effort.spend(2);
            if (effort.exhausted()) {
                return null;
            }
            if (sameExceptMasks(candidate.form(), word, 0)) {
                return candidate.entry();
            }
        }
        Item first = null;
        for (int start = 0; start < word.length(); start++) {
            for (Wild candidate : wildByLetter.getOrDefault(word.charAt(start), List.of())) {
                effort.spend(2);
                if (effort.exhausted()) {
                    return first == null ? null : first.entry();
                }
                int end = start + candidate.literal().length();
                boolean fits = end <= word.length() && (!candidate.atStart() || start == 0) && (!candidate.atEnd() || end == word.length());
                if (fits && !isMask(word.charAt(end - 1)) && sameExceptMasks(candidate.literal(), word, start)
                        && (first == null || candidate.item().rank() < first.rank())) {
                    first = candidate.item();
                }
            }
        }
        return first == null ? null : first.entry();
    }

    private static boolean sameExceptMasks(String form, String word, int from) {
        for (int i = 0; i < form.length(); i++) {
            char c = word.charAt(from + i);
            if (!isMask(c) && c != form.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    static boolean isMask(char c) {
        return c == '*' || c == '#' || c == '%';
    }
}
