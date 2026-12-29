package dev.universaladmin.gui;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.ResultMessages;
import dev.universaladmin.permission.bukkit.PermissiblePermissionEvaluator;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.InventoryView;

/**
 * Runs an {@link dev.universaladmin.action.Action} from a GUI click and
 * reports a failure to the viewer - the one helper every page needs, so a
 * click handler stays a one-liner and never touches threading itself.
 *
 * <pre>{@code
 * GuiActions.run(executor, scheduler, messages, viewer, MyActionIds.DO_IT, input,
 *         result -> this.open(viewer));
 * }</pre>
 */
public final class GuiActions {

    private static final Logger LOGGER = Logger.getLogger(GuiActions.class.getName());
    /** Four fields and the result. */
    private static final int OWN_CRAFTING_SIZE = 5;

    private GuiActions() {
    }

    /** The {@link ActionContext} for an action a player triggered from a GUI. */
    public static ActionContext contextFor(Player viewer) {
        return contextFor(viewer, null);
    }

    /**
     * {@link #contextFor(Player)} from a page about one player.
     *
     * @param about the player as the page was opened for them, see {@link ActionContext#asked}
     * @since 2.6
     */
    public static ActionContext contextFor(Player viewer, PlayerRef about) {
        Actor actor = Actor.player(viewer.getUniqueId(), PlayerNames.real(viewer), new PermissiblePermissionEvaluator(viewer));
        return new ActionContext(actor, Source.GUI, about);
    }

    /**
     * Executes {@code id} as {@code viewer}. On success {@code onSuccess}
     * runs on the main thread (only if the viewer is still online); on
     * failure the viewer gets the failure's message (or a generic error) and
     * {@code onSuccess} is skipped.
     */
    public static <I, R> void run(
            ActionExecutor executor, TaskScheduler scheduler, MessageService messages,
            Player viewer, ActionId id, I input, Consumer<R> onSuccess) {
        run(executor, scheduler, messages, viewer, null, id, input, onSuccess);
    }

    /**
     * {@link #run(ActionExecutor, TaskScheduler, MessageService, Player, ActionId, Object, Consumer)}
     * from a page about one player.
     *
     * @param about the player as the page was opened for them, see {@link ActionContext#asked}
     * @since 2.6
     */
    public static <I, R> void run(
            ActionExecutor executor, TaskScheduler scheduler, MessageService messages,
            Player viewer, PlayerRef about, ActionId id, I input, Consumer<R> onSuccess) {
        executor.<I, R>execute(id, contextFor(viewer, about), input).whenComplete((result, error) -> scheduler.runOnMainThread(() -> {
            if (!viewer.isOnline()) {
                return;
            }
            if (error != null) {
                LOGGER.log(Level.SEVERE, "GUI action " + id + " failed unexpectedly", error);
                viewer.sendMessage(ComponentMessages.render(messages.get(viewer, MessageKey.of("gui.error"))));
                return;
            }
            switch (result) {
                case ActionResult.Success<R> success -> onSuccess.accept(success.value());
                case ActionResult.Failure<R> failure -> report(viewer, messages, failure, MessageKey.of("command.done"));
            }
        }));
    }

    /**
     * Executes {@code id} as {@code viewer} and tells them the outcome in
     * chat - what the action reports it did (or {@code successFallback}), or
     * why it failed. {@code afterwards} runs on the main thread either way,
     * e.g. to re-render the page - but only if the viewer is still online and
     * {@linkplain #ifStillThere still there}.
     */
    public static <I> void runAndReport(
            ActionExecutor executor, TaskScheduler scheduler, MessageService messages,
            Player viewer, ActionId id, I input, MessageKey successFallback, Runnable afterwards) {
        runAndReport(executor, scheduler, messages, viewer, null, id, input, successFallback, afterwards);
    }

