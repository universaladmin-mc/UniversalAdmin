package dev.universaladmin.modules.chat.protection.detect;

import java.util.List;

/**
 * One word of the word list, with {@code *} standing for any letters. An
 * umlaut also matches written out ("ö" as "oe"), and a letter typed three or
 * more times in a row matches one that the word has once or twice
 * ("fuuuuck").
 */
final class WordPattern {

    private static final char ANY = '*';

    private final List<String> forms;
    private final boolean wildcard;

    private WordPattern(List<String> forms, boolean wildcard) {
        this.forms = forms;
        this.wildcard = wildcard;
    }

    /** @param folded letters, digits and {@code *}, folded like a message */
    static WordPattern of(String folded) {
        String simple = folded.replaceAll("\\*{2,}", "*");
        String writtenOut = simple.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue");
        return new WordPattern(writtenOut.equals(simple) ? List.of(simple) : List.of(simple, writtenOut), simple.indexOf(ANY) >= 0);
    }

    /** The spellings of a word without {@code *}. */
    List<String> forms() {
        return forms;
    }

    boolean wildcard() {
        return wildcard;
    }

    boolean tooGeneral() {
        return wildcard && forms.getFirst().replace("*", "").length() < 2;
    }

    boolean matches(String word) {
        for (String form : forms) {
            if (wildcard ? glob(form, word) || globStretched(form, word) : sameWord(form, word)) {
                return true;
            }
        }
        return false;
    }

    /** Whether {@code word} is {@code form}, except for letters repeated three or more times. */
    static boolean sameWord(String form, String word) {
        int f = 0;
        int w = 0;
        while (f < form.length() && w < word.length()) {
            if (form.charAt(f) != word.charAt(w)) {
                return false;
            }
            int typed = run(word, w);
            int wanted = run(form, f);
            if (typed != wanted && (typed < 3 || typed < wanted)) {
                return false;
            }
            f += wanted;
            w += typed;
        }
        return f == form.length() && w == word.length();
    }

    /** {@code text} with every repeated letter once - equal for a word and its stretched forms. */
    static String squeezed(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            if (i == 0 || text.charAt(i) != text.charAt(i - 1)) {
                result.append(text.charAt(i));
            }
        }
        return result.toString();
    }

    /** {@code text} with every run of three or more letters cut to {@code keep}; {@code text} itself if there is none. */
    static String shortened(String text, int keep) {
        StringBuilder result = null;
        for (int i = 0; i < text.length(); ) {
            int length = run(text, i);
            if (length >= 3 && result == null) {
                result = new StringBuilder(text.length()).append(text, 0, i);
            }
            if (result != null) {
                result.append(text, i, i + (length >= 3 ? keep : length));
            }
            i += length;
        }
        return result == null ? text : result.toString();
    }

    private static boolean globStretched(String pattern, String word) {
        String once = shortened(word, 1);
        return !once.equals(word) && (glob(pattern, once) || glob(pattern, shortened(word, 2)));
    }

    /** {@code *} matches any number of characters. At worst pattern times text, never exponential. */
    static boolean glob(String pattern, String text) {
        int p = 0;
        int t = 0;
        int star = -1;
        int resume = 0;
        while (t < text.length()) {
            if (p < pattern.length() && pattern.charAt(p) == ANY) {
                star = p++;
                resume = t;
            } else if (p < pattern.length() && pattern.charAt(p) == text.charAt(t)) {
                p++;
                t++;
            } else if (star >= 0) {
                p = star + 1;
                t = ++resume;
            } else {
                return false;
            }
        }
        while (p < pattern.length() && pattern.charAt(p) == ANY) {
            p++;
        }
        return p == pattern.length();
    }

    private static int run(String text, int from) {
        int end = from + 1;
        while (end < text.length() && text.charAt(end) == text.charAt(from)) {
            end++;
        }
        return end - from;
    }
}
