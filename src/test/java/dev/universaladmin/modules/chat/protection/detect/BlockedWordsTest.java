package dev.universaladmin.modules.chat.protection.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BlockedWordsTest {

    /** What a server owner would really write into the file, so that the harmless sentences mean something. */
    private static final BlockedWords LIST = words("shit", "ass", "asshole", "fuck*", "cunt", "hell", "cum", "tit", "nazi*", "kill yourself",
            "scheiße", "arsch", "arschloch", "hure", "hurensohn", "schwul", "fotze", "möse", "wix*", "penis", "spast", "sex", "bastard");

    @ParameterizedTest
    @ValueSource(strings = {
        // English
        "I live in Scunthorpe", "my assistant passes the class", "a classic assassin mass", "push it to the limit", "push.it now", "he'll be back, we'll see",
        "she'll sell shells", "shell and hello", "document the circumstances", "accumulate titanium", "the title is fine", "Essex and Sussex",
        "I bought an A55 phone", "take the a55 to the base", "give me 5 as fast as you can", "as soon as possible", "the push is hitting us", "push it",
        "this hit was good", "hi there", "a b c d e f g", "x y z 1 2 3", "u r a nice guy", "i n t e r e s t i n g", "1 2 3 4 5", "sh... be quiet",
        "10*20 is 200", "a*b*c", "2+2=4", "use / as a slash", "kill the zombie yourself", "kill it, yourself", "Pen is on the table", "the pen is mine", "analysis",
        "therapist", "cocktail and cockpit", "grape", "night", "shiitake mushrooms", "Dickens", "bass guitar", "grass is green", "embassy", "sextant", "Middlesex",
        // German
        "das ist schwül heute", "schwüles Wetter", "eine Klasse Masse Kasse", "Assistent und Klassenarbeit", "die Marsch-Truppe", "Barsch angeln", "Harsche Worte",
        "Tschechien", "Mose teilt das Meer", "ich höre dich", "Wichtel und Wicht", "Sextett", "sechs Schafe", "wir müssen warten", "das ist hell genug? Helligkeit 15",
        "Heller Stein", "spaßig", "der Spaten", "Titel und Titan", "ich hab 5 Eier", "3 a.m. bis 5 p.m.", "Schachtel", "Bastarbeit", "a s d f", "w a s d zum laufen",
    })
    void leavesHarmlessSentencesAlone(String message) {
        BlockedWords list = message.contains("hell genug") ? words("hells", "hel") : LIST;
        assertEquals(List.of(), find(list, message), message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "shit|shit|shit", "SHIT!|SHIT|shit", "so ein Shit.|Shit|shit", "sh1t|sh1t|shit", "$hit|$hit|shit", "sh!t|sh!t|shit", "5h1t|5h1t|shit", "@ss|@ss|ass",
        "@$$hole|@$$hole|asshole", "a55hole|a55hole|asshole", "shiiiiiit|shiiiiiit|shit", "SHHHHIIIIITTT|SHHHHIIIIITTT|shit", "s h i t|s h i t|shit",
        "you s h i t|s h i t|shit", "u r a s h i t|s h i t|shit", "s.h.i.t|s.h.i.t|shit", "s-h-i-t|s-h-i-t|shit", "s_h_i_t|s_h_i_t|shit", "sh-it|sh-it|shit",
        "s  h  i  t|s  h  i  t|shit", "sh*t|sh*t|shit", "s**t|s**t|shit", "shít|shít|shit", "ѕhіt|ѕhіt|shit", "ｓｈｉｔ|ｓｈｉｔ|shit", "ꜱʜɪᴛ|ꜱʜɪᴛ|shit", "🅢🅗🅘🅣|🅢🅗🅘🅣|shit",
        "sh\u200Bit|sh\u200Bit|shit", "s\u0336h\u0336i\u0336t\u0336|s\u0336h\u0336i\u0336t\u0336|shit", "FUCKING|FUCKING|fuck*", "fück dich|fück|fuck*", "f u c k i n g|f u c k i n g|fuck*",
        "f.u.c.k.e.r|f.u.c.k.e.r|fuck*", "fuuuuuck|fuuuuuck|fuck*", "phuck fu©k fuck|fuck|fuck*", "h3ll|h3ll|hell", "he11|he11|hell", "hel1|hel1|hell",
        "Scheiße|Scheiße|scheiße", "scheisse|scheisse|scheiße", "SCHEISSE|SCHEISSE|scheiße", "sche1ße|sche1ße|scheiße", "Ärsch|Ärsch|arsch", "4rsch|4rsch|arsch",
        "Möse|Möse|möse", "moese|moese|möse", "Mo\u0308se|Mo\u0308se|möse", "kill yourself|kill yourself|kill yourself", "KILL  YOURSELF!|KILL  YOURSELF|kill yourself",
        "kill-yourself|kill-yourself|kill yourself", "du Hurensohn!!!|Hurensohn|hurensohn", "(arschloch)|arschloch|arschloch", "\"arsch\"|arsch|arsch",
        "schwul|schwul|schwul", "p e n 1 s|p e n 1 s|penis",
    })
    void findsWordsAndTheirDisguises(String message, String part, String entry) {
        List<BlockedWords.Match> found = find(LIST, message);
        assertEquals(entry, found.stream().map(BlockedWords.Match::entry).findFirst().orElse("nothing"), message);
        assertTrue(found.stream().anyMatch(match -> match.span().of(message).equals(part)), message + " -> " + found);
    }

    @Test
    void anEntryWithoutAStarIsAWholeWordOnly() {
        assertEquals(1, find(words("cunt"), "cunt").size());
        assertEquals(0, find(words("cunt"), "Scunthorpe").size());
        assertEquals(1, find(words("*cunt*"), "Scunthorpe").size());
        assertEquals(1, find(words("cunt*"), "cunts").size());
        assertEquals(0, find(words("cunt*"), "Scunthorpe").size());
    }

    @Test
    void exceptionsWinOverEverything() {
        BlockedWords list = words("*cunt*", "!scunthorpe", "!Schwul");
        assertEquals(0, find(list, "Scunthorpe").size());
        assertEquals(1, find(list, "cunts from Scunthorpe").size());
    }

    @Test
    void theNameOfAnOnlinePlayerIsNotABlockedWord() {
        assertEquals(List.of(), LIST.find("hi Bad_Ass_99!", FoldedText.of("hi Bad_Ass_99!"), Set.of("bad_ass_99")));
        assertEquals(1, find(LIST, "hi Bad_Ass_99!").size());
    }

    @Test
    void cyrillicWordsStayCyrillic() {
        assertEquals(0, find(words("cop"), "сорока летит").size());
        assertEquals(1, find(words("плохо"), "это ПЛОХО!").size());
    }

    @Test
    void regularExpressionsLookAtTheTextAsTyped() {
        BlockedWords list = words("regex:\\bfree\\s+(vbucks|robux)\\b");
        List<BlockedWords.Match> found = find(list, "get FREE   Robux now");
        assertEquals("FREE   Robux", found.getFirst().span().of("get FREE   Robux now"));
        assertEquals("regex:\\bfree\\s+(vbucks|robux)\\b", found.getFirst().entry());
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", "**", "*a*", "a*", "", "   ", "!!!", "regex:", "regex:(", "regex:a*", "regex:(a|)", "regex:(?:){99999}{99999}", "!two words"})
    void refusesEntriesThatWouldBlockEverythingOrNothing(String line) {
        assertThrows(IllegalArgumentException.class, () -> WordEntry.parse(line));
    }

    @Test
    void aPatternThatWouldHangTheServerIsSwitchedOff() {
        BlockedWords list = words("regex:(a+)+b", "regex:(x|x)*y", "regex:(.*)*=(.*)*z", "bad");
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            for (int i = 0; i < 200; i++) {
                find(list, "a".repeat(256));
                find(list, "x".repeat(256));
            }
        });
        assertTrue(list.disabledExpressions().contains("regex:(a+)+b"), list.disabledExpressions().toString());
        assertEquals(1, find(list, "bad").size(), "the rest of the list still works");
    }

    @Test
    void staysFastWithALongListAndNastyInput() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 5000; i++) {
            String word = Integer.toString(i * 7919 + 100_000, 26).replaceAll("[0-9]", "q");
            lines.add(i % 5 == 0 ? "*" + word + "*" : word);
        }
        BlockedWords list = words(lines.toArray(String[]::new));
        List<String> nasty = List.of("a ".repeat(128), "1".repeat(256), "l1!|".repeat(64), "s.h.i.t.".repeat(32), "*#".repeat(128), "@$".repeat(128),
                "a".repeat(256), "ab".repeat(128), "é".repeat(256), "a*b*c*".repeat(40), "\u0336".repeat(256), "ﷺ".repeat(256));
        nasty.forEach(message -> find(list, message));
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            for (int i = 0; i < 20; i++) {
                nasty.forEach(message -> find(list, message));
            }
        });
    }

    private static BlockedWords words(String... lines) {
        return BlockedWords.of(Arrays.stream(lines).map(WordEntry::parse).toList());
    }

    private static List<BlockedWords.Match> find(BlockedWords list, String message) {
        return list.find(message, FoldedText.of(message), Set.of());
    }
}
