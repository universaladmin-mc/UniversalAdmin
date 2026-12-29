package dev.universaladmin.gui;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;

/**
 * Breaks a text into the lines under an item's name. The game never wraps
 * those: a long sentence runs off the screen, and that is where its end - the
 * part that matters - is. Colours and other styles go on in the next line, a
 * line break in the text stays one.
 *
 * @since 2.5
 */
public final class GuiLore {

    /** Characters per line - about as wide as a readable tooltip gets on a small screen. */
    public static final int WIDTH = 42;

    /** What {@link GuiItem} leaves as one line. Anything wider is wrapped, also if its page did not think of it. */
    static final int WIDEST = 50;

    /** A name only the client knows (an entity type, a game mode) counts as a word of this length. */
    private static final int UNKNOWN_LENGTH = 10;

    private GuiLore() {
    }

    /**
     * {@code text} in lines of at most {@link #WIDTH} characters. A longer
     * word, an address say, gets a line of its own; one that would run off the
     * screen, as half a command can be one word, is broken.
     */
    public static List<Component> wrap(Component text) {
        return wrap(text, WIDTH);
    }

    public static List<Component> wrap(Component text, int width) {
        Lines lines = new Lines(width);
        read(text, Style.empty(), lines);
        return lines.finish();
    }

    /** {@code lore} without a line that is wider than a tooltip should be. */
    static List<Component> fit(List<Component> lore) {
        List<Component> fitting = new ArrayList<>(lore.size());
        for (Component line : lore) {
            if (length(line) > WIDEST) {
                fitting.addAll(wrap(line));
            } else {
                fitting.add(line);
            }
        }
        return fitting;
    }

    static int length(Component line) {
        int own = line instanceof TextComponent plain ? plain.content().length() : UNKNOWN_LENGTH;
        return own + line.children().stream().mapToInt(GuiLore::length).sum();
    }

    private static void read(Component component, Style inherited, Lines lines) {
        Style style = inherited.merge(component.style());
        if (component instanceof TextComponent plain) {
            readText(plain.content(), style, lines);
        } else {
            lines.piece(component.children(List.of()).style(style), UNKNOWN_LENGTH);
        }
        for (Component child : component.children()) {
            read(child, style, lines);
        }
    }

    private static void readText(String content, Style style, Lines lines) {
        int start = 0;
        for (int i = 0; i <= content.length(); i++) {
            char c = i < content.length() ? content.charAt(i) : 0;
            if (i < content.length() && c != ' ' && c != '\n') {
                continue;
            }
            for (; i - start > WIDEST; start += lines.width) {
                lines.endWord();
                lines.piece(Component.text(content.substring(start, start + lines.width), style), lines.width);
                lines.endWord();
            }
            if (i > start) {
                lines.piece(Component.text(content.substring(start, i), style), i - start);
            }
            if (c == ' ') {
                lines.space(style);
            } else if (c == '\n') {
                lines.lineBreak();
            }
            start = i + 1;
        }
    }

    /** Collects the pieces of one word - its styles may change in the middle - and puts words into lines. */
    private static final class Lines {

        private final int width;
        private final List<Component> done = new ArrayList<>();
        private List<Component> line = new ArrayList<>();
        private List<Component> word = new ArrayList<>();
        private int lineLength;
        private int wordLength;
        private Style space;

        private Lines(int width) {
            this.width = width;
        }

        private void piece(Component piece, int length) {
            word.add(piece);
            wordLength += length;
        }

        private void space(Style style) {
            endWord();
            space = style;
        }

        private void endWord() {
            if (word.isEmpty()) {
                return;
            }
            if (lineLength > 0 && lineLength + 1 + wordLength > width) {
                endLine();
            }
            if (lineLength > 0) {
                line.add(Component.text(" ", space == null ? Style.empty() : space));
                lineLength++;
            }
            line.addAll(word);
            lineLength += wordLength;
            word = new ArrayList<>();
            wordLength = 0;
        }

        private void endLine() {
            done.add(Component.textOfChildren(line.toArray(Component[]::new)).compact());
            line = new ArrayList<>();
            lineLength = 0;
        }

        private void lineBreak() {
            endWord();
            endLine();
        }

        private List<Component> finish() {
            endWord();
            if (lineLength > 0) {
                endLine();
            }
            return List.copyOf(done);
        }
    }
}
