package dev.universaladmin.modules.chat.protection.detect;

import java.util.Locale;
import java.util.Set;

/**
 * Messages in capital letters. Names of online players do not count -
 * "XX_KILLER_XX komm" is not shouting - and neither do digits, symbols and
 * scripts without capitals.
 */
public final class CapitalLetters {

    private CapitalLetters() {
    }

    /** How many letters of {@code text} are capitals, in percent; 0 with fewer than {@code minLetters} letters. */
    public static int percent(String text, int minLetters, Set<String> playerNames) {
        int capitals = 0;
        int letters = 0;
        for (int i = 0; i < text.length(); ) {
            int name = nameEnd(text, i, playerNames);
            if (name > i) {
                i = name;
                continue;
            }
            int codePoint = text.codePointAt(i);
            if (Character.isUpperCase(codePoint)) {
                capitals++;
                letters++;
            } else if (Character.isLowerCase(codePoint)) {
                letters++;
            }
            i += Character.charCount(codePoint);
        }
        return letters == 0 || letters < minLetters ? 0 : Math.round(capitals * 100f / letters);
    }

    /** {@code text} in lower case, except for the names of online players and the first letter. */
    public static String lowered(String text, Set<String> playerNames) {
        StringBuilder result = new StringBuilder(text.length());
        boolean first = true;
        for (int i = 0; i < text.length(); ) {
            int name = nameEnd(text, i, playerNames);
            if (name > i) {
                result.append(text, i, name);
                first = false;
                i = name;
                continue;
            }
            int codePoint = text.codePointAt(i);
            int length = Character.charCount(codePoint);
            int lower = Character.toLowerCase(codePoint);
            boolean keep = first && Character.isLetter(codePoint) || Character.charCount(lower) != length;
            result.appendCodePoint(keep ? codePoint : lower);
            first &= !Character.isLetter(codePoint);
            i += length;
        }
        return result.toString();
    }

    /** The end of the player name that starts at {@code index}, or {@code index} if there is none. */
    static int nameEnd(String text, int index, Set<String> playerNames) {
        if (playerNames.isEmpty() || !isNameCharacter(text.charAt(index)) || index > 0 && isNameCharacter(text.charAt(index - 1))) {
            return index;
        }
        int end = index;
        while (end < text.length() && isNameCharacter(text.charAt(end))) {
            end++;
        }
        return playerNames.contains(text.substring(index, end).toLowerCase(Locale.ROOT)) ? end : index;
    }

    private static boolean isNameCharacter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_';
    }
}
