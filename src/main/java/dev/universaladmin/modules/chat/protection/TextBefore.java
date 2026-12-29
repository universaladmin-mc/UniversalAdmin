package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.modules.chat.protection.detect.Span;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * What a sign, a book or the name of an item said before a player changed it.
 * What a rule finds there as well is not the player's doing: staff wrote it,
 * who may, or somebody before there was a protection.
 *
 * <p>Compared is what was found and not where, so moving it to another line or
 * page is no violation. But it is counted: the same address a second time is
 * the player's. Hence one object per change, for all its pages.
 */
final class TextBefore {

    /** Nothing was there: everything is the player's. */
    static final TextBefore NOTHING = new TextBefore(List.of());

    private final List<String> texts;
    private final Map<ProtectionRule, Map<String, Integer>> left = new EnumMap<>(ProtectionRule.class);

    TextBefore(List<String> texts) {
        this.texts = texts.stream().filter(text -> !text.isBlank()).toList();
    }

    boolean nothing() {
        return texts.isEmpty();
    }

    /**
     * What of {@code found} the player added.
     *
     * @param text   where it was found
     * @param search finds the same in another text; only used if there is something to compare
     */
    <T> List<T> added(ProtectionRule rule, String text, List<T> found, Function<T, Span> span, Function<String, List<T>> search) {
        if (found.isEmpty() || nothing()) {
            return found;
        }
        Map<String, Integer> before = left.computeIfAbsent(rule, first -> {
            Map<String, Integer> count = new HashMap<>();
            texts.forEach(old -> search.apply(old).forEach(match -> count.merge(span.apply(match).of(old), 1, Integer::sum)));
            return count;
        });
        return found.stream().filter(match -> {
            String written = span.apply(match).of(text);
            int known = before.getOrDefault(written, 0);
            before.put(written, known - 1);
            return known <= 0;
        }).toList();
    }
}
