package dev.universaladmin.gui;

import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;

/**
 * Asks what a module or an extension contributed to a page of the core. If
 * that throws - its plugin was disabled while the server runs, and a class is
 * gone -, it costs the entry, never the page around it.
 */
final class Contributed {

    private final MessageService messages;
    private final Logger logger;
    private final Set<String> logged = ConcurrentHashMap.newKeySet();

    Contributed(MessageService messages, Logger logger) {
        this.messages = messages;
        this.logger = logger;
    }

    /** What {@code question} says, or {@code otherwise} if {@code entry} fails to answer it. */
    <T> T ask(String entry, Supplier<T> question, Supplier<T> otherwise) {
        try {
            return question.get();
        } catch (RuntimeException | LinkageError failure) {
            log(entry, failure);
            return otherwise.get();
        }
    }

    /** {@code handler}, telling whoever clicked if it fails. */
    GuiButton.ClickHandler click(String entry, GuiButton.ClickHandler handler) {
        return click -> {
            try {
                handler.handle(click);
            } catch (RuntimeException | LinkageError failure) {
                log(entry, failure);
                click.viewer().sendMessage(text("gui.broken.click"));
            }
        };
    }

    /** In place of a button that cannot be drawn. */
    GuiItem broken() {
        return GuiItem.glass(GuiGlass.GRAY, text("gui.broken.name"), List.of(text("gui.broken.hint")));
    }

    /** Once per entry and cause: a menu is drawn again and again. */
    private void log(String entry, Throwable failure) {
        StackTraceElement[] trace = failure.getStackTrace();
        if (logged.add(entry + " " + failure.getClass().getName() + (trace.length == 0 ? "" : " " + trace[0]))) {
            logger.log(Level.WARNING, entry + " failed. The rest of the menu is not affected; this is logged once.", failure);
        }
    }

    private Component text(String key) {
        return ComponentMessages.render(messages.get(MessageKey.of(key)));
    }
}
