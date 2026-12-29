package dev.universaladmin.gui;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;

/**
 * The beginning of a list in a tooltip or a question, and how many follow. A
 * tooltip does not scroll: what is longer than the screen cannot be read, the
 * end of it included.
 */
public final class AndMore {

    /** Names behind each other, some four lines of them. */
    private static final int NAMES = 20;

    private AndMore() {
    }

    /** "Anna, Ben" - or, from the twenty-first name on, "Anna, Ben ... and 45 more". */
    public static String names(MessageService messages, Collection<String> names) {
        String first = names.stream().sorted(String.CASE_INSENSITIVE_ORDER).limit(NAMES).collect(Collectors.joining(", "));
        return names.size() <= NAMES ? first : messages.get(MessageKey.of("gui.names-and-more"), first, names.size() - NAMES);
    }

    /** The line below the first {@code shown} of {@code all} entries, none if that is all of them. */
    public static List<Component> line(MessageService messages, int all, int shown) {
        return all <= shown ? List.of() : List.of(ComponentMessages.render(messages.get(MessageKey.of("gui.and-more"), all - shown)));
    }
}
