package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.chat.protection.detect.BlockedWords;
import dev.universaladmin.modules.chat.protection.detect.Effort;
import dev.universaladmin.modules.chat.protection.detect.Efforts;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * A book has up to a hundred pages, comes in one piece on the main thread,
 * and can be written again every second: no word list and no text may turn
 * that into a server that stands still.
 */
class BookSpeedTest {

    private static final int PAGES = 100;
    private static final int PAGE_LENGTH = 1024;
    /** A tick is 50 ms, and build machines are slower than servers. */
    private static final long LIMIT_MILLIS = 250;
    /** The first runs also compile; a server that just started is slow anyway. */
    private static final int ROUNDS = 5;

    private static final String SENTENCE = "wer hat lust auf ein event am spawn, ich verkaufe dort auch dias und eisen für 3.50 pro stück ok ";

    @Test
    void aBookNeverStopsTheServer() {
        Map<String, String> texts = new LinkedHashMap<>();
        texts.put("sentences", SENTENCE);
        texts.put("one letter", "a");
        texts.put("invisible", "a\u200B");
        texts.put("chinese", "\u4E00");
        texts.put("emoji", "\uD83D\uDE02");
        texts.put("broken emoji", "\uD83D");
        texts.put("ligature", "\uFDFA");
        texts.put("dots", "a.");
        texts.put("digits", "a1!|");
        texts.put("words with digits", "a1!l|bcd ");
        texts.put("cyrillic", "\u0430\u0435\u043E ");
        texts.put("umlauts", "\u00FCb\u00E4r ");
        texts.put("masked", "a*b#c%d ");
        texts.put("single letters", "a b c ");
        texts.put("different words", null);
        texts.put("different words with digits", null);
        Map<String, BlockedWords> lists = new LinkedHashMap<>();
        lists.put("empty", BlockedWords.EMPTY);
        lists.put("2000 words", list("", "", 2000));
        lists.put("500 *x*", list("*", "*", 500));
        lists.put("2000 *x*", list("*", "*", 2000));
        lists.put("2000 x*", list("", "*", 2000));
        lists.put("50 regexes", BlockedWords.of(new Random(3).ints(50, 'a', 'z' + 1)
                .mapToObj(c -> WordEntry.parse("regex:.+" + (char) c + ".+" + (char) c + ".*q\\d")).toList()));

        // Lists nobody writes on purpose, but nobody is warned of either: every entry has the same part, or one look costs hundreds of comparisons.
        lists.put("1000 *aa*..*", entries(1_000, word -> "*aa*" + word + "*"));
        lists.put("5000 a ...", entries(5_000, word -> "a " + word));
        String costly = "[" + new Random(4).ints(280, 0x4E00, 0x9FA5).distinct().mapToObj(Character::toString).collect(Collectors.joining()) + "]";
        lists.put("50 costly regexes", BlockedWords.of(IntStream.range(0, 50).mapToObj(i -> WordEntry.parse("regex:" + costly + "*x" + i)).toList()));

        List<String> slow = new ArrayList<>();
        StringBuilder report = new StringBuilder();
        lists.forEach((listName, list) -> texts.forEach((textName, text) -> {
            long millis = check(list, pages(textName, text), TextBefore.NOTHING);
            report.append(String.format("%-12s %-28s %4d ms%n", listName, textName, millis));
            if (millis > LIMIT_MILLIS) {
                slow.add(listName + ", " + textName + ": " + millis + " ms");
            }
        }));
        assertEquals(List.of(), slow, report::toString);
    }

    /** What is over the limit goes through, but an ordinary book is nowhere near it. */
    @Test
    void anOrdinaryBookIsCheckedToTheLastPage() {
        BlockedWords list = list("*", "*", 2000);
        List<String> pages = new ArrayList<>(List.of(pages("different words", null)));
        pages.set(PAGES - 1, "and here somebody is " + list.entries().getLast().line().replace("*", ""));
        Effort effort = Efforts.withoutClock();
        ChatProtection protection = protection(list);

        List<ChatProtection.Verdict> verdicts = pages.stream().map(page -> protection.check(message(page), TextBefore.NOTHING, effort)).toList();

        assertTrue(verdicts.getLast().changed());
    }

    /** Every find is compared with those in the book as it was: ten thousand on both sides, in another order. */
    @Test
    void aBookFullOfOldAddressesNeverStopsTheServerEither() {
        List<String> before = new ArrayList<>(List.of(pages("different words", null)));
        before.replaceAll(page -> page.replace(" ", ".com "));
        List<String> after = new ArrayList<>(before);
        Collections.shuffle(after, new Random(5));

        long millis = check(list("*", "*", 2000), after.toArray(String[]::new), new TextBefore(before));

        assertTrue(millis <= LIMIT_MILLIS, millis + " ms");
    }

    /** The milliseconds of the fastest of a few runs; once one is within the limit, that is the answer. */
    private static long check(BlockedWords list, String[] pages, TextBefore before) {
        long fastest = Long.MAX_VALUE;
        for (int round = 0; round < ROUNDS && fastest > LIMIT_MILLIS; round++) {
            ChatProtection protection = protection(list);
            Effort effort = new Effort();
            long start = worked();
            for (String page : pages) {
                protection.check(message(page), before, effort);
            }
            fastest = Math.min(fastest, (worked() - start) / 1_000_000);
        }
        return fastest;
    }

    /** What this thread has worked so far, in nanoseconds. Not the clock: on a busy machine it runs on while others have their turn. */
    private static long worked() {
        return ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
    }

    private static ChatProtection protection(BlockedWords list) {
        ProtectionFixture fixture = new ProtectionFixture();
        return new ChatProtection(fixture.settings, () -> list, fixture.clock);
    }

    private static ChatProtection.Message message(String page) {
        return new ChatProtection.Message(UUID.randomUUID(), page, Surface.BOOK, Set.of(), Set.of("somebody"));
    }

    private static String[] pages(String name, String text) {
        Random random = new Random(2);
        String[] pages = new String[PAGES];
        for (int page = 0; page < PAGES; page++) {
            StringBuilder written = new StringBuilder();
            while (written.length() < PAGE_LENGTH) {
                written.append(text != null ? text : word(random, 6 + random.nextInt(4)) + (name.endsWith("digits") ? "1!l| " : " "));
            }
            pages[page] = written.substring(0, PAGE_LENGTH);
        }
        return pages;
    }

    private static BlockedWords list(String before, String after, int size) {
        Random random = new Random(1);
        List<WordEntry> entries = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            entries.add(WordEntry.parse(before + word(random, 5 + random.nextInt(5)) + after));
        }
        return BlockedWords.of(entries);
    }

    private static BlockedWords entries(int size, UnaryOperator<String> line) {
        Random random = new Random(5);
        return BlockedWords.of(IntStream.range(0, size).mapToObj(i -> WordEntry.parse(line.apply(word(random, 5)))).toList());
    }

    private static String word(Random random, int length) {
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < length; i++) {
            word.append((char) ('a' + random.nextInt(26)));
        }
        return word.toString();
    }
}