    /**
     * {@link #runAndReport(ActionExecutor, TaskScheduler, MessageService, Player, ActionId, Object, MessageKey, Runnable)}
     * from a page about one player.
     *
     * @param about the player as the page was opened for them, see {@link ActionContext#asked}
     * @since 2.6
     */
    public static <I> void runAndReport(
            ActionExecutor executor, TaskScheduler scheduler, MessageService messages,
            Player viewer, PlayerRef about, ActionId id, I input, MessageKey successFallback, Runnable afterwards) {
        Runnable next = ifStillThere(viewer, afterwards);
        executor.<I, Object>execute(id, contextFor(viewer, about), input).whenComplete((result, error) -> scheduler.runOnMainThread(() -> {
            if (!viewer.isOnline()) {
                return;
            }
            if (error != null) {
                LOGGER.log(Level.SEVERE, "GUI action " + id + " failed unexpectedly", error);
                viewer.sendMessage(ComponentMessages.render(messages.get(viewer, MessageKey.of("gui.error"))));
            } else {
                report(viewer, messages, result, successFallback);
            }
            next.run();
        }));
    }

    /**
     * {@code afterwards} for when something that takes a moment is done -
     * usually "open the page again". It runs only if {@code viewer} is still
     * where they are now: on the same page, or in no menu if they are in none
     * now (the answer of a form). Who closed the page or opened something else
     * in the meantime is left alone; who lost it to a teleport gets it back.
     * Both this method and the result belong on the main thread.
     *
     * @since 2.2
     */
    public static Runnable ifStillThere(Player viewer, Runnable afterwards) {
        GuiView before = shown(viewer).orElse(null);
        return () -> {
            if (isStillThere(viewer, before)) {
                afterwards.run();
            }
        };
    }

    /** {@link #ifStillThere(Player, Runnable)} with what was loaded in the meantime. @since 2.2 */
    public static <T> Consumer<T> ifStillThere(Player viewer, Consumer<T> afterwards) {
        GuiView before = shown(viewer).orElse(null);
        return loaded -> {
            if (isStillThere(viewer, before)) {
                afterwards.accept(loaded);
            }
        };
    }

    private static boolean isStillThere(Player viewer, GuiView before) {
        if (!viewer.isOnline()) {
            return false;
        }
        Optional<GuiView> now = shown(viewer);
        if (now.isPresent()) {
            return before != null && now.get().page() == before.page();
        }
        // Closed by a teleport: nothing says where they were by then but the window, which every page is drawn into.
        return !hasContainerOpen(viewer)
                && (before == null || !before.wasLeft() && before.window().current().page() == before.page());
    }

    private static Optional<GuiView> shown(Player viewer) {
        InventoryView open = viewer.getOpenInventory();
        return open == null ? Optional.empty() : GuiView.of(open.getTopInventory());
    }

    /**
     * A chest, a workbench, another plugin's menu. The player's own inventory
     * counts as open all the time - its top is the 2x2 crafting field.
     */
    private static boolean hasContainerOpen(Player viewer) {
        InventoryView open = viewer.getOpenInventory();
        return open != null && open.getTopInventory() != null
                && !(open.getTopInventory() instanceof CraftingInventory own && own.getSize() == OWN_CRAFTING_SIZE);
    }

    /**
     * Sends {@code result}'s text to {@code viewer}, with the same chat prefix
     * commands use. With {@code successFallback == null} a success the action
     * did not describe sends nothing - for actions whose effect is already
     * visible (e.g. a broadcast everyone, the viewer included, receives).
     */
    public static void report(Player viewer, MessageService messages, ActionResult<?> result, MessageKey successFallback) {
        if (successFallback == null && result instanceof ActionResult.Success<?> success && success.messageKey() == null) {
            return;
        }
        // In the viewer's language, also when the answer arrives after the menu was left.
        viewer.sendMessage(LocaleScope.call(messages.localeOf(viewer), () -> ComponentMessages.render(
                messages.get(MessageKey.of("command.prefix")) + ResultMessages.of(messages, result, successFallback))));
    }

    /** The localized text for a failure - its own message key if it has one, otherwise a generic one per reason. */
    public static String failureText(MessageService messages, ActionResult.Failure<?> failure) {
        return ResultMessages.failure(messages, failure);
    }
}
