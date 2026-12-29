package dev.universaladmin.modules.moderation.punishmentnotes;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.TextLines;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.ModerationFormat;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentNumbers;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The notes on one punishment, newest first. A click sends one to the chat, where its links can be opened. */
public final class PunishmentNotesPage extends AbstractListGuiPage<PunishmentNote> {

    private static final GuiPageId ID = GuiPageId.core("moderation.detail.notes");
    private static final int ADD_SLOT = GuiLayout.TOOL_RIGHT_3;
    /** The oldest ones beyond it are not shown; nobody writes that many about one punishment. */
    public static final int LIMIT = 200;
    /** Links to recordings are one word of hundreds of characters - too wide for any screen. */
    private static final Pattern LONG_WORD = Pattern.compile("(\\S{40})(?=\\S)");

    private final PunishmentNoteRepository notes;
    private final ActionExecutor actions;
    private final TaskScheduler scheduler;
    private final Punishment punishment;

    public PunishmentNotesPage(GuiFramework framework, MessageService messages, TaskScheduler scheduler, PunishmentNoteRepository notes,
            ActionExecutor actions, Punishment punishment) {
        super(ID, framework, messages, scheduler);
        this.notes = notes;
        this.actions = actions;
        this.scheduler = scheduler;
        this.punishment = punishment;
    }

    /** "Ban #1234". */
    private String name() {
        return ModerationFormat.typeName(punishment, messages) + PunishmentNumbers.suffix(punishment);
    }

    /** Not for the player themselves, see {@link AddPunishmentNoteAction}. */
    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ModerationPermissions.NOTES) && !viewer.getUniqueId().equals(punishment.targetId());
    }

    @Override
    protected Component title(Player viewer) {
        return text("moderation.notes.gui.title", name());
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        context.view().place(ADD_SLOT, GuiButton.of(GuiItem.of(Material.WRITABLE_BOOK, text("moderation.notes.gui.add")),
                click -> promptAdd(click.viewer())).against(AddPunishmentNoteAction.ID,
                        ActionTarget.player(punishment.targetId(), punishment.targetLastKnownName())), context.viewer());
    }

    @Override
    protected CompletableFuture<List<PunishmentNote>> loadItems(Player viewer) {
        return notes.newest(punishment, LIMIT);
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("moderation.punishment.gui.empty"), text("moderation.notes.gui.empty-hint"));
    }

    @Override
    protected GuiItem render(PunishmentNote note) {
        List<Component> lore = new ArrayList<>();
        lines(note.text()).forEach(line -> lore.add(Component.text(line, NamedTextColor.WHITE)));
        lore.add(Component.empty());
        lore.add(text("moderation.punishment.gui.note-hint"));
        return GuiItem.of(Material.PAPER, text("moderation.punishment.gui.note", note.authorName(), Dates.dateTime(messages, note.createdAt())), lore);
    }

    /** {@code text} for a tooltip, which wraps nothing on its own. */
    static List<String> lines(String text) {
        return TextLines.wrap(LONG_WORD.matcher(NoteText.shown(text)).replaceAll("$1 "));
    }

    @Override
    protected void onSelect(GuiClickContext context, PunishmentNote note) {
        context.close();
        context.viewer().sendMessage(text("moderation.punishment.gui.note-in-chat", name(), note.authorName(),
                Dates.dateTime(messages, note.createdAt()), MessageService.markup(NoteText.markup(note.text()))));
    }

    private void promptAdd(Player viewer) {
        GuiTextInput.request(viewer, text("moderation.notes.gui.add"), text("moderation.punishment.gui.prompt", name()), "",
                text("gui.confirm"), text("gui.cancel"),
                typed -> {
                    if (typed.isBlank()) {
                        this.open(viewer);
                        return;
                    }
                    GuiActions.runAndReport(actions, scheduler, messages, viewer, AddPunishmentNoteAction.ID,
                            AddPunishmentNoteAction.Input.on(punishment, typed), null, () -> this.open(viewer));
                },
                () -> this.open(viewer));
    }
}
