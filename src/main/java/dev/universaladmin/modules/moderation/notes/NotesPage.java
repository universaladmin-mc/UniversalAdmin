package dev.universaladmin.modules.moderation.notes;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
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
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Every staff note about one player, newest first; "add" in the top row, right-click a note to delete it. */
public final class NotesPage extends AbstractListGuiPage<PlayerNote> {

    private static final GuiPageId ID = GuiPageId.core("moderation.notes");
    private static final int ADD_SLOT = GuiLayout.TOOL_RIGHT_3;

    private final PlayerNoteRepository notes;
    private final NoteAccess access;
    private final ActionExecutor actions;
    private final TaskScheduler scheduler;
    private final PlayerRef target;

    public NotesPage(GuiFramework framework, MessageService messages, TaskScheduler scheduler, PlayerNoteRepository notes,
            NoteAccess access, ActionExecutor actions, PlayerRef target) {
        super(ID, framework, messages, scheduler);
        this.notes = notes;
        this.access = access;
        this.actions = actions;
        this.scheduler = scheduler;
        this.target = target;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ModerationPermissions.NOTES) && !access.isRefused(target.id(), viewer.getUniqueId());
    }

    @Override
    protected Component title(Player viewer) {
        return text("moderation.notes.gui.title", target.name());
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        context.view().place(ADD_SLOT, GuiButton.of(GuiItem.of(Material.WRITABLE_BOOK, text("moderation.notes.gui.add")),
                ctx -> promptAdd(ctx.viewer())).against(NoteActions.ADD, ActionTarget.player(target.id(), target.name())), context.viewer());
    }

    @Override
    protected CompletableFuture<List<PlayerNote>> loadItems(Player viewer) {
        return notes.findByTarget(target.id(), 200);
    }

    @Override
    protected GuiItem emptyItem(Player viewer) {
        return nothingHere(text("moderation.notes.gui.empty", target.name()), text("moderation.notes.gui.empty-hint"));
    }

    @Override
    protected GuiItem render(PlayerNote note) {
        List<Component> lore = new ArrayList<>(lines(note));
        lore.add(Component.empty());
        lore.add(text("moderation.notes.gui.by", note.authorName(), Dates.dateTime(messages, note.createdAt())));
        lore.add(text("moderation.notes.gui.delete-hint"));
        return GuiItem.of(Material.PAPER, Component.text("#" + note.id(), NamedTextColor.GOLD), lore);
    }

    @Override
    protected void onSelect(GuiClickContext context, PlayerNote note) {
        Player viewer = context.viewer();
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text("moderation.notes.gui.delete-title"))
                .icon(Material.PAPER).danger(ConfirmationDialog.DangerLevel.WARNING);
        lines(note).forEach(question::line);
        // Gone for good, so it asks even where the owner has switched questions off.
        question.line(text("moderation.notes.gui.by", note.authorName(), Dates.dateTime(messages, note.createdAt())))
                .confirmLabel(text("moderation.notes.gui.delete"))
                .open(viewer, framework, messages, confirm -> GuiActions.runAndReport(actions, scheduler, messages, viewer, target, NoteActions.REMOVE,
                        note.id(), null, () -> this.open(viewer)));
    }

    private static List<Component> lines(PlayerNote note) {
        return TextLines.wrap(note.text()).stream().map(line -> (Component) Component.text(line, NamedTextColor.WHITE)).toList();
    }

    private void promptAdd(Player viewer) {
        GuiTextInput.request(viewer, text("moderation.notes.gui.add"), text("moderation.notes.gui.prompt", target.name()), "",
                text("gui.confirm"), text("gui.cancel"),
                typed -> {
                    if (typed.isBlank()) {
                        this.open(viewer);
                        return;
                    }
                    GuiActions.runAndReport(actions, scheduler, messages, viewer, target, NoteActions.ADD,
                            new NoteActions.AddInput(target.id(), target.name(), typed), null, () -> this.open(viewer));
                },
                () -> this.open(viewer));
    }
}
