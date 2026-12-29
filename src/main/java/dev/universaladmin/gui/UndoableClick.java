package dev.universaladmin.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.ResultMessages;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.entity.Player;

/**
 * Runs an action from a click and tells the viewer in the chat what changed,
 * with a button that puts the old value back - for changes that are one click
 * and easily made by mistake, where a question before every one of them would
 * be in the way (ADR 0037). Taking it back is the same action with the old
 * value, or the opposite one, so it is checked and audited like any other.
 */
public final class UndoableClick {

    private static final Logger LOGGER = Logger.getLogger(UndoableClick.class.getName());
    /** Long enough to notice what happened; a chat line further up is no control panel. */
    private static final Duration LIFETIME = Duration.ofMinutes(10);

    private final ActionExecutor actions;
    private final TaskScheduler scheduler;
    private final MessageService messages;

    public UndoableClick(ActionExecutor actions, TaskScheduler scheduler, MessageService messages) {
        this.actions = actions;
        this.scheduler = scheduler;
        this.messages = messages;
    }

    /**
     * @param back       the input that restores what was before, from the action's result; {@code null} if there is nothing to undo
     * @param afterwards run on the main thread either way, e.g. to draw the page again - unless the viewer went elsewhere meanwhile
     */
    public <I, R> void run(Player viewer, ActionId id, I input, Function<R, I> back, Runnable afterwards) {
        run(viewer, id, input, id, back, afterwards);
    }

    /**
     * The same where another action is the way back, as switching off is that of switching on.
     *
     * @param opposite what takes it back
     * @param back     its input, or {@code null} if there is nothing to undo
     */
    public <I, B, R> void run(Player viewer, ActionId id, I input, ActionId opposite, Function<R, B> back, Runnable afterwards) {
        Runnable next = GuiActions.ifStillThere(viewer, afterwards);
        actions.<I, R>execute(id, GuiActions.contextFor(viewer), input).whenComplete((result, error) -> scheduler.runOnMainThread(() -> {
            if (!viewer.isOnline()) {
                return;
            }
            LocaleScope.run(messages.localeOf(viewer), () -> {
                if (error != null) {
                    LOGGER.log(Level.SEVERE, "GUI action " + id + " failed unexpectedly", error);
                    viewer.sendMessage(text("gui.error"));
                } else {
                    viewer.sendMessage(line(viewer, opposite, result, back));
                }
            });
            next.run();
        }));
    }

    private <B, R> Component line(Player viewer, ActionId opposite, ActionResult<R> result, Function<R, B> back) {
        Component said = ComponentMessages.render(
                messages.get(MessageKey.of("command.prefix")) + ResultMessages.of(messages, result, MessageKey.of("command.done")));
        B previous = result instanceof ActionResult.Success<R> success ? back.apply(success.value()) : null;
        if (previous == null) {
            return said;
        }
        return Component.textOfChildren(said, Component.space(), text("gui.undo.button")
                .hoverEvent(HoverEvent.showText(text("gui.undo.hint")))
                .clickEvent(ClickEvent.callback(audience -> undo(viewer, opposite, previous),
                        ClickCallback.Options.builder().uses(1).lifetime(LIFETIME).build())));
    }

    <I> void undo(Player viewer, ActionId id, I previous) {
        scheduler.runOnMainThread(() -> {
            if (viewer.isOnline()) {
                GuiActions.runAndReport(actions, scheduler, messages, viewer, id, previous, MessageKey.of("command.done"), () -> { });
            }
        });
    }

    private Component text(String key) {
        return ComponentMessages.render(messages.get(MessageKey.of(key)));
    }
}
