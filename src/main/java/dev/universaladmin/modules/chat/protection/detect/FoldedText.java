package dev.universaladmin.modules.chat.protection.detect;

import java.text.Normalizer;
import java.util.Arrays;

/**
 * A message as the detectors read it: lower case, without accents, invisible
 * characters and "fancy" letters (full width, mathematical, small caps), and
 * with every kind of space as a plain space - so that a rule has to know a
 * word only once. German umlauts stay, because they tell words apart
 * ("schwül" is not "schwul"); {@link #withoutUmlauts} drops them where a rule
 * wants that too.
 *
 * <p>Every character remembers where it came from, so that what a detector
 * found can be marked in the message as it was typed.
 */
public final class FoldedText {

    private static final int LONGEST_LIGATURE = 6;

    private final String text;
    private final int[] starts;
    private final int[] ends;

    private FoldedText(String text, int[] starts, int[] ends) {
        this.text = text;
        this.starts = starts;
        this.ends = ends;
    }

    public static FoldedText of(String original) {
        Builder builder = new Builder(original.length());
        for (int i = 0; i < original.length(); ) {
            int codePoint = original.codePointAt(i);
            int end = i + Character.charCount(codePoint);
            fold(builder, codePoint, i, end);
            i = end;
        }
        return builder.build();
    }

    /** The folded form of {@code text} alone, for words that are compared with folded messages. */
    public static String fold(String text) {
        return of(text).text();
    }

    /** {@code text} with ä, ö and ü as a, o and u. */
    public static String withoutUmlauts(String text) {
        if (text.indexOf('ä') < 0 && text.indexOf('ö') < 0 && text.indexOf('ü') < 0) {
            return text;
        }
        return text.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u');
    }

