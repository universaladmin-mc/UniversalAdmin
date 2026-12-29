package dev.universaladmin.modules.chat.protection;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * Makes {@link TextEdit}s in a message component without touching its colours
 * and events - another plugin may have formatted it already. A message that
 * is not made of text alone (a translated text, a keybind) is replaced by the
 * plain result, because positions in it mean nothing.
 */
final class MessageComponents {

    private MessageComponents() {
    }

    static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    /** @param edits as in {@link ChatProtection.Verdict#edits}: each list applies to the result of the one before */
    static Component apply(Component message, List<List<TextEdit>> edits) {
        Component result = message;
        for (List<TextEdit> stage : edits) {
            String plain = plain(result);
            String expected = TextEdit.apply(plain, stage);
            Component edited = new Pass(stage).edit(result);
            result = plain(edited).equals(expected) ? edited : Component.text(expected);
        }
        return result;
    }

    /** One walk through the component, counting the characters on the way. */
    private static final class Pass {

        private final List<TextEdit> edits;
        private int position;

        Pass(List<TextEdit> edits) {
            this.edits = edits;
        }

        Component edit(Component component) {
            Component result = component;
            if (component instanceof TextComponent text && !text.content().isEmpty()) {
                int start = position;
                position += text.content().length();
                String content = contentOf(text.content(), start);
                if (!content.equals(text.content())) {
                    result = text.content(content);
                }
            }
            if (component.children().isEmpty()) {
                return result;
            }
            List<Component> children = new ArrayList<>();
            for (Component child : component.children()) {
                children.add(edit(child));
            }
            return result.children(children);
        }

        /** {@code content}, which begins at {@code start}, with its share of every edit. */
        private String contentOf(String content, int start) {
            StringBuilder result = new StringBuilder(content);
            for (int i = edits.size() - 1; i >= 0; i--) {
                TextEdit edit = edits.get(i);
                int from = Math.max(edit.start(), start) - start;
                int to = Math.min(edit.end(), start + content.length()) - start;
                if (from >= to) {
                    continue;
                }
                boolean sameLength = edit.replacement().length() == edit.end() - edit.start();
                String share = sameLength
                        ? edit.replacement().substring(from + start - edit.start(), to + start - edit.start())
                        : edit.start() >= start ? edit.replacement() : "";
                result.replace(from, to, share);
            }
            return result.toString();
        }
    }
}
