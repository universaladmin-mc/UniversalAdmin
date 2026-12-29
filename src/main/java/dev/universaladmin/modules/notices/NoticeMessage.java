package dev.universaladmin.modules.notices;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.time.Duration;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;

/** What a player reads: one line if there is one thing to say, otherwise a short list. In the language of the current scope. */
final class NoticeMessage {

    /** The button works for as long as somebody might scroll back to it. */
    private static final Duration CLICKABLE = Duration.ofHours(12);

    private final MessageService messages;

    NoticeMessage(MessageService messages) {
        this.messages = messages;
    }

    /**
     * @param lines      what to tell, already with its age
     * @param more       how many wait for the next time
     * @param understood what a click on "Understood" does
     */
    Component of(List<String> lines, int more, Runnable understood) {
        Component button = text("notices.understood").clickEvent(ClickEvent.callback(player -> understood.run(),
                ClickCallback.Options.builder().uses(1).lifetime(CLICKABLE).build()));
        if (lines.size() == 1 && more == 0) {
            return ComponentMessages.render(lines.getFirst()).appendSpace().append(button);
        }
        Component message = text("notices.header");
        for (String line : lines) {
            message = message.appendNewline().append(text("notices.entry", MessageService.markup(line)));
        }
        if (more > 0) {
            message = message.appendNewline().append(text("notices.more", more));
        }
        return message.appendNewline().append(button);
    }

    /** "2 days ago" - as exact as anybody remembers. */
    String ago(Duration age) {
        if (age.toMinutes() < 1) {
            return messages.get(MessageKey.of("notices.ago.now"));
        }
        if (age.toHours() < 1) {
            return ago("minute", age.toMinutes());
        }
        return age.toDays() < 1 ? ago("hour", age.toHours()) : ago("day", age.toDays());
    }

    private String ago(String unit, long amount) {
        return messages.get(MessageKey.of("notices.ago." + unit + (amount == 1 ? "" : "s")), Long.toString(amount));
    }

    Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
