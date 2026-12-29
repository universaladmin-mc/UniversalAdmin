package dev.universaladmin.modules.chat.protection.detect;

/** Whether two messages say the same: what is left of them without capitals, accents, signs and spaces, and how much of it differs. */
public final class Similarity {

    private Similarity() {
    }

    /** The letters and digits of a message, which is what {@link #percent} compares. */
    public static String essence(FoldedText message) {
        String text = FoldedText.withoutUmlauts(message.text());
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                result.append(text.charAt(i));
            }
        }
        return result.toString();
    }

    /** Whether an essence is one word of thanks or greeting, also stretched - what people say to one after the other. */
    public static boolean courtesy(String essence) {
        return ChatWords.courtesy(WordPattern.squeezed(essence));
    }

    /** How many letters an essence has - digits do not make a message. */
    public static int letters(String essence) {
        int letters = 0;
        for (int i = 0; i < essence.length(); i++) {
            if (Character.isLetter(essence.charAt(i))) {
                letters++;
            }
        }
        return letters;
    }

    /**
     * Whether two essences are the same message: alike enough, and with the
     * same numbers - "at 100 64 200" and "at 150 64 200" are two places.
     */
    public static boolean sameMessage(String a, String b, int percent) {
        return a.equals(b) || digits(a).equals(digits(b)) && atLeast(a, b, percent);
    }

    private static String digits(String essence) {
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < essence.length(); i++) {
            if (Character.isDigit(essence.charAt(i))) {
                digits.append(essence.charAt(i));
            }
        }
        return digits.toString();
    }

    /**
     * Whether at least {@code percent} of the longer essence is the same, by
     * the number of letters to change, add or remove. Stops as soon as too
     * many are different, so very different messages cost next to nothing.
     */
    public static boolean atLeast(String a, String b, int percent) {
        if (a.equals(b)) {
            return true;
        }
        int longer = Math.max(a.length(), b.length());
        int allowed = longer * (100 - percent) / 100;
        if (allowed == 0 || Math.abs(a.length() - b.length()) > allowed) {
            return false;
        }
        // Edit distance, only in the band around the diagonal that can stay below the limit.
        int beyond = allowed + 1;
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = Math.min(j, beyond);
        }
        for (int i = 1; i <= a.length(); i++) {
            int from = Math.max(1, i - allowed);
            int to = Math.min(b.length(), i + allowed);
            current[from - 1] = from == 1 ? Math.min(i, beyond) : beyond;
            int best = current[from - 1];
            for (int j = from; j <= to; j++) {
                int change = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                int step = Math.min(j < i + allowed ? previous[j] : beyond, current[j - 1]) + 1;
                current[j] = Math.min(beyond, Math.min(change, step));
                best = Math.min(best, current[j]);
            }
            if (best > allowed) {
                return false;
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()] <= allowed;
    }
}
