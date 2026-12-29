package dev.universaladmin.gui;

import java.util.ArrayList;
import java.util.List;

/** Longer text in a tooltip, which does not wrap on its own. */
public final class TextLines {

    private static final int WIDTH = 40;

    private TextLines() {
    }

    /** {@code text} in lines of about {@value #WIDTH} characters; only a longer word makes a longer line. */
    public static List<String> wrap(String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (!line.isEmpty() && line.length() + word.length() + 1 > WIDTH) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) {
                line.append(' ');
            }
            line.append(word);
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }
}
