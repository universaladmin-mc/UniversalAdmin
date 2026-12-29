package dev.universaladmin.gui;

import dev.universaladmin.localization.MessageService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * A generic yes/no confirmation, rendered as a small inventory rather than
 * the Paper client Dialog API - see the "Confirmations" section of
 * docs/development/gui-framework.md for why (no free text is needed here,
 * so the simpler, already-established inventory GUI is enough; the Dialog
 * API is reserved for {@link GuiTextInput}, which genuinely needs it).
 *
 * <p>Ephemeral by design: unlike {@link AbstractGuiPage} subclasses, a
 * confirmation is parameterized per call site (what exactly is being
 * confirmed) and is never registered in {@code GuiRegistry} - a click
 * handler opens one directly with {@link #open}.
 *
 * <p><b>Navigation:</b> opening a dialog records "reopen the page the viewer
 * is looking at right now" as the newest history entry, so
 * {@code confirmCtx -> confirmCtx.back()} returns to exactly the page the
 * dialog was opened from. If a handler navigates on its own instead (e.g.
 * {@code this.open(viewer)}), that entry is dropped again so it can never
 * resurface as a stale "back" target later.
 *
 * <p><b>Single use:</b> the first click on confirm or cancel wins; any
 * further click on the same dialog instance (a double click, a lagging
 * client) is ignored, so a confirmed dangerous action can never run twice.
 */
public final class ConfirmationDialog {

    /** How strongly the confirm button is visually flagged - see {@link IconProvider#confirm}. */
    public enum DangerLevel {
        NORMAL,
        WARNING,
        DANGEROUS
    }

    private ConfirmationDialog() {
    }

    /**
     * A question before a click with a big effect - {@code title} names what
     * is about to happen and to whom ("Stop the server?").
     *
     * <pre>{@code
     * ConfirmationDialog.ask(text("worlds.gui.spawn.title", world))
     *         .icon(Material.RED_BED)
     *         .line(text("worlds.gui.spawn.now", oldSpawn))
     *         .confirmLabel(text("worlds.gui.spawn.confirm"))
     *         .open(viewer, framework, messages, ctx -> move(viewer));
     * }</pre>
     *
     * @since 2.5
     */
    public static Builder ask(Component title) {
        return new Builder(title);
    }

    /** Collects what a confirmation shows; {@link #open} shows it. @since 2.5 */
    public static final class Builder {

        private final Component title;
        private final List<Component> lines = new ArrayList<>();
        private DangerLevel danger = DangerLevel.NORMAL;
        private Material icon;
        private Component confirmLabel;
        private Component cancelLabel;
        private GuiButton.ClickHandler onCancel = GuiClickContext::back;

        private Builder(Component title) {
            this.title = title;
        }

        /** A sentence about the consequences, wrapped if it is long. */
        public Builder line(Component line) {
            lines.addAll(GuiLore.wrap(line));
            return this;
        }

        public Builder danger(DangerLevel level) {
            this.danger = level;
            return this;
        }

        /** The icon of the button that was clicked, so the question looks like what it is about. */
        public Builder icon(Material material) {
            this.icon = material;
            return this;
        }

        /**
         * What the confirming button says instead of "Confirm" - the action itself, e.g. "Restart now". It is
         * written in the colour of the button, whatever colour the text has.
         */
        public Builder confirmLabel(Component label) {
            this.confirmLabel = label;
            return this;
        }

        /** What the other button says instead of "Cancel" - for a question that is not a warning, e.g. "Keep it open". */
        public Builder cancelLabel(Component label) {
            this.cancelLabel = label;
            return this;
        }

        /** Instead of going back to the page the question was asked on. */
        public Builder onCancel(GuiButton.ClickHandler handler) {
            this.onCancel = handler;
            return this;
        }

        /** @param onConfirm run on the main thread, from the click handler */
        public void open(Player viewer, GuiFramework framework, MessageService messages, GuiButton.ClickHandler onConfirm) {
            show(viewer, framework, messages, this, onConfirm);
        }
    }

    /**
     * Opens a confirmation for {@code viewer}.
     *
     * @param description shown as lore under the title; each element is one line
     * @param onConfirm   run (on the main thread, from the click handler) if confirmed
     * @param onCancel    run if cancelled - typically {@code ctx -> ctx.back()} to return to the calling page
     */
    public static void open(
            Player viewer,
            GuiFramework framework,
            MessageService messages,
            Component title,
            List<Component> description,
            DangerLevel dangerLevel,
            GuiButton.ClickHandler onConfirm,
            GuiButton.ClickHandler onCancel) {
        Builder question = ask(title).danger(dangerLevel).onCancel(onCancel);
        question.lines.addAll(description);
        show(viewer, framework, messages, question, onConfirm);
    }

    private static void show(Player viewer, GuiFramework framework, MessageService messages, Builder question,
            GuiButton.ClickHandler onConfirm) {
        GuiSession session = framework.sessions().sessionFor(viewer.getUniqueId());
        GuiPageId callerId = callerId(viewer);
        Runnable backToCaller = callerReopener(viewer);
        if (backToCaller != null) {
            session.pushHistory(backToCaller);
        }
        AtomicBoolean handled = new AtomicBoolean();
        GuiPage dialog = new DialogPage(framework, messages, question, callerId,
                once(handled, session, backToCaller, onConfirm), once(handled, session, backToCaller, question.onCancel));
        dialog.open(viewer);
    }

    /** The page {@code viewer} is looking at - a dialog takes its colour and icon -, or {@code null} if none. */
    static GuiPageId callerId(Player viewer) {
        return GuiView.of(viewer.getOpenInventory().getTopInventory()).map(GuiView::pageId).orElse(null);
    }

    /** "Reopen whatever UniversalAdmin page {@code viewer} has open right now", or {@code null} if none. */
    static Runnable callerReopener(Player viewer) {
        java.util.Optional<GuiView> shown = GuiView.of(viewer.getOpenInventory().getTopInventory());
        if (shown.isPresent()) {
            GuiPage caller = shown.get().page();
            return () -> caller.open(viewer);
        }
        return null;
    }

    private static GuiButton.ClickHandler once(
            AtomicBoolean handled, GuiSession session, Runnable backToCaller, GuiButton.ClickHandler handler) {
        return ctx -> {
            if (!handled.compareAndSet(false, true)) {
                return;
            }
            handler.handle(ctx);
            if (backToCaller != null) {
                // Still on top: the handler didn't go back() - it navigated
                // (or stayed) on its own, so the entry would only ever be a
                // stale duplicate from here on.
                session.removeIfMostRecent(backToCaller);
            }
        };
    }

    /** Like the button from {@link IconProvider#confirm}: a red one that says "Confirm" in green says two things. */
    static TextColor labelColour(DangerLevel danger) {
        return switch (danger) {
            case NORMAL -> NamedTextColor.GREEN;
            case WARNING -> NamedTextColor.YELLOW;
            case DANGEROUS -> NamedTextColor.RED;
        };
    }

    static Component inOneColour(Component text, TextColor colour) {
        return text.color(colour).children(text.children().stream().map(part -> inOneColour(part, colour)).toList());
    }

    private static final class DialogPage extends AbstractGuiPage {

        private static final int ROWS = 3;
        private static final int DESCRIPTION_SLOT = 13;
        private static final int CONFIRM_SLOT = 11;
        private static final int CANCEL_SLOT = 15;

        private final Builder question;
        private final GuiPageId callerId;
        private final GuiButton.ClickHandler onConfirm;
        private final GuiButton.ClickHandler onCancel;

        private DialogPage(GuiFramework framework, MessageService messages, Builder question, GuiPageId callerId,
                GuiButton.ClickHandler onConfirm, GuiButton.ClickHandler onCancel) {
            super(GuiPageId.core("internal.confirmation"), framework, messages, ROWS);
            this.question = question;
            this.callerId = callerId;
            this.onConfirm = onConfirm;
            this.onCancel = onCancel;
        }

        @Override
        protected Component title(Player viewer) {
            return question.title;
        }

        private Material icon() {
            if (question.icon != null) {
                return question.icon;
            }
            return callerId == null ? framework.icons().pageIndicator() : framework.style().icon(callerId);
        }

        @Override
        protected GuiItem header(Player viewer) {
            return GuiItem.of(icon(), question.title);
        }

        @Override
        protected boolean refreshable() {
            return false;
        }

        /** The frame says how much is at stake: red for a dangerous action, orange for a warning. */
        @Override
        protected GuiGlass accent() {
            return switch (question.danger) {
                case DANGEROUS -> GuiGlass.RED;
                case WARNING -> GuiGlass.ORANGE;
                case NORMAL -> callerId == null ? super.accent() : framework.style().accent(callerId);
            };
        }

        @Override
        protected void renderContent(GuiRenderContext context) {
            GuiView view = context.view();
            Player viewer = context.viewer();
            GuiItem frame = GuiItem.pane(accent());
            view.place(GuiLayout.COLUMNS, frame);
            view.place(2 * GuiLayout.COLUMNS - 1, frame);
            for (int slot = 2 * GuiLayout.COLUMNS; slot < ROWS * GuiLayout.COLUMNS; slot++) {
                view.place(slot, frame);
            }
            view.place(DESCRIPTION_SLOT, GuiItem.of(icon(), question.title, question.lines));
            // The items either side of a choice are part of it - a bigger target to click, in the colour of the choice.
            GuiItem confirm = GuiItem.of(framework.icons().confirm(question.danger),
                    inOneColour(question.confirmLabel != null ? question.confirmLabel : text("gui.confirm"), labelColour(question.danger)),
                    question.lines);
            GuiItem cancel = GuiItem.of(framework.icons().cancel(),
                    question.cancelLabel != null ? question.cancelLabel : text("gui.cancel"));
            for (int offset = -1; offset <= 1; offset++) {
                view.place(CONFIRM_SLOT + offset, GuiButton.of(confirm, onConfirm), viewer);
                view.place(CANCEL_SLOT + offset, GuiButton.of(cancel, onCancel), viewer);
            }
        }
    }
}
