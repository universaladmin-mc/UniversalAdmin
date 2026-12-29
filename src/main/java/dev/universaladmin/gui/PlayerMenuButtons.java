package dev.universaladmin.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/**
 * Draws {@link PlayerMenuEntry} buttons outside the page they were made for,
 * and fills in what they look up ({@link PlayerMenuEntry#detailedIcon}).
 */
public final class PlayerMenuButtons {

    private final MessageService messages;
    private final TaskScheduler scheduler;

    public PlayerMenuButtons(MessageService messages, TaskScheduler scheduler) {
        this.messages = messages;
        this.scheduler = scheduler;
    }

    /** {@code entry} at {@code slot}, with its number as soon as that is known - unless the page is gone by then. */
    public void place(GuiView view, int slot, PlayerMenuEntry entry, Player viewer, PlayerRef target) {
        place(view, slot, entry, entry.button(viewer, target), viewer, target);
    }

    /** @param button what {@code entry} looks like right now, e.g. greyed out */
    public void place(GuiView view, int slot, PlayerMenuEntry entry, GuiButton button, Player viewer, PlayerRef target) {
        if (!button.isVisibleTo(viewer)) {
            return;
        }
        view.place(slot, button, viewer);
        CompletableFuture<Supplier<GuiItem>> lookup = entry.detailedIcon(viewer, target);
        if (lookup == null) {
            return;
        }
        String locale = messages.localeOf(viewer);
        // Without an answer the button simply stays without its number.
        lookup.thenAccept(icon -> scheduler.runOnMainThread(() -> LocaleScope.run(locale, () -> {
            if (viewer.isOnline() && view.isOpenFor(viewer)) {
                view.place(slot, button.withItem(icon.get()), viewer);
            }
        })));
    }
}