    /**
     * {@code text} with Cyrillic and Greek letters that look like Latin ones
     * replaced by those, or {@code null} if it has none or also has letters
     * without a Latin twin - then it is a word of that language, not a
     * disguise.
     */
    public static String withoutLookalikes(String text) {
        char[] result = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x0250 || !Character.isLetter(c)) {
                continue;
            }
            char latin = latinTwin(c);
            if (latin == 0) {
                return null;
            }
            if (result == null) {
                result = text.toCharArray();
            }
            result[i] = latin;
        }
        return result == null ? null : new String(result);
    }

    public String text() {
        return text;
    }

    public int length() {
        return text.length();
    }

    public char charAt(int index) {
        return text.charAt(index);
    }

    /** The part of the original message behind the folded characters {@code from} (inclusive) to {@code to} (exclusive). */
    public Span original(int from, int to) {
        return new Span(starts[from], ends[to - 1]);
    }

    private static void fold(Builder builder, int codePoint, int start, int end) {
        if (codePoint < 0x80) {
            if (codePoint <= ' ' || codePoint == 0x7F) {
                builder.append(' ', start, end);
            } else {
                builder.append((char) (codePoint >= 'A' && codePoint <= 'Z' ? codePoint + 32 : codePoint), start, end);
            }
            return;
        }
        if (codePoint == 0x3164 || codePoint == 0x115F || codePoint == 0x1160 || codePoint == 0xFFA0) {
            // Letters without a glyph - the usual trick for "empty" names and gaps.
            builder.extend(end);
            return;
        }
        String special = special(codePoint);
        if (special != null) {
            builder.append(special, start, end);
            return;
        }
        String decomposed = Normalizer.normalize(new String(Character.toChars(codePoint)), Normalizer.Form.NFKD);
        if (decomposed.length() > LONGEST_LIGATURE) {
            // Whole sentences in one character: a page of them would be eighteen pages of text.
            builder.append(Character.toString(codePoint), start, end);
            return;
        }
        for (int i = 0; i < decomposed.length(); ) {
            int part = decomposed.codePointAt(i);
            i += Character.charCount(part);
            foldPart(builder, part, start, end);
        }
    }

    private static void foldPart(Builder builder, int part, int start, int end) {
        switch (Character.getType(part)) {
            case Character.NON_SPACING_MARK, Character.ENCLOSING_MARK -> {
                if (part == 0x0308) {
                    builder.umlautLast();
                }
                builder.extend(end);
            }
            case Character.FORMAT -> builder.extend(end);
            case Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.CONTROL ->
                    builder.append(' ', start, end);
            default -> {
                String special = part < 0x80 ? null : special(part);
                if (special != null) {
                    builder.append(special, start, end);
                } else {
                    for (char c : Character.toChars(Character.toLowerCase(part))) {
                        builder.append(c, start, end);
                    }
                }
            }
        }
    }

    /** Characters Unicode does not decompose into what they stand for. */
    private static String special(int codePoint) {
        return switch (codePoint) {
            case 'ß', 0x1E9E -> "ss";
            case 'æ', 'Æ' -> "ae";
            case 'œ', 'Œ' -> "oe";
            case 'ø', 'Ø' -> "o";
            case 'ł', 'Ł' -> "l";
            case 'đ', 'Đ', 'ð', 'Ð' -> "d";
            case 'ı' -> "i";
            // Dots of other scripts, used to write addresses that do not look like one.
            case 0x3002, 0xFF61, 0x2024, 0x2027, 0x00B7, 0x2219, 0x22C5, 0x30FB -> ".";
            case 0x2018, 0x2019, 0x201B, 0x02BC, 0x00B4 -> "'";
            // Small capitals.
            case 0x1D00 -> "a";
            case 0x0299 -> "b";
            case 0x1D04 -> "c";
            case 0x1D05 -> "d";
            case 0x1D07 -> "e";
            case 0xA730 -> "f";
            case 0x0262 -> "g";
            case 0x029C -> "h";
            case 0x026A -> "i";
            case 0x1D0A -> "j";
            case 0x1D0B -> "k";
            case 0x029F -> "l";
            case 0x1D0D -> "m";
            case 0x0274 -> "n";
            case 0x1D0F -> "o";
            case 0x1D18 -> "p";
            case 0x0280 -> "r";
            case 0xA731 -> "s";
            case 0x1D1B -> "t";
            case 0x1D1C -> "u";
            case 0x1D20 -> "v";
            case 0x1D21 -> "w";
            case 0x028F -> "y";
            case 0x1D22 -> "z";
            default -> {
                // Letters in circles and squares: 🅐, 🅰.
                if (codePoint >= 0x1F150 && codePoint <= 0x1F169) {
                    yield String.valueOf((char) ('a' + codePoint - 0x1F150));
                }
                if (codePoint >= 0x1F170 && codePoint <= 0x1F189) {
                    yield String.valueOf((char) ('a' + codePoint - 0x1F170));
                }
                yield null;
            }
        };
    }

    private static char latinTwin(char c) {
        return switch (c) {
            case 'а', 'α' -> 'a';
            case 'в', 'β' -> 'b';
            case 'с' -> 'c';
            case 'ԁ' -> 'd';
            case 'е', 'ε', 'є' -> 'e';
            case 'ɡ' -> 'g';
            case 'н', 'һ' -> 'h';
            case 'і', 'ι' -> 'i';
            case 'ј' -> 'j';
            case 'к', 'κ' -> 'k';
            case 'ӏ' -> 'l';
            case 'м' -> 'm';
            case 'η' -> 'n';
            case 'о', 'ο' -> 'o';
            case 'р', 'ρ' -> 'p';
            case 'ԛ' -> 'q';
            case 'г' -> 'r';
            case 'ѕ' -> 's';
            case 'т', 'τ' -> 't';
            case 'υ' -> 'u';
            case 'ν' -> 'v';
            case 'ԝ', 'ω' -> 'w';
            case 'х', 'χ' -> 'x';
            case 'у', 'γ' -> 'y';
            default -> 0;
        };
    }

    private static final class Builder {

        private final StringBuilder text;
        private int[] starts;
        private int[] ends;

        Builder(int capacity) {
            this.text = new StringBuilder(capacity);
            this.starts = new int[Math.max(16, capacity)];
            this.ends = new int[Math.max(16, capacity)];
        }

        void append(char c, int start, int end) {
            int index = text.length();
            if (index == starts.length) {
                starts = Arrays.copyOf(starts, index * 2);
                ends = Arrays.copyOf(ends, index * 2);
            }
            starts[index] = start;
            ends[index] = end;
            text.append(c);
        }

        void append(String part, int start, int end) {
            for (int i = 0; i < part.length(); i++) {
                append(part.charAt(i), start, end);
            }
        }

        /** Counts an invisible character to the one before it. */
        void extend(int end) {
            if (!text.isEmpty()) {
                ends[text.length() - 1] = end;
            }
        }

        /** Two dots above the last letter: makes it an umlaut if German has it. */
        void umlautLast() {
            int last = text.length() - 1;
            if (last < 0) {
                return;
            }
            switch (text.charAt(last)) {
                case 'a' -> text.setCharAt(last, 'ä');
                case 'o' -> text.setCharAt(last, 'ö');
                case 'u' -> text.setCharAt(last, 'ü');
                default -> { }
            }
        }

        FoldedText build() {
            int length = text.length();
            return new FoldedText(text.toString(), Arrays.copyOf(starts, length), Arrays.copyOf(ends, length));
        }
    }
}
