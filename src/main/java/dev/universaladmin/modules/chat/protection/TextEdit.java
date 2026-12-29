package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.modules.chat.protection.detect.Span;
import java.util.Comparator;
import java.util.List;

/** Replaces the characters {@code start} (inclusive) to {@code end} (exclusive) of a text. */
public record TextEdit(int start, int end, String replacement) {

    /** Stars for every character of {@code spans} except spaces - the text keeps its length and its line breaks. */
    static List<TextEdit> stars(String text, List<Span> spans) {
        return Span.merged(spans).stream().map(span -> {
            StringBuilder stars = new StringBuilder(span.of(text));
            for (int i = 0; i < stars.length(); i++) {
                if (!Character.isWhitespace(stars.charAt(i))) {
                    stars.setCharAt(i, '*');
                }
            }
            return new TextEdit(span.start(), span.end(), stars.toString());
        }).toList();
    }

    static List<TextEdit> cuts(List<Span> spans) {
        return spans.stream().map(span -> new TextEdit(span.start(), span.end(), "")).toList();
    }

    /** {@code text} with every edit made; they must not overlap. */
    static String apply(String text, List<TextEdit> edits) {
        StringBuilder result = new StringBuilder(text);
        edits.stream().sorted(Comparator.comparingInt(TextEdit::start).reversed())
                .forEach(edit -> result.replace(edit.start(), edit.end(), edit.replacement()));
        return result.toString();
    }
}
