package dev.universaladmin.modules.chat.protection.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.Question;
import dev.universaladmin.modules.chat.protection.BlockedWordsFile;
import dev.universaladmin.modules.chat.protection.ProtectionPermissions;
import dev.universaladmin.modules.chat.protection.action.ProtectionActions;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The entries of the word list: click one to take it off, or add one - for whoever may change it. */
final class BlockedWordsPage extends AbstractListGuiPage<WordEntry> {

    private static final GuiPageId ID = GuiPageId.core("chat.protection.words");
    private static final int MAX_ENTRY = 255;

    private final ProtectionGuiContext ctx;
    private final boolean mayChange;

    BlockedWordsPage(ProtectionGuiContext ctx, boolean mayChange) {
        super(ID, ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.mayChange = mayChange;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ProtectionPermissions.VIEW);
    }

    @Override
    protected Component title(Player viewer) {
        return text("chat.protection.gui.words-title");
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        context.view().place(GuiLayout.TOOL_LEFT_1, new GuiButton(GuiItem.of(Material.WRITABLE_BOOK, text("chat.protection.gui.words-add"),
                        List.of(text("chat.protection.gui.words-add-hint"), text("chat.protection.gui.words-file", BlockedWordsFile.FILE_NAME))),
                ProtectionPermissions.MANAGE, click -> add(click.viewer())), context.viewer());
    }

    @Override
    protected CompletableFuture<List<WordEntry>> loadItems(Player viewer) {
        return CompletableFuture.completedFuture(ctx.words().words().entries());
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("chat.protection.gui.words-empty"), text("chat.protection.gui.words-empty-hint"));
    }

    @Override
    protected GuiItem render(WordEntry entry) {
        Material icon = switch (entry.kind()) {
            case WORD -> Material.PAPER;
            case PHRASE -> Material.MAP;
            case REGEX -> Material.COMPARATOR;
            case EXCEPTION -> Material.LIME_DYE;
        };
        Component kind = text(entry.switchedOff() ? "chat.protection.gui.words-switched-off"
                : "chat.protection.gui.words-kind." + entry.kind().name().toLowerCase(Locale.ROOT));
        return GuiItem.of(icon, Component.text(entry.line(), NamedTextColor.WHITE),
                mayChange ? List.of(kind, text("chat.protection.gui.words-remove")) : List.of(kind));
    }

    @Override
    protected void onSelect(GuiClickContext context, WordEntry entry) {
        if (!mayChange) {
            return;
        }
        Player viewer = context.viewer();
        Question.ask(viewer, framework, messages, ctx.settings(), ConfirmationDialog.ask(text("chat.protection.gui.words-remove-title"))
                        .icon(Material.BOOK).danger(ConfirmationDialog.DangerLevel.WARNING)
                        .line(Component.text(entry.line(), NamedTextColor.WHITE))
                        .confirmLabel(text("chat.protection.gui.words-remove-confirm")),
                () -> run(viewer, ProtectionActions.REMOVE_WORD, entry.line()));
    }

    private void add(Player viewer) {
        GuiForm.builder(text("chat.protection.gui.words-add"))
                .message(text("chat.protection.form.word-help"))
                .text("word", text("chat.protection.form.word"), "", MAX_ENTRY)
                .open(viewer, text("chat.protection.gui.words-add"), text("gui.cancel"), response -> {
                    String entry = response.textOrNull("word");
                    if (entry == null) {
                        this.open(viewer);
                    } else {
                        run(viewer, ProtectionActions.ADD_WORD, entry);
                    }
                }, () -> this.open(viewer));
    }

    private void run(Player viewer, ActionId action, String entry) {
        GuiActions.runAndReport(ctx.actions(), ctx.scheduler(), messages, viewer, action, entry, null, () -> this.open(viewer));
    }
}
