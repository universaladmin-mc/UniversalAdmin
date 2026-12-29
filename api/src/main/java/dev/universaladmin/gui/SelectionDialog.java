package dev.universaladmin.gui;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Pick-one-from-a-list, built directly on {@link AbstractListGuiPage} - the
 * pagination/async-loading/empty-state machinery a selection needs is
 * exactly what that base class already provides, so this class is only the
 * adapter from "a list and a callback" to a one-off {@link GuiPage}.
 *
 * <p>Like {@link ConfirmationDialog}, ephemeral: opened directly, never
 * registered in {@code GuiRegistry}.
 */
public final class SelectionDialog {

    private SelectionDialog() {
    }

    /**
     * Opens a selection of {@code options} for {@code viewer}. "Back" leads
     * to the page it was opened from; once something is selected, the history
     * is the calling page's again.
     *
     * @param renderer maps one option to how it appears in the list
     * @param onSelect called (on the main thread) with the click context and the chosen option
     */
    public static <T> void open(
            Player viewer,
            GuiFramework framework,
            MessageService messages,
            TaskScheduler scheduler,
            Component title,
            List<T> options,
            Function<T, GuiItem> renderer,
            BiConsumer<GuiClickContext, T> onSelect) {
        GuiSession session = framework.sessions().sessionFor(viewer.getUniqueId());
        GuiPageId callerId = ConfirmationDialog.callerId(viewer);
        Runnable backToCaller = ConfirmationDialog.callerReopener(viewer);
        if (backToCaller != null) {
            session.pushHistory(backToCaller);
        }
        GuiPage dialog = new SelectionPage<>(framework, messages, scheduler, callerId, title, options, renderer,
                leaving(session, backToCaller, onSelect));
        dialog.open(viewer);
    }

    /** Before the choice is handled, not after: what it opens next may add to the history itself. */
    static <T> BiConsumer<GuiClickContext, T> leaving(
            GuiSession session, Runnable backToCaller, BiConsumer<GuiClickContext, T> onSelect) {
        return (context, choice) -> {
            if (backToCaller != null) {
                session.removeIfMostRecent(backToCaller);
            }
            onSelect.accept(context, choice);
        };
    }

    private static final class SelectionPage<T> extends AbstractListGuiPage<T> {

        private final GuiPageId callerId;
        private final Component title;
        private final List<T> options;
        private final Function<T, GuiItem> renderer;
        private final BiConsumer<GuiClickContext, T> onSelect;

        private SelectionPage(
                GuiFramework framework,
                MessageService messages,
                TaskScheduler scheduler,
                GuiPageId callerId,
                Component title,
                List<T> options,
                Function<T, GuiItem> renderer,
                BiConsumer<GuiClickContext, T> onSelect) {
            super(GuiPageId.core("internal.selection"), framework, messages, scheduler);
            this.callerId = callerId;
            this.title = title;
            this.options = List.copyOf(options);
            this.renderer = renderer;
            this.onSelect = onSelect;
        }

        @Override
        protected Component title(Player viewer) {
            return title;
        }

        @Override
        protected GuiGlass accent() {
            return callerId == null ? super.accent() : framework.style().accent(callerId);
        }

        @Override
        protected GuiItem header(Player viewer) {
            return callerId == null ? super.header(viewer) : GuiItem.of(framework.style().icon(callerId), title);
        }

        @Override
        protected CompletableFuture<List<T>> loadItems(Player viewer) {
            return CompletableFuture.completedFuture(options);
        }

        @Override
        protected GuiItem render(T item) {
            return renderer.apply(item);
        }

        @Override
        protected void onSelect(GuiClickContext context, T item) {
            onSelect.accept(context, item);
        }
    }
}
