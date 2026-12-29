package dev.universaladmin.modules.chat.protection.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** When a check stops, on a clock that moves on by the same time whenever somebody looks at it. */
class EffortTest {

    private long now;
    private int looks;

    /** @param millis what {@link Effort#STEPS} characters cost */
    private Effort effort(int millis) {
        return new Effort(Effort.LIMIT, () -> {
            looks++;
            return now += TimeUnit.MILLISECONDS.toNanos(millis);
        });
    }

    private static List<BlockedWords.Match> find(BlockedWords words, String text, Effort effort) {
        return words.find(text, FoldedText.of(text), Set.of(), effort);
    }

    private static BlockedWords list(String... entries) {
        return BlockedWords.of(List.of(entries).stream().map(WordEntry::parse).toList());
    }

    @Test
    void stopsAfterOneTickHoweverLittleWasLookedAt() {
        Effort effort = effort(20);

        for (int i = 0; i < 3; i++) {
            effort.spend(Effort.STEPS);
            assertFalse(effort.exhausted(), "after " + 20 * i + " ms");
        }
        effort.spend(Effort.STEPS);

        assertTrue(effort.exhausted());
        assertTrue(effort.outOfTime());
    }

    /** A server that just started is slow, and what needs next to nothing is not the reason. */
    @Test
    void anOrdinaryMessageIsDoneBeforeTheClockMatters() {
        Effort effort = effort(1_000);

        assertEquals(1, find(list("badword", "*idiot*", "very bad", "regex:n[o0]+b"), "wer hat lust auf ein event am spawn, du badword", effort).size());
        assertEquals(0, looks);
    }

    @Test
    void stopsInTheMiddleOfAWord() {
        String[] entries = new String[1_000];
        for (int i = 0; i < entries.length; i++) {
            entries[i] = "*aa*" + Integer.toString(i, 26).replaceAll("[0-9]", "z") + "q*";
        }

        find(list(entries), "a".repeat(1_000), effort(20));

        // Whatever is spent after the fourth look is not looked at: a thousand entries in a thousand places are a million.
        assertTrue(looks <= 10, () -> looks + " looks at the clock");
    }

    @Test
    void stopsInTheMiddleOfAnExpressionAndSkipsTheOthers() {
        List<String> switchedOff = new ArrayList<>();
        BlockedWords list = BlockedWords.of(List.of(WordEntry.parse("regex:.+a.+b.*q\\d"), WordEntry.parse("regex:free nitro")), switchedOff::add);

        List<BlockedWords.Match> found = find(list, "ab ".repeat(300) + "free nitro", effort(20));

        assertEquals(List.of(), found);
        assertTrue(looks <= 5, () -> looks + " looks at the clock");
        assertEquals(List.of(), switchedOff);
    }

    /** It takes the clock, too, but nothing says that the expression was the reason. */
    @Test
    void aBusyServerSwitchesNoExpressionOff() {
        List<String> switchedOff = new ArrayList<>();
        BlockedWords list = BlockedWords.of(List.of(WordEntry.parse("regex:.+a.+b.*q\\d")), switchedOff::add);
        for (int i = 0; i < 10; i++) {
            find(list, "ab ".repeat(10), effort(1_000));
        }
        assertEquals(List.of(), switchedOff);

        BlockedWords exploding = BlockedWords.of(List.of(WordEntry.parse("regex:a*a*a*a*a*b")), switchedOff::add);
        for (int i = 0; i < 3; i++) {
            find(exploding, "a".repeat(32), effort(5));
        }
        assertEquals(List.of("regex:a*a*a*a*a*b"), switchedOff);
    }
}
