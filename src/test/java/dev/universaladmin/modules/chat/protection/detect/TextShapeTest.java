package dev.universaladmin.modules.chat.protection.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Capital letters, stretched letters, similarity and the folding all detectors share. */
class TextShapeTest {

    private static final Set<String> ONLINE = Set.of("xx_killer_xx", "steve");

    @Test
    void foldingKeepsThePlaceOfEveryCharacter() {
        String message = "Ｈé\u200Bl·Straße Ö\u0308 🅐";
        FoldedText folded = FoldedText.of(message);
        assertEquals("hel.strasse ö a", folded.text());
        int strasse = folded.text().indexOf("strasse");
        assertEquals("Straße", folded.original(strasse, strasse + 7).of(message));
        assertEquals("é\u200B", folded.original(1, 2).of(message));
        assertEquals("🅐", folded.original(folded.length() - 1, folded.length()).of(message));
    }

    @Test
    void lookalikesAreReplacedOnlyIfEveryLetterHasATwin() {
        assertEquals("example", FoldedText.withoutLookalikes("ехаmрlе"));
        assertEquals(null, FoldedText.withoutLookalikes("привет"));
        assertEquals(null, FoldedText.withoutLookalikes("example"));
    }

    @Test
    void capitalsAreMeasuredWithoutPlayerNames() {
        assertEquals(100, CapitalLetters.percent("WARUM HÖRT MIR KEINER ZU", 10, ONLINE));
        assertEquals(0, CapitalLetters.percent("OK LOL", 10, ONLINE), "too short to be shouting");
        assertEquals(0, CapitalLetters.percent("XX_KILLER_XX komm zu STEVE bitte jetzt", 10, ONLINE));
        assertEquals(0, CapitalLetters.percent("12345 67890 !!!", 1, ONLINE));
        assertTrue(CapitalLetters.percent("Das Haus Im Wald Hat Fenster", 10, ONLINE) < 30);
        assertEquals(0, CapitalLetters.percent("これは日本語のメッセージです", 1, ONLINE));
        assertEquals(0, CapitalLetters.percent("&#FFAABBhallo &#CCDDEEleute", 10, ONLINE), "colour codes");
    }

    @Test
    void loweringKeepsNamesAndTheFirstLetter() {
        assertEquals("Hallo XX_KILLER_XX, wo bist du?", CapitalLetters.lowered("HALLO XX_KILLER_XX, WO BIST DU?", ONLINE));
        assertEquals("!! Über uns", CapitalLetters.lowered("!! ÜBER UNS", ONLINE));
        assertEquals("STEVE komm", CapitalLetters.lowered("STEVE KOMM", ONLINE));
        assertEquals("&#FFAABBkomm her", CapitalLetters.lowered("&#FFAABBKOMM HER", ONLINE));
    }

    @Test
    void findsTheSurplusOfStretchedLetters() {
        assertEquals("neeeeein", cut("neeeeeeeeeeein", 5));
        assertEquals("Neeeee", cut("NeEeEeEeEe", 5).replace('E', 'e'));
        assertEquals("was?????", cut("was??????????????", 5));
        assertEquals("10000000000", cut("10000000000", 5), "numbers may have many zeros");
        assertEquals("a          b", cut("a          b", 5));
        assertEquals("😀😀😀", cut("😀😀😀😀😀😀", 3));
        assertEquals("Aaaaaaaaa hi", cut("Aaaaaaaaa hi", 5, Set.of("aaaaaaaaa")), "a player name");
        assertEquals("hahahahahahaha", cut("hahahahahahaha", 5));
        for (String colour : List.of("Farbe #FFFFFF", "&#FFFFFFHallo", "<#AAAAAA>Name</#aaaaaa>", "&#000000&#FFFFFFhi")) {
            assertEquals(colour, cut(colour, 5));
        }
        assertEquals("#FFFFFFfffff", cut("#FFFFFFffffffffffffffff", 5));
        assertEquals("#gggggg".substring(0, 6), cut("#gggggg", 5));
    }

    @Test
    void similarMessagesAreRecognised() {
        assertTrue(similar("Verkaufe 5 Diamanten am Spawn", "verkaufe 5 DIAMANTEN am spawn!!!", 85));
        assertTrue(similar("Verkaufe 5 Diamanten am Spawn", "Verkaufe 6 Diamanten am Spawn", 85));
        assertTrue(similar("kommt alle zu mir jetzt asdf", "kommt alle zu mir jetzt qwe", 80));
        assertFalse(similar("Verkaufe Diamanten am Spawn", "Kaufe Holz in der Stadt", 85));
        assertFalse(similar("test1", "test2", 85), "short messages have to be the same");
        assertFalse(similar("ich gehe nach hause", "ich gehe nach unten", 85));
    }

    /** The banded edit distance has to agree with the textbook one. */
    @Test
    void similarityMatchesTheFullEditDistance() {
        Random random = new Random(42);
        for (int round = 0; round < 3000; round++) {
            String a = random(random, 1 + random.nextInt(24));
            String b = random.nextBoolean() ? random(random, 1 + random.nextInt(24)) : mutated(random, a);
            for (int percent : new int[] {50, 70, 85, 100}) {
                int allowed = Math.max(a.length(), b.length()) * (100 - percent) / 100;
                assertEquals(distance(a, b) <= allowed, Similarity.atLeast(a, b, percent), a + " / " + b + " at " + percent);
            }
        }
    }

    @Test
    void anotherNumberIsAnotherMessage() {
        assertTrue(sameMessage("Verkaufe 5 Diamanten am Spawn", "verkaufe 5 diamanten am Spawn!"));
        assertFalse(sameMessage("Verkaufe 5 Diamanten am Spawn", "Verkaufe 6 Diamanten am Spawn"));
        assertFalse(sameMessage("Verkaufe Diamanten am Spawn", "Verkaufe Diamanten am Spawn 1"));
    }

    private static boolean sameMessage(String a, String b) {
        return Similarity.sameMessage(Similarity.essence(FoldedText.of(a)), Similarity.essence(FoldedText.of(b)), 85);
    }

    private static boolean similar(String a, String b, int percent) {
        return Similarity.atLeast(Similarity.essence(FoldedText.of(a)), Similarity.essence(FoldedText.of(b)), percent);
    }

    private static String cut(String text, int max) {
        return cut(text, max, Set.of());
    }

    private static String cut(String text, int max, Set<String> names) {
        List<Span> surplus = StretchedLetters.surplus(text, max, names);
        StringBuilder result = new StringBuilder(text);
        for (int i = surplus.size() - 1; i >= 0; i--) {
            result.delete(surplus.get(i).start(), surplus.get(i).end());
        }
        return result.toString();
    }

    private static String random(Random random, int length) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < length; i++) {
            text.append((char) ('a' + random.nextInt(3)));
        }
        return text.toString();
    }

    private static String mutated(Random random, String text) {
        StringBuilder result = new StringBuilder(text);
        for (int i = 0; i < 3 && !result.isEmpty(); i++) {
            result.setCharAt(random.nextInt(result.length()), (char) ('a' + random.nextInt(3)));
        }
        return result.toString();
    }

    private static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) {
            for (int j = 0; j <= b.length(); j++) {
                d[i][j] = i == 0 ? j : j == 0 ? i : Math.min(Math.min(d[i - 1][j], d[i][j - 1]) + 1,
                        d[i - 1][j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
        }
        return d[a.length()][b.length()];
    }
}
