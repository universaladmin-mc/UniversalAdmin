package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The same letter or sign many times in a row: "neeeeeeeein", "!!!!!!!!!!".
 * Digits and spaces may repeat, and so may the letters of a colour code
 * ("#FFFFFF") - it would stop being one.
 */
public final class StretchedLetters {

    private StretchedLetters() {
    }

    /** The surplus of every run longer than {@code max} - cutting these parts out leaves {@code max} of each. */
    public static List<Span> surplus(String text, int max, Set<String> playerNames) {
        List<Span> spans = new ArrayList<>();
        for (int i = 0; i < text.length(); ) {
            int fixed = CapitalLetters.fixedEnd(text, i, playerNames);
            if (fixed > i) {
                i = fixed;
                continue;
            }
            int codePoint = text.codePointAt(i);
            int width = Character.charCount(codePoint);
            int folded = Character.toLowerCase(codePoint);
            int end = i + width;
            while (end < text.length() && Character.toLowerCase(text.codePointAt(end)) == folded) {
                end += Character.charCount(text.codePointAt(end));
            }
            if (!Character.isDigit(codePoint) && !Character.isWhitespace(codePoint) && (end - i) / width > max) {
                spans.add(new Span(i + max * width, end));
            }
            i = end;
        }
        return spans;
    }
}
